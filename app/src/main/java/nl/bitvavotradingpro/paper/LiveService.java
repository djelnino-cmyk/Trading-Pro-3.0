package nl.bitvavotradingpro.paper;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.util.concurrent.*;
import java.util.Collections;

/** Live execution is a separately user-started foreground service, never restarted automatically. */
public final class LiveService extends Service {
    static final String CHANNEL="live_trading",START="nl.bitvavotradingpro.paper.LIVE_START",PAUSE="nl.bitvavotradingpro.paper.LIVE_PAUSE",STOP="nl.bitvavotradingpro.paper.LIVE_STOP";
    static volatile boolean running=false;
    static final EntryGate gate=new EntryGate();
    static boolean entriesAllowed(){return gate.allowed();}
    static boolean resumeWaiting(){return gate.waiting();}
    static String entryReason(){return gate.reason();}
    static String lastFault(){return gate.lastFault();}
    static long lastFaultAt(){return gate.lastFaultAt();}
    static void restoreFault(Context c){
        try{SharedPreferences p=c.getSharedPreferences("live_diagnostics_v1",Context.MODE_PRIVATE);
            gate.restoreFault(p.getString("fault",""),p.getLong("faultAt",0));}catch(RuntimeException ignored){}
    }
    private void recordFault(String why){
        gate.fault(why);
        try{getSharedPreferences("live_diagnostics_v1",MODE_PRIVATE).edit().putString("fault",why).putLong("faultAt",gate.lastFaultAt()).apply();}
        catch(RuntimeException ignored){} // diagnostics must never prevent stopping.
    }
    static void pauseEntries(){gate.pause("Noodstop door gebruiker");}
    static boolean requestResume(){return running&&gate.request();}
    static volatile long lastAttempt,lastScan,scanCount,backoffUntil,ruleCheckedAt;
    static volatile String ruleSample="";
    static volatile LiveCore.BalanceSnapshot balanceSnapshot;
    static volatile int freshMarkets,warmingMarkets,signals;
    static volatile String accountFingerprint="";
    static volatile java.util.Map<String,String> scanDetails=Collections.emptyMap();
    static volatile String shadowSummary="",rotation="";
    private long publicBackoff,privateBackoff;
    private static final java.util.concurrent.atomic.AtomicBoolean budgetEdit=new java.util.concurrent.atomic.AtomicBoolean(false);
    static boolean isBusy(){return running||inTick.get()||budgetEdit.get();}
    static boolean beginBudgetEdit(){return !running&&!inTick.get()&&budgetEdit.compareAndSet(false,true);}
    static void endBudgetEdit(){budgetEdit.set(false);}
    static volatile String notice="Live niet gestart";
    private static final java.util.concurrent.atomic.AtomicBoolean inTick=new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile boolean sessionActive=false;
    private ScheduledExecutorService executor;private PowerManager.WakeLock wakeLock;private LiveCore core;private LiveCore.State state;
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null)return START_NOT_STICKY;
        String action=intent.getAction();
        if(STOP.equals(action)){gate.pause("Service gestopt");sessionActive=false;running=false;notice="Live gestopt; posities NIET bewaakt";stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return START_NOT_STICKY;}
        if(PAUSE.equals(action)){pauseEntries();update("Nieuwe kooporders gestopt; uitstappen blijven bewaakt voor zover veilig");return START_NOT_STICKY;}
        if(!START.equals(action)||running)return START_NOT_STICKY;
        if(budgetEdit.get()){notice="Budgetwijziging bezig • start later opnieuw";stopSelf();return START_NOT_STICKY;}
        if(inTick.get()){notice="Wacht op afwikkeling vorige service";stopSelf();return START_NOT_STICKY;}
        try{
            restoreFault(this);state=LiveStore.load(this);LiveVault.Credentials v=LiveVault.load(this);
            if(state==null||v==null||!state.account.equals(v.fingerprint()))throw new IllegalStateException("Missing live setup");
            LiveApi api=new LiveApi(v.key,v.secret,v.operator);
            core=new LiveCore(state,api,s->LiveStore.save(this,s),Store.loadLiveDraft(this),(market,now)->{
                java.util.List<TrendAnalysis.Bar> bars=new java.util.ArrayList<>();
                for(CandleFeed.Candle c:CandleFeed.fetch(market,1))bars.add(new TrendAnalysis.Bar(c.time,c.open,c.high,c.low,c.close,c.volume));
                return TrendAnalysis.analyze(bars,now);
            });
            try{core.appVersion=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
            catch(android.content.pm.PackageManager.NameNotFoundException missing){core.appVersion="";}
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"LIVE trading (echt geld)",NotificationManager.IMPORTANCE_LOW));
            boolean allow=!state.blocked&&!state.halted&&state.pending==null&&intent.getBooleanExtra("entries",false);
            gate.start(allow,allow?"Live gestart met toestemming":"Start in controlemodus • geen aankopen");
            accountFingerprint=state.account;lastAttempt=lastScan=scanCount=backoffUntil=ruleCheckedAt=0;ruleSample="";
            publicBackoff=privateBackoff=0;balanceSnapshot=null;scanDetails=Collections.emptyMap();shadowSummary=rotation="";freshMarkets=warmingMarkets=signals=0;
            sessionActive=true;running=true;notice="Live verbinding controleren";
            if(Build.VERSION.SDK_INT>=34)startForeground(2,notification(notice),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(2,notification(notice));
            PowerManager pm=getSystemService(PowerManager.class);wakeLock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"TradingPro:liveMonitor");
            wakeLock.setReferenceCounted(false);wakeLock.acquire();
            executor=Executors.newSingleThreadScheduledExecutor();executor.scheduleWithFixedDelay(this::tick,0,30,TimeUnit.SECONDS);
        }catch(Exception e){recordFault("Live start mislukt • "+LiveFailure.describe(e));sessionActive=false;running=false;notice=gate.lastFault();stopSelf();}
        return START_NOT_STICKY;
    }
    private Notification notification(String s){
        PendingIntent open=PendingIntent.getActivity(this,20,new Intent(this,LiveActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent pause=PendingIntent.getService(this,21,new Intent(this,LiveService.class).setAction(PAUSE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Trading Pro • LIVE • echt geld").setContentText(s).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(new Notification.Action.Builder(null,"Stop aankopen",pause).build()).build();
    }
    private void update(String s){
        notice=s;
        if(running)try{getSystemService(NotificationManager.class).notify(2,notification(s));}
        catch(RuntimeException e){recordFault("Meldingsfout • "+LiveFailure.describe(e));notice="Meldingsfout • koopstop";}
    }
    private void publishDiagnostics(){
        if(core==null)return;
        balanceSnapshot=core.balanceSnapshot;
        if(core.ruleCheckedAt>0){ruleSample=core.ruleSample;ruleCheckedAt=core.ruleCheckedAt;}
        freshMarkets=core.freshCount;warmingMarkets=core.warmingCount;signals=core.signalCount;
        scanDetails=Collections.unmodifiableMap(new java.util.LinkedHashMap<>(core.scanDetails));shadowSummary=core.trial.summary()+"\n\n"+core.shadowSummary;rotation=core.rotation;
    }
    private void tick(){
        if(!sessionActive||!running||!inTick.compareAndSet(false,true))return;
        long token=gate.token();
        lastAttempt=System.currentTimeMillis();
        String phase="Marktdata";
        try{
            long now=System.currentTimeMillis();
            backoffUntil=state.pending!=null?privateBackoff:Math.max(publicBackoff,privateBackoff);
            if(now<backoffUntil){
                if(token>=0)gate.complete(token,false,"API-wachttijd actief • hervat na afloop handmatig");
                update("API-wachttijd • geen nieuwe orders; exitbewaking mogelijk beperkt");
                return;
            }
            // Outstanding orders are reconciled FIRST, even during public market rate limiting.
            java.util.List<Engine.Quote> quotes;
            try{quotes=state.pending!=null?Collections.emptyList():new MarketFeed().fetch();}
            catch(Exception e){
                if(e instanceof MarketFeed.Throttled)publicBackoff=now+15*60_000L;
                recordFault("Marktdata • "+(e instanceof MarketFeed.Throttled?"Bitvavo rate limit (15 min)":LiveFailure.describe(e)));
                if(sessionActive){
                    // Read-only balance may still work when public market data fails.
                    freshMarkets=warmingMarkets=signals=0;
                    try{core.readBalances();publishDiagnostics();freshMarkets=warmingMarkets=signals=0;scanDetails=Collections.emptyMap();}
                    catch(Exception balanceError){
                        if(LiveFailure.throttled(balanceError))privateBackoff=System.currentTimeMillis()+2*60_000L;
                        recordFault(gate.lastFault()+" • saldo: "+LiveFailure.describe(balanceError));
                    }
                    backoffUntil=Math.max(publicBackoff,privateBackoff);
                    update("Geen verse marktdata • koopstop; exitbewaking beperkt");
                }
                return;
            }
            phase="Handelscontrole";
            core.step(quotes,System.currentTimeMillis(),()->sessionActive&&gate.allowed(),()->sessionActive&&running);
            if(!sessionActive)return;
            publishDiagnostics();
            lastScan=System.currentTimeMillis();scanCount++;
            LiveTrend.record(this,state);
            boolean rearmed=false;
            // Check a public market-rule response even during "Alleen controle".
            // Pending orders and open-position exits always take priority over this sample.
            if(state.pending==null&&state.positions.isEmpty()&&!state.blocked&&core.freshCount>0
                    &&(ruleCheckedAt==0||token>=0)){
                ruleCheckedAt=0;ruleSample="";core.ruleCheckedAt=0;core.ruleSample="";
                String sample=core.probeRule(quotes,System.currentTimeMillis());
                if(sample==null)throw new LiveFailure.MarketData("EUR","geen verhandelbare steekproef");
                ruleSample=sample;ruleCheckedAt=core.ruleCheckedAt;
            }
            if(core.lastFailure!=null){
                if(LiveFailure.throttled(core.lastFailure))privateBackoff=System.currentTimeMillis()+2*60_000L;
                recordFault(state.status);
            }else if(state.blocked||state.halted){
                if(gate.allowed()||gate.waiting())gate.pause(state.status);
            }else if(token>=0){
                boolean ready=core.resumeReady&&state.pending==null&&!state.blocked&&!state.halted&&(!state.positions.isEmpty()||ruleCheckedAt>0);
                rearmed=gate.complete(token,ready,"Veiligheidscontrole niet volledig geslaagd • "+state.status);
            }
            backoffUntil=state.pending!=null?privateBackoff:Math.max(publicBackoff,privateBackoff);
            update(rearmed&&gate.allowed()?"Veiligheidscontrole geslaagd • volgende scan mag kopen":state.status+(!gate.allowed()?" • koopstop":""));
        }catch(Exception e){
            if(sessionActive){
                if(e instanceof MarketFeed.Throttled)publicBackoff=System.currentTimeMillis()+15*60_000L;
                if(LiveFailure.throttled(e))privateBackoff=System.currentTimeMillis()+2*60_000L;
                String where="Handelscontrole".equals(phase)&&core!=null?core.stage:phase;
                recordFault(where+" • "+LiveFailure.describe(e));publishDiagnostics();
                backoffUntil=Math.max(publicBackoff,privateBackoff);
                update("Live-fout • koopstop; uitstap mogelijk beperkt");
            }
        }finally{inTick.set(false);}
    }
    @Override public void onDestroy(){
        sessionActive=false;gate.pause("Service beëindigd");running=false;
        if(executor!=null)executor.shutdownNow();if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();
        super.onDestroy();
    }
}
