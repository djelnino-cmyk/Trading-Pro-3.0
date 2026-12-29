package nl.bitvavotradingpro.paper;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import java.text.SimpleDateFormat;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.*;
import java.util.concurrent.*;

public final class LiveActivity extends Activity {
    private static final int BG=0xff0c121c,PANEL=0xff172332,WHITE=0xffeff5fb,MUTED=0xff9aabbe,AMBER=0xffffc875,RED=0xffff8393,GREEN=0xff58e2ab;
    private LinearLayout page,positions,events,dustPositions,technical,toolsPanel;
    private TextView cashCard,investedCard,learningCard;
    private ScrollView scroll;
    private TextView ordersHeader,trendDetails,zoomLabel,equityView,pnlView,buyStatus;
    private LiveCurve chart;
    private int zoom=1;
    private static final int[] ZOOM_MINUTES={5,15,60,240,720,1440,2880};
    private static final String[] ZOOM_LABELS={"5 min","15 min","1 uur","4 uur","12 uur","24 uur","48 uur"};
    private List<LiveTrend.Sample> trend=Collections.emptyList();
    private long lastTrendRead=Long.MIN_VALUE;
    private String listingsKey="";
    private TextView status,summary,account,diagnostics,fault;
    private Button start,pause,stop,setup,check,unlock,screenshots,budgetButton,resume;
    private TextView budgetHint;
    private boolean screenshotsAllowed=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final NumberFormat euro=NumberFormat.getCurrencyInstance(new Locale("nl","NL"));
    private boolean busy=false,destroyed=false;private String accountStatus="Nog geen saldo gecontroleerd";
    private final Runnable refresh=new Runnable(){public void run(){render();handler.postDelayed(this,1500);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);LiveService.restoreFault(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        scroll=new ScrollView(this);scroll.setBackgroundColor(BG);page=new LinearLayout(this);page.setOrientation(1);page.setPadding(dp(18),dp(18),dp(18),dp(28));scroll.addView(page);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView headerTitle=label("Trading Pro 3.0",23,WHITE);headerTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        header.addView(headerTitle,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(makeButton("Settings",v->liveSettings()),new LinearLayout.LayoutParams(dp(104),dp(44)));
        page.addView(header);page.addView(label("LIVE SPOT • ECHT GELD • v0.18",13,AMBER));
        LinearLayout dash=panel(page);
        status=label("Live niet gestart",17,AMBER);dash.addView(status);
        buyStatus=label("Nieuwe aankopen: uit",13,MUTED);dash.addView(buyStatus);
        fault=label("",13,AMBER);fault.setVisibility(View.GONE);
        resume=makeButton("Hervat aankopen • controleer eerst",v->confirmResume());
        LinearLayout.LayoutParams resumeLp=new LinearLayout.LayoutParams(-1,dp(48));resumeLp.setMargins(0,dp(5),0,dp(6));dash.addView(resume,resumeLp);
        diagnostics=label("",13,MUTED);
        dash.addView(label("LIVE portefeuille • botwaarde",16,MUTED));
        equityView=label("—",36,WHITE);equityView.setTypeface(Typeface.DEFAULT,Typeface.BOLD);dash.addView(equityView);
        pnlView=label("—",15,MUTED);dash.addView(pnlView);
        chart=new LiveCurve();dash.addView(chart,new LinearLayout.LayoutParams(-1,dp(160)));
        LinearLayout zoomRow=new LinearLayout(this);zoomRow.setOrientation(LinearLayout.HORIZONTAL);
        Button out=makeButton("−",v->changeZoom(1));out.setContentDescription("Uitzoomen");out.setOnClickListener(v->changeZoom(1));zoomRow.addView(out,new LinearLayout.LayoutParams(0,dp(48),1));
        zoomLabel=label(ZOOM_LABELS[zoom],14,WHITE);zoomLabel.setGravity(Gravity.CENTER);zoomRow.addView(zoomLabel,new LinearLayout.LayoutParams(0,dp(48),2));
        Button in=makeButton("+",v->changeZoom(-1));in.setContentDescription("Inzoomen");in.setOnClickListener(v->changeZoom(-1));zoomRow.addView(in,new LinearLayout.LayoutParams(0,dp(48),1));dash.addView(zoomRow);
        trendDetails=label("Wacht op de eerste live waardemeting",12,MUTED);dash.addView(trendDetails);
        LinearLayout cards=new LinearLayout(this);cashCard=label("Botkas —",17,WHITE);investedCard=label("Posities —",17,WHITE);
        cards.addView(cashCard,new LinearLayout.LayoutParams(0,-2,1));cards.addView(investedCard,new LinearLayout.LayoutParams(0,-2,1));dash.addView(cards);
        summary=label("Geen toegewezen kapitaal",14,MUTED);dash.addView(summary);
        account=label(accountStatus,13,MUTED);dash.addView(account);
        LinearLayout nav=new LinearLayout(this);nav.setGravity(Gravity.CENTER);
        for(String name:new String[]{"Scanner","AI analyse","Candles"}){
            Button bnav=makeButton(name,v->{if("Scanner".equals(name))showScanner();else if("AI analyse".equals(name))showLearning();else openMarket("BTC-EUR");});
            bnav.setTextSize(13);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,dp(45),1);np.setMargins(dp(2),0,dp(2),0);nav.addView(bnav,np);
        }
        page.addView(nav);
        ordersHeader=label("Open botposities",18,WHITE);page.addView(ordersHeader);
        positions=panel(page);dustPositions=panel(page);
        page.addView(label("Orders en transacties",17,WHITE));events=panel(page);
        start=toolButton(dash,"Start live bot • echte orders",v->confirmStart());
        pause=toolButton(dash,"NOODSTOP • geen nieuwe aankopen",v->{LiveService.pauseEntries();startService(new Intent(this,LiveService.class).setAction(LiveService.PAUSE));render();});pause.setBackground(background(0xff71323e,12));
        stop=toolButton(dash,"Stop service • stopt ook exitbewaking",v->new AlertDialog.Builder(this).setTitle("Stop de live service?")
            .setMessage("Open posities blijven op Bitvavo staan. De bot bewaakt daarna geen stops of targets; beheer posities zelf. Eén reeds verzonden order kan nog worden uitgevoerd.")
            .setNegativeButton("Annuleren",null).setPositiveButton("Stop service",(d,w)->{LiveService.pauseEntries();startService(new Intent(this,LiveService.class).setAction(LiveService.STOP));render();}).show());
        Button tech=button("Diagnostiek en foutmeldingen ▾",v->{boolean show=technical.getVisibility()!=View.VISIBLE;technical.setVisibility(show?View.VISIBLE:View.GONE);});
        technical=panel(page);technical.addView(diagnostics);technical.addView(fault);technical.setVisibility(View.GONE);
        Button more=button("Beheer & veiligheid ▾",v->toolsPanel.setVisibility(toolsPanel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        toolsPanel=panel(page);
        screenshots=toolButton(toolsPanel,"Screenshots toestaan",v->toggleScreenshots());
        toolsPanel.addView(label("Livepilot: alleen spot (1×). Stops werken alleen als de service, internet en Bitvavo beschikbaar zijn. Geen opnamerechten.",12,MUTED));
        setup=toolButton(toolsPanel,"Live instellen",v->configure());budgetButton=toolButton(toolsPanel,"Botbudget / maximumorder aanpassen",v->editBudget());
        budgetHint=label("",12,MUTED);toolsPanel.addView(budgetHint);check=toolButton(toolsPanel,"Controleer saldo (alleen lezen)",v->verify());unlock=toolButton(toolsPanel,"Controleer en hef blokkade op",v->unlock());
        toolsPanel.setVisibility(View.GONE);
        button("Terug naar live trend",v->scroll.smoothScrollTo(0,0));
        button("Terug naar paper",v->openPaper());setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30){scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());scroll.setPadding(a.left,a.top,a.right,a.bottom);return insets;});scroll.requestApplyInsets();}
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable background(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout panel(LinearLayout parent){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(14),dp(10),dp(14),dp(12));l.setBackground(background(PANEL,18));LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(-1,-2);a.setMargins(0,dp(8),0,dp(10));parent.addView(l,a);return l;}
    private void openMarket(String market){startActivity(new Intent(this,MarketChartActivity.class).putExtra("market",market));}
    private void openPaper(){startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();}
    private void changeZoom(int delta){zoom=Math.max(0,Math.min(ZOOM_MINUTES.length-1,zoom+delta));updateChart();}
    private void updateChart(){
        zoomLabel.setText(ZOOM_LABELS[zoom]);List<LiveTrend.Sample> visible=new ArrayList<>();
        if(!trend.isEmpty()){
            long end=trend.get(trend.size()-1).time,start=end-ZOOM_MINUTES[zoom]*60_000L;
            for(LiveTrend.Sample p:trend)if(p.time>=start)visible.add(p);
        }
        chart.values=visible;chart.invalidate();
        if(visible.isEmpty())trendDetails.setText("Nog geen trendmetingen • opbouw vanaf v0.7");
        else{
            SimpleDateFormat fmt=new SimpleDateFormat("dd MMM HH:mm",new Locale("nl","NL"));
            double lo=Double.MAX_VALUE,hi=-Double.MAX_VALUE;for(LiveTrend.Sample p:visible){lo=Math.min(lo,p.value);hi=Math.max(hi,p.value);}
            trendDetails.setText(fmt.format(new Date(visible.get(0).time))+" – "+fmt.format(new Date(visible.get(visible.size()-1).time))+" · "+visible.size()+" metingen\nLaag "+euro.format(lo)+" · Hoog "+euro.format(hi)+"\nLaatste waardering (zonder geschatte verkoopkosten). Budgetwijzigingen veranderen de botwaarde, niet het handelsresultaat. Ontbrekende historie wordt niet ingevuld.");
        }
    }
    private final class LiveCurve extends View{
        List<LiveTrend.Sample> values=Collections.emptyList();final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final ScaleGestureDetector scale;
        LiveCurve(){super(LiveActivity.this);setContentDescription("Live portefeuilletrend; gebruik plus en min of knijp om te zoomen");scale=new ScaleGestureDetector(LiveActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){float factor=1;public boolean onScaleBegin(ScaleGestureDetector d){factor=1;return true;}public boolean onScale(ScaleGestureDetector d){factor*=d.getScaleFactor();if(factor>1.3f){changeZoom(-1);factor=1;}else if(factor<.77f){changeZoom(1);factor=1;}return true;}});}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){if(e.getPointerCount()>1)getParent().requestDisallowInterceptTouchEvent(true);scale.onTouchEvent(e);if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)getParent().requestDisallowInterceptTouchEvent(false);return true;}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float left=dp(8),right=getWidth()-dp(8),top=dp(8),bottom=getHeight()-dp(8);paint.setStyle(Paint.Style.FILL);paint.setStrokeWidth(dp(1));paint.setColor(0xff293a4b);for(int i=0;i<4;i++){float y=top+(bottom-top)*i/3;c.drawLine(left,y,right,y,paint);}
            if(values.isEmpty()){paint.setColor(MUTED);paint.setTextSize(dp(13));c.drawText("Wacht op echte meetpunten",left,(top+bottom)/2,paint);return;}
            double min=Double.MAX_VALUE,max=-Double.MAX_VALUE;for(LiveTrend.Sample p:values){min=Math.min(min,p.value);max=Math.max(max,p.value);}double pad=Math.max(.005,Math.max((max-min)*.09,max*.00005));min-=pad;max+=pad;
            long end=values.get(values.size()-1).time,start=end-ZOOM_MINUTES[zoom]*60_000L;Path line=new Path();float x=right,y=(top+bottom)/2;for(int i=0;i<values.size();i++){LiveTrend.Sample p=values.get(i);x=left+(right-left)*(float)((double)(p.time-start)/(end-start));y=bottom-(float)((p.value-min)/(max-min))*(bottom-top);if(i==0)line.moveTo(x,y);else line.lineTo(x,y);}
            paint.setColor(values.get(values.size()-1).value>=values.get(0).value?GREEN:RED);paint.setStrokeWidth(dp(2));paint.setStyle(Paint.Style.STROKE);c.drawPath(line,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(x,y,dp(3),paint);
        }
    }
    private TextView label(String t,int size,int color){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,8,0,8);return v;}
    private Button makeButton(String t,View.OnClickListener click){Button b=new Button(this);b.setText(t);b.setAllCaps(false);b.setTextColor(WHITE);b.setBackground(background(0xff2a394b,12));b.setOnClickListener(click);return b;}
    private Button button(String t,View.OnClickListener click){Button b=makeButton(t,click);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(4));b.setMinHeight(dp(44));page.addView(b,lp);return b;}
    private Button toolButton(LinearLayout parent,String name,View.OnClickListener click){
        Button b=makeButton(name,click);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(48));lp.setMargins(0,dp(4),0,dp(4));parent.addView(b,lp);return b;
    }
    private void liveSettings(){
        try{
            TradingSettings original=Store.loadLiveDraft(this);boolean editable=!LiveService.isBusy();
            LinearLayout content=new LinearLayout(this);content.setOrientation(1);content.setPadding(dp(18),dp(6),dp(18),dp(10));
            ScrollView sc=new ScrollView(this);sc.addView(content);
            content.addView(label(editable?"Instellingen gelden bij de volgende expliciete live-start.":"Alleen lezen • stop de service alleen wanneer je de posities veilig zelf kunt bewaken.",13,AMBER));
            String[] names={"Max. gelijktijdige posities (1–15)","Gepland risico per trade % (0,1–1)","Dagverliesgrens % (0,5–5)","Max. eigen kapitaal % (1–100)","Max. per coin % (1–40)","Momentumdrempel % (0,2–3)","Min. 24-uursvolume EUR (100.000+)","Max. spread % (0,05–0,5)","Cooldown na exit in minuten (1–60)"};
            double[] values={original.maxPositions,original.riskPct,original.dayLossPct,original.totalPct,original.coinPct,original.momentumPct,original.minimumVolume,original.spreadPct,original.cooldownMinutes};
            EditText[] fields=new EditText[names.length];
            for(int i=0;i<names.length;i++){fields[i]=field(content,names[i],false,true);fields[i].setText(BigDecimal.valueOf(values[i]).stripTrailingZeros().toPlainString());fields[i].setEnabled(editable);}
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Live Settings").setView(sc).setNegativeButton("Sluiten",null).setPositiveButton("Opslaan",null).create();
            dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(editable);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    double[] x=new double[fields.length];for(int i=0;i<x.length;i++)x[i]=Double.parseDouble(fields[i].getText().toString().trim().replace(',','.'));
                    if(x[0]!=Math.rint(x[0])||x[8]!=Math.rint(x[8]))throw new IllegalArgumentException();
                    final TradingSettings chosen=new TradingSettings("Custom",(int)x[0],x[1],x[2],x[3],x[4],x[5],x[6],x[7],(int)x[8],true);
                    Runnable save=()->{
                        if(!LiveService.beginBudgetEdit()){Toast.makeText(this,"Service actief; instellingen niet gewijzigd",Toast.LENGTH_LONG).show();return;}
                        try{if(!Store.saveLiveDraft(this,chosen))throw new IllegalStateException();dialog.dismiss();render();}
                        catch(Exception ex){Toast.makeText(this,"Instellingen niet opgeslagen",Toast.LENGTH_LONG).show();}
                        finally{LiveService.endBudgetEdit();}
                    };
                    if((chosen.totalPct>80&&chosen.totalPct>original.totalPct)||(chosen.coinPct>25&&chosen.coinPct>original.coinPct))new AlertDialog.Builder(this).setTitle("Meer blootstelling toestaan?").setMessage("Meer kapitaal of concentratie per coin toegestaan. De order-, risico- en dagverliesgrenzen blijven gelden. Er wordt niet automatisch gehandeld.").setNegativeButton("Annuleren",null).setPositiveButton("Bevestigen",(d,w)->save.run()).show();
                    else save.run();
                }catch(Exception e){Toast.makeText(this,"Controleer de toegestane grenzen",Toast.LENGTH_LONG).show();}
            });
        }catch(Exception e){Toast.makeText(this,"Live instellingen niet beschikbaar",Toast.LENGTH_LONG).show();}
    }
    private void showScanner(){
        Map<String,String> data=LiveService.running?LiveService.scanDetails:Collections.emptyMap();
        LinearLayout content=new LinearLayout(this);content.setOrientation(1);content.setPadding(dp(12),dp(8),dp(12),dp(8));
        content.addView(label("5/15/60 min lokale observaties; bij een kandidaat ook gesloten 5m-candles met 1u/4u trend, RSI en patrooncontrole.",12,MUTED));
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Zoek coin (bijv. ICNT)");content.addView(search);
        ScrollView sc=new ScrollView(this);LinearLayout rows=new LinearLayout(this);rows.setOrientation(1);sc.addView(rows);content.addView(sc,new LinearLayout.LayoutParams(-1,dp(360)));
        Runnable display=()->{rows.removeAllViews();String query=search.getText().toString().trim().toUpperCase(Locale.ROOT);
            if(data.isEmpty())rows.addView(label("Geen actuele scanresultaten • wacht op volgende cyclus",14,MUTED));
            else {int shown=0;for(Map.Entry<String,String> item:data.entrySet())if(item.getKey().contains(query)&&(query.length()>0||shown<40)){shown++;
                TextView r=label(item.getKey()+"\n"+item.getValue(),13,WHITE);r.setOnClickListener(v->openMarket(item.getKey()));rows.addView(r);
            }
            if(query.isEmpty()&&data.size()>40)rows.addView(label("Top 40 weergegeven • zoek specifiek in alle "+data.size()+" markten",12,MUTED));}
        };
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){display.run();}public void afterTextChanged(android.text.Editable e){}});
        display.run();new AlertDialog.Builder(this).setTitle("Marktscanner • momentopname").setView(content).setPositiveButton("Sluiten",null).show();
    }
    private void showLearning(){
        try{LiveCore.State s=LiveStore.load(this);TradeLearner.Stats stats=s==null?new TradeLearner.Stats():s.learner.overall();
            String summary=(stats.count==0?"":"Gemiddeld netto per gesloten positie "+euro.format(stats.pnl/stats.count)+"\n")+"Bevestigde volledig gesloten trades: "+stats.count+"\nWinnende trades: "+stats.wins+(stats.count>0?String.format(Locale.US," (%d%%)",Math.round(100d*stats.wins/stats.count)):"")+"\nProfit factor: "+(stats.losses>0?String.format(Locale.US,"%.2f",stats.gains/stats.losses):"—")+"\nNetto resultaat leerhistorie: "+euro.format(stats.pnl)
                +(s==null?"":"\n"+s.review.summary())+"\nMinimum 20 per vergelijkbare groep voor rangorde. Twee recente verliezen op dezelfde coin verlengen de cooldown tot minimaal 30 minuten. Risicolimieten worden nooit automatisch verhoogd.\n\n"
                +(LiveService.running?LiveService.shadowSummary+"\n"+LiveService.rotation:"Shadow paper: service uit")+"\n\nShadow paper is een hypothesevergelijking over 15 minuten (inclusief aangenomen kosten), geen handelsresultaat.";
            new AlertDialog.Builder(this).setTitle("AI analyse").setMessage(summary).setPositiveButton("Sluiten",null).show();
        }catch(Exception e){Toast.makeText(this,"Leerhistorie niet beschikbaar",Toast.LENGTH_LONG).show();}
    }
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(refresh);handler.post(refresh);}
    private void setScreenshotsAllowed(boolean allowed){
        screenshotsAllowed=allowed;
        if(allowed)getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(screenshots!=null)screenshots.setText(allowed?"Screenshots blokkeren":"Screenshots toestaan");
    }
    private void toggleScreenshots(){
        if(screenshotsAllowed){setScreenshotsAllowed(false);return;}
        new AlertDialog.Builder(this).setTitle("Screenshots toestaan?")
            .setMessage("Een screenshot kan je saldo en transacties tonen. Deel alleen wat je wilt delen. Het API-sleutelscherm blijft beschermd. De blokkade wordt opnieuw ingeschakeld zodra je het live-scherm verlaat.")
            .setNegativeButton("Annuleren",null).setPositiveButton("Toestaan",(d,w)->setScreenshotsAllowed(true)).show();
    }
    @Override protected void onPause(){setScreenshotsAllowed(false);handler.removeCallbacks(refresh);super.onPause();}
    @Override protected void onDestroy(){destroyed=true;handler.removeCallbacks(refresh);io.shutdownNow();super.onDestroy();}
    private void render(){
        try{
            LiveCore.State s=LiveStore.load(this);
            status.setText(LiveService.running?LiveService.notice:s==null?"Live niet ingesteld":"Service uit • geen koersbewaking"+("Live niet gestart".equals(LiveService.notice)?"":" • "+LiveService.notice));
            boolean live=LiveService.running, matching=s!=null&&s.account.equals(LiveService.accountFingerprint);
            buyStatus.setText(live?(LiveService.entriesAllowed()?"Kooptoestemming aan • filters blijven gelden":"Koopstop • "+LiveService.entryReason()):"Nieuwe aankopen: uit (service niet actief)");
            String lastFault=LiveService.lastFault();
            fault.setText(lastFault.isEmpty()?"":"Laatste fout "+clock(LiveService.lastFaultAt())+" • "+lastFault);
            fault.setVisibility(lastFault.isEmpty()?View.GONE:View.VISIBLE);
            resume.setVisibility(live&&!LiveService.entriesAllowed()?View.VISIBLE:View.GONE);
            boolean canResume=live&&!LiveService.entriesAllowed()&&!LiveService.resumeWaiting()&&s!=null&&!s.blocked&&!s.halted&&s.pending==null&&System.currentTimeMillis()>=LiveService.backoffUntil;
            resume.setEnabled(canResume);resume.setAlpha(canResume?1f:.43f);
            if(live){
                long now=System.currentTimeMillis(), scan=LiveService.lastScan,attempt=LiveService.lastAttempt;
                String heartbeat=scan==0?"Nog geen voltooide handelscontrole":clock(scan)+(now-scan>120000?" • verouderd":"");
                diagnostics.setText("Laatste controle: "+heartbeat+" • "+LiveService.scanCount+" cycli"
                    +"\nLaatste poging: "+clock(attempt)+" • verse EUR-markten: "+LiveService.freshMarkets
                    +"\nWarm-up: "+LiveService.warmingMarkets+" • geldige momentumsignalen: "+LiveService.signals
                    +"\nMarktregels laatst bevestigd: "+(LiveService.ruleCheckedAt>0?LiveService.ruleSample+" • OK "+clock(LiveService.ruleCheckedAt):"nog niet bevestigd")
                    +(now<LiveService.backoffUntil?"\nAPI-wachttijd tot "+clock(LiveService.backoffUntil):""));
            }else diagnostics.setText("Koers- en exitbewaking niet actief");
            LiveCore.BalanceSnapshot snapshot=LiveService.balanceSnapshot;
            long age=snapshot==null?Long.MAX_VALUE:System.currentTimeMillis()-snapshot.at;
            boolean usable=live&&matching&&snapshot!=null&&age>=0&&age<=120000&&s.pending==null;
            if(live&&matching&&snapshot!=null){
                account.setText("Bitvavo vrij EUR: "+euro.format(snapshot.eur.available)
                    +" · gereserveerd EUR: "+euro.format(snapshot.eur.locked)+" • gelezen "+clock(snapshot.at)
                    +(usable?" • alleen lezen":" • niet actueel voor orders"));
            }else if(live){account.setText("Saldo: wacht op actuele API-controle");}
            else account.setText(accountStatus);setup.setEnabled(!busy&&!LiveService.isBusy()&&s==null);check.setEnabled(!busy&&!LiveService.isBusy());
            budgetButton.setEnabled(!busy&&!LiveService.isBusy()&&s!=null&&s.pending==null&&s.positions.isEmpty()&&!s.blocked);
            budgetHint.setText(s==null?"Stel eerst de live-koppeling in.":s.blocked?"Controleer de live-blokkade voordat je het budget wijzigt.":s.pending!=null||!s.positions.isEmpty()?"Wacht op de afwikkeling van alle botposities en orders; laat exitbewaking actief.":LiveService.isBusy()?"Stop de live-service pas wanneer alle botposities en orders zijn afgewikkeld.":"Stel het totale toegewezen botbudget en je maximumorderbedrag in. Geen geldtransfer of automatische herstart.");
            start.setVisibility(live?View.GONE:View.VISIBLE);pause.setVisibility(live?View.VISIBLE:View.GONE);stop.setVisibility(live?View.VISIBLE:View.GONE);start.setEnabled(!busy&&!LiveService.isBusy()&&s!=null);unlock.setEnabled(!busy&&!LiveService.isBusy()&&s!=null&&s.blocked&&s.pending==null);pause.setEnabled(LiveService.running);stop.setEnabled(LiveService.running);for(Button b:new Button[]{setup,budgetButton,check,start,unlock,pause,stop})b.setAlpha(b.isEnabled()?1f:.43f);
            if(s==null){toolsPanel.setVisibility(View.VISIBLE);if(!listingsKey.isEmpty()){positions.removeAllViews();dustPositions.removeAllViews();events.removeAllViews();listingsKey="";}summary.setText("Nog geen budget of orders");equityView.setText("—");pnlView.setText("—");trend=Collections.emptyList();updateChart();return;}
            BigDecimal change=s.equity().subtract(s.budget);equityView.setText(euro.format(s.equity()));pnlView.setText((change.signum()>=0?"+":"")+euro.format(change)+" totaal t.o.v. botbudget");pnlView.setTextColor(change.signum()>=0?GREEN:RED);
            if(lastTrendRead!=s.lastUpdate){trend=LiveTrend.read(this,s.account);lastTrendRead=s.lastUpdate;updateChart();}
            TradingSettings liveSettings=Store.loadLiveDraft(this);
            LiveCore.Capital capital=new LiveCore.Capital(s,liveSettings,usable?snapshot.eur:null);
            cashCard.setText("Botkas\n"+euro.format(capital.cash));investedCard.setText("Positiewaarde\n"+euro.format(capital.marked));ordersHeader.setText("Open botposities ("+s.positions.size()+")");
            summary.setText("Toegewezen: "+euro.format(s.budget)+" · max. order "+euro.format(s.maxOrder)
                +"\nGerealiseerd "+euro.format(s.realized)
                +"\nAankoopkosten "+euro.format(capital.invested)
                +"\nTotale allocatielimiet ("+DisplayFormat.number(BigDecimal.valueOf(liveSettings.totalPct))+"%): "+euro.format(capital.ceiling)
                +"\nVrije allocatieruimte: "+euro.format(capital.headroom)
                +"\nRuimte voor aankopen* (vóór order- en risicolimieten): "+(usable?euro.format(capital.spendable):"onbekend")
                +"\n*Beschikbare ruimte is geen koopsignaal."
                +(s.pending==null?"":"\nOrder in afwikkeling: "+s.pending.market+(s.pending.buy?" · max. koopreservering (incl. buffer) "+euro.format(capital.pendingBuy):" · verkoop") )
                
                +"\nBotwaarde (laatste markering): "+euro.format(s.equity())+(s.blocked?"\nGEBLOKKEERD • controle nodig":""));
            String key=s.lastUpdate+":"+s.cash+":"+s.realized+":"+(s.pending==null?"":s.pending.id)+":"+s.events.hashCode()+":"+s.positions.size();
            if(!key.equals(listingsKey)){listingsKey=key;positions.removeAllViews();dustPositions.removeAllViews();events.removeAllViews();
            dustPositions.setVisibility(View.GONE);
            for(LiveCore.Position p:s.positions.values()){BigDecimal value=p.qty.multiply(p.last),profit=value.subtract(p.cost);TextView positionLabel=label(p.market+" • "+(profit.signum()>=0?"+":"")+euro.format(profit)+"\nWaarde "+euro.format(value)+" · inleg "+euro.format(p.cost)+"\nAantal "+DisplayFormat.number(p.qty)+" · stop "+DisplayFormat.number(p.stop)+" · doel "+DisplayFormat.number(p.target)+" "+p.exit+(p.trimmed?" • deelwinst genomen":"")+(p.dust?" • rest onder marktminimum":""),14,profit.signum()>=0?GREEN:RED);positionLabel.setOnClickListener(v->openMarket(p.market));positionLabel.setContentDescription("Marktgrafiek "+p.market+". "+positionLabel.getText());if(p.dust){if(dustPositions.getVisibility()!=View.VISIBLE){dustPositions.setVisibility(View.VISIBLE);dustPositions.addView(label("Restposities onder marktminimum",15,AMBER));}dustPositions.addView(positionLabel);}else positions.addView(positionLabel);}
            if(s.positions.isEmpty())positions.addView(label("Geen botposities",14,MUTED));
            if(s.pending!=null)events.addView(label("ORDER IN CONTROLE • "+s.pending.market+" • "+(s.pending.buy?"KOOP":"VERKOOP")+" • "+DisplayFormat.number(s.pending.qty)+" • nog niet bevestigd",14,AMBER));
            if(s.events.isEmpty())events.addView(label("Nog geen bevestigde transacties",14,MUTED));
            for(int i=0;i<Math.min(100,s.events.size());i++)events.addView(label(DisplayFormat.event(s.events.get(i)),14,WHITE));
            }
        }catch(Exception e){status.setText("Live opslagfout • niet gebruiken");start.setEnabled(false);setup.setEnabled(false);budgetButton.setEnabled(false);resume.setEnabled(false);}
    }
    private EditText field(LinearLayout f,String name,boolean secret,boolean decimal){
        f.addView(label(name,13,MUTED));EditText e=new EditText(this);e.setSingleLine(true);e.setTextColor(WHITE);
        e.setInputType(secret?InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD:decimal?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL:InputType.TYPE_CLASS_TEXT);
        f.addView(e);return e;
    }
    private void configure(){
        if(busy||LiveService.isBusy())return;
        setScreenshotsAllowed(false);
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(30,10,30,10);
        form.addView(label("Maak op de Bitvavo-website een API-key met lezen + handelen; GEEN opnamerechten. Gebruik IP-whitelist waar mogelijk. Deel de key/secret nooit in chat. Kies een eigen unieke operator-ID.",13,AMBER));
        EditText key=field(form,"API-key",true,false),secret=field(form,"API-secret",true,false),op=field(form,"Unieke operator-ID (heel getal)",false,true),
            budget=field(form,"Live startkapitaal (EUR)",false,true),max=field(form,"Absolute maximumorder (EUR)",false,true);
        ScrollView dialogScroll=new ScrollView(this);dialogScroll.addView(form);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("Live configureren").setView(dialogScroll).setNegativeButton("Annuleren",null).setPositiveButton("Opslaan en saldo toetsen",null).create();
        dlg.show();dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                if(LiveStore.load(this)!=null||LiveService.isBusy()||busy)return;
                LiveVault.Credentials c=new LiveVault.Credentials(key.getText().toString().trim(),secret.getText().toString().trim(),Long.parseLong(op.getText().toString().trim()));
                BigDecimal b=new BigDecimal(budget.getText().toString().replace(',','.')),m=new BigDecimal(max.getText().toString().replace(',','.'));
                LiveCore.State s=new LiveCore.State(c.fingerprint(),b,m);
                if(b.scale()>2||m.scale()>2||b.precision()>12||m.precision()>12)throw new IllegalArgumentException();
                key.setText("");secret.setText("");dlg.dismiss();busy=true;render();
                io.submit(()->{
                    String message;
                    try{
                        Map<String,LiveCore.Balance> balances=new LiveApi(c.key,c.secret,c.operator).balances();
                        LiveCore.Balance eurBalance=balances.get("EUR");
                        if(eurBalance==null||eurBalance.available.compareTo(b)<0)throw new IllegalStateException("Insufficient");
                        LiveVault.save(this,c);LiveStore.save(this,s);message="API verbonden • beschikbaar "+euro.format(eurBalance.available)+" • nog geen order";
                    }catch(Exception e){message="Instellen mislukt • controleer saldo, API-rechten en netwerk";}
                    finishIo(message);
                });
            }catch(Exception e){Toast.makeText(this,"Controleer sleutel, operator-ID en bedragen.",Toast.LENGTH_LONG).show();}
        });
    }
    private void editBudget(){
        if(busy||LiveService.isBusy())return;
        try{
            final LiveCore.State original=LiveStore.load(this);
            if(original==null||original.blocked||original.pending!=null||!original.positions.isEmpty())return;
            LinearLayout form=new LinearLayout(this);form.setOrientation(1);form.setPadding(dp(20),dp(10),dp(20),dp(10));
            form.addView(label("Vul het NIEUWE TOTALE botbudget in (niet alleen de bijstorting). Bestaande handelswinst/-verlies, historie en dagstop blijven behouden. De app controleert je beschikbare EUR-saldo. Er wordt geen geld verplaatst of order geplaatst.",14,MUTED));
            EditText newBudget=field(form,"Nieuw totaal botbudget (EUR)",false,true),newMax=field(form,"Maximumorder (EUR)",false,true);
            newBudget.setText(original.budget.toPlainString());newMax.setText(original.maxOrder.toPlainString());
            ScrollView dialogScroll=new ScrollView(this);dialogScroll.addView(form);
            AlertDialog dlg=new AlertDialog.Builder(this).setTitle("Live-botbudget wijzigen").setView(dialogScroll).setNegativeButton("Annuleren",null).setPositiveButton("Toets saldo en opslaan",null).create();
            dlg.show();dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    String a=newBudget.getText().toString().trim(),b=newMax.getText().toString().trim();
                    if(!a.matches("[0-9]{1,12}([.,][0-9]{1,2})?")||!b.matches("[0-9]{1,12}([.,][0-9]{1,2})?"))throw new IllegalArgumentException();
                    final BigDecimal budget=new BigDecimal(a.replace(',','.')),maximum=new BigDecimal(b.replace(',','.'));
                    if(budget.signum()<=0||maximum.signum()<=0||maximum.compareTo(budget)>0||budget.precision()>12||maximum.precision()>12)throw new IllegalArgumentException();
                    if(busy||!LiveService.beginBudgetEdit()){Toast.makeText(this,"Live-service nog actief • probeer later",Toast.LENGTH_LONG).show();return;}
                    dlg.dismiss();busy=true;render();
                    try{io.submit(()->{
                        String message;
                        try{
                            LiveCore.State current=LiveStore.load(this);LiveVault.Credentials c=LiveVault.load(this);
                            if(current==null||c==null||!current.account.equals(c.fingerprint())||current.budget.compareTo(original.budget)!=0||current.maxOrder.compareTo(original.maxOrder)!=0||current.lastUpdate!=original.lastUpdate||current.cash.compareTo(original.cash)!=0||current.blocked||current.pending!=null||!current.positions.isEmpty())throw new IllegalStateException();
                            Map<String,LiveCore.Balance> balances=new LiveApi(c.key,c.secret,c.operator).balances();LiveCore.Balance eurBalance=balances.get("EUR");
                            if(eurBalance==null)throw new IllegalArgumentException();
                            LiveCore.State adjusted=current.adjustedBudget(budget,maximum,eurBalance.available);
                            LiveStore.save(this,adjusted);
                            message="Budget opgeslagen: "+euro.format(adjusted.budget)+" • maximumorder "+euro.format(adjusted.maxOrder)+" • live blijft uit";
                        }catch(IllegalArgumentException ex){message="Budget niet gewijzigd • onvoldoende beschikbaar EUR of ongeldige bedragen";}
                        catch(Exception ex){message="Budget niet bevestigd • controleer saldo, live-status en verbinding";}
                        finally{LiveService.endBudgetEdit();}
                        finishIo(message);
                    });}catch(RejectedExecutionException ex){LiveService.endBudgetEdit();busy=false;render();}
                }catch(Exception ex){Toast.makeText(this,"Voer geldige positieve bedragen in; ordermaximum mag niet boven het budget liggen.",Toast.LENGTH_LONG).show();}
            });
        }catch(Exception ex){Toast.makeText(this,"Live-opslag niet beschikbaar",Toast.LENGTH_LONG).show();}
    }
    private void finishIo(String message){handler.post(()->{if(!destroyed){busy=false;accountStatus=message;render();}});}
    private void verify(){
        if(busy||LiveService.isBusy())return;busy=true;render();
        io.submit(()->{
            String message;
            try{
                LiveVault.Credentials c=LiveVault.load(this);if(c==null)throw new IllegalStateException();
                Map<String,LiveCore.Balance> balances=new LiveApi(c.key,c.secret,c.operator).balances();
                LiveCore.Balance eurBalance=balances.getOrDefault("EUR",new LiveCore.Balance(BigDecimal.ZERO,BigDecimal.ZERO));
                message="Bitvavo vrij "+euro.format(eurBalance.available)+" · gereserveerd "+euro.format(eurBalance.locked)+" • saldo gelezen, geen order";
            }catch(Exception e){message="Saldo niet beschikbaar • "+LiveFailure.describe(e);}
            finishIo(message);
        });
    }
    private void unlock(){
        if(busy||LiveService.isBusy())return;
        new AlertDialog.Builder(this).setTitle("Blokkade alleen na controle opheffen?")
            .setMessage("Controleer eerst zelf in Bitvavo alle orders, tegoeden en eventuele deeluitvoeringen. Het volgende saldo-onderzoek verifieert alleen dat de bekende botposities en het EUR-bedrag beschikbaar zijn. Er worden geen orders geplaatst.")
            .setNegativeButton("Annuleren",null).setPositiveButton("Controleer saldo",(d,w)->{
                if(busy||LiveService.isBusy())return;busy=true;render();
                io.submit(()->{String message;
                    try{
                        LiveCore.State s=LiveStore.load(this);LiveVault.Credentials c=LiveVault.load(this);
                        if(s==null||c==null||!s.account.equals(c.fingerprint())||s.pending!=null||!s.blocked||s.cash.signum()<0)throw new IllegalStateException();
                        Map<String,LiveCore.Balance> bs=new LiveApi(c.key,c.secret,c.operator).balances();
                        LiveCore.Balance eurBalance=bs.get("EUR");
                        if(eurBalance==null||eurBalance.available.compareTo(s.cash)<0)throw new IllegalStateException();
                        for(LiveCore.Position p:s.positions.values()){
                            LiveCore.Balance b=bs.get(p.market.substring(0,p.market.length()-4));
                            if(b==null||b.available.compareTo(p.qty)<0||b.locked.signum()!=0)throw new IllegalStateException();
                        }
                        if(LiveService.isBusy())throw new IllegalStateException();
                        s.blocked=false;s.status="Blokkade na handmatige controle opgeheven; service uit";LiveStore.save(this,s);
                        message="Saldo past bij administratie • live blijft uit";
                    }catch(Exception e){message="Blokkade blijft actief • handmatige afstemming nodig";}
                    finishIo(message);
                });
            }).show();
    }
    private String clock(long timestamp){
        return timestamp<=0?"—":new SimpleDateFormat("HH:mm:ss",new Locale("nl","NL")).format(new Date(timestamp));
    }
    private void confirmResume(){
        if(!LiveService.running||LiveService.entriesAllowed()||LiveService.resumeWaiting())return;
        try{
            LiveCore.State s=LiveStore.load(this);
            if(s==null||s.blocked||s.halted||s.pending!=null)return;
            new AlertDialog.Builder(this).setTitle("Nieuwe echte aankopen hervatten?")
                .setMessage("De volgende controle leest opnieuw het Bitvavo-saldo en controleert de botposities, verse koersen, dagverliesgrens en orderstatus. Pas na een volledig geslaagde controle mogen latere scans echte kooporders plaatsen. Een noodstop of nieuwe fout annuleert dit verzoek.")
                .setNegativeButton("Annuleren",null).setPositiveButton("Controleer en hervat",(d,w)->{
                    LiveService.requestResume();render();
                }).show();
        }catch(Exception e){status.setText("Live opslagfout • niet gebruiken");}
    }
    private void confirmStart(){
        try{
            LiveCore.State s=LiveStore.load(this);if(s==null||busy||LiveService.isBusy())return;
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},88);return;
            }
            boolean entries=s.pending==null&&!s.blocked&&!s.halted;
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(entries?"Echte spotorders toestaan?":"Ordercontrole starten?")
                .setMessage("Live botbudget "+euro.format(s.budget)+", maximum per aankoop "+euro.format(s.maxOrder)+". De bot kan automatisch kopen en verkopen met echt geld. Bij storing kunnen stops uitvallen. Handel botmunten niet tegelijk handmatig. Geen hefboom. "+(entries?"":"Nieuwe kooporders blijven geblokkeerd. Bij een blokkade zijn ook exits mogelijk niet beschikbaar.")+
                    (entries&&s.positions.isEmpty()?" Kies Alleen controle om zonder botposities of orders alleen saldo/marktdata te controleren. Hervatten vereist apart toestemming.":entries?" Alleen exits blokkeert aankopen. Bestaande posities kunnen echt worden verkocht.":""))
                .setNegativeButton("Annuleren",null).setPositiveButton(entries?"Start LIVE":"Controle starten",(d,w)->{
                    if(!LiveService.isBusy())startForegroundService(new Intent(this,LiveService.class).setAction(LiveService.START).putExtra("entries",entries));render();
                });
            if(entries)dialog.setNeutralButton(s.positions.isEmpty()?"Alleen controle":"Alleen exits",(d,w)->{
                if(!LiveService.isBusy())startForegroundService(new Intent(this,LiveService.class).setAction(LiveService.START).putExtra("entries",false));render();
            });
            dialog.show();
        }catch(Exception e){Toast.makeText(this,"Live configuratie niet leesbaar.",Toast.LENGTH_LONG).show();}
    }
}
