package nl.bitvavotradingpro.paper;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.util.concurrent.*;
import java.util.List;

public final class BotService extends Service {
    public static final String CHANNEL="paper_monitor", STOP="nl.bitvavotradingpro.paper.STOP";
    public static volatile boolean running=false;
    public static volatile String notice="Gepauzeerd";
    private final Object gate=new Object();
    private ScheduledExecutorService executor;
    private PowerManager.WakeLock wakeLock;
    private volatile long nextAllowed=0;
    private ScanSession session;
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null && STOP.equals(intent.getAction())){pause();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Paper trading",NotificationManager.IMPORTANCE_LOW));
            running=true;notice="Verbinden met Bitvavo…";
            if(Build.VERSION.SDK_INT>=34)startForeground(1,notification(notice),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(1,notification(notice));
            PowerManager pm=getSystemService(PowerManager.class);
            wakeLock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"TradingPro:paperMonitor");
            wakeLock.setReferenceCounted(false);wakeLock.acquire();
            session=new ScanSession(new ScanSession.Repository(){
                public Engine load()throws Exception{return Store.load(BotService.this);}
                public void save(Engine e)throws Exception{
                    if(!Store.save(BotService.this,e))throw new IllegalStateException("Opslag mislukt");
                }
            });
            executor=Executors.newSingleThreadScheduledExecutor();
            executor.scheduleWithFixedDelay(this::tick,0,30,TimeUnit.SECONDS);
        }catch(Exception e){notice="Start mislukt: "+e.getClass().getSimpleName();pause();}
        return START_NOT_STICKY;
    }
    private Notification notification(String status){
        Intent i=new Intent(this,MainActivity.class);i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,BotService.class).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Trading Pro • PAPER").setContentText(status).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"Pauzeren",stop).build()).build();
    }
    private void update(String s){
        notice=s;
        if(running)getSystemService(NotificationManager.class).notify(1,notification(s));
    }
    private void tick(){
        if(!running)return;
        long before=System.currentTimeMillis();
        if(before<nextAllowed){update("API-limiet • wacht "+((nextAllowed-before+59999)/60000)+" min");return;}
        try{
            List<Engine.Quote> quotes=new MarketFeed().fetch();
            synchronized(gate){
                if(!running)return;
                Engine engine=session.process(quotes,System.currentTimeMillis());
                update(engine.status);
            }
        }catch(MarketFeed.Throttled e){
            nextAllowed=System.currentTimeMillis()+15*60_000L;update(e.getMessage());
        }catch(org.json.JSONException|IllegalStateException e){
            update("Data- of opslagfout • geen orders: "+e.getClass().getSimpleName());
        }catch(Exception e){
            if(running)update("Verbinding onderbroken • geen orders");
        }
    }
    private void pause(){
        synchronized(gate){running=false;notice="Gepauzeerd • posities worden niet bewaakt";}
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){
        synchronized(gate){running=false;notice="Gepauzeerd • posities worden niet bewaakt";}
        if(executor!=null)executor.shutdownNow();
        if(wakeLock!=null && wakeLock.isHeld())wakeLock.release();
        super.onDestroy();
    }
}
