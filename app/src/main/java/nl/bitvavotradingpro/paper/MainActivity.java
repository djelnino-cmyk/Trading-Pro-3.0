package nl.bitvavotradingpro.paper;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int BG=0xff0c121c,PANEL=0xff172332,LINE=0xff2a394b,WHITE=0xffeff5fb,
            MUTED=0xff9aabbe,GREEN=0xff58e2ab,RED=0xffff8393,AMBER=0xffffc875;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final NumberFormat euro=NumberFormat.getCurrencyInstance(new Locale("nl","NL"));
    private LinearLayout page,positions,activity;
    private TextView status,balance,pnl,cash,exposure,dayrisk,market,detail,gross,scanDetail,riskSummary,capitalSummary;
    private Button start,reset,leverageButton,settingsButton,learningToggle,learningClear;
    private TextView learningStatus,learningStats,learningLast;
    private CurveView chart;
    private final Runnable refresh=new Runnable(){public void run(){render();handler.postDelayed(this,1500);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        page=new LinearLayout(this);page.setOrientation(1);page.setPadding(dp(20),dp(18),dp(20),dp(32));scroll.addView(page);
        LinearLayout heading=row(page);
        TextView header=label("Trading Pro 3.0",25,WHITE,true);heading.addView(header,new LinearLayout.LayoutParams(0,-2,1));
        settingsButton=button("⚙ Settings",LINE,WHITE);heading.addView(settingsButton,new LinearLayout.LayoutParams(dp(105),dp(44)));
        settingsButton.setOnClickListener(v->settingsMenu());
        TextView sub=label("BITVAVO  /  PAPER TRADING",12,GREEN,true);sub.setLetterSpacing(.08f);page.addView(sub);
        Button live=button("Open LIVE Trading",LINE,AMBER);page.addView(live,new LinearLayout.LayoutParams(-1,dp(45)));live.setOnClickListener(v->startActivity(new Intent(this,LiveActivity.class)));
        Button marketChart=button("Marktgrafiek • candlesticks",LINE,WHITE);page.addView(marketChart,new LinearLayout.LayoutParams(-1,dp(44)));marketChart.setOnClickListener(v->startActivity(new Intent(this,MarketChartActivity.class)));
        gap(page,18);
        LinearLayout portfolio=panel(page);
        LinearLayout top=row(portfolio);
        top.addView(label("Portefeuille",14,MUTED,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView badge=label("SIMULATIE",11,GREEN,true);badge.setPadding(dp(9),dp(4),dp(9),dp(4));badge.setBackground(round(0xff164036,30));top.addView(badge);
        balance=label("€ 1.000,00",38,WHITE,true);portfolio.addView(balance);
        pnl=label("+ € 0,00 totaal",15,GREEN,true);portfolio.addView(pnl);
        chart=new CurveView();portfolio.addView(chart,new LinearLayout.LayoutParams(-1,dp(100)));gap(portfolio,10);
        LinearLayout stats=row(portfolio);
        cash=metric(stats,"Beschikbaar");exposure=metric(stats,"Netto posities");
        gap(portfolio,8);gross=label("Bruto blootstelling € 0,00",13,MUTED,false);portfolio.addView(gross);
        gap(page,12);
        LinearLayout controls=panel(page);status=label("Gepauzeerd",16,WHITE,true);controls.addView(status);
        detail=label("Paper trading gebruikt openbare marktgegevens, geen echt geld.",13,MUTED,false);controls.addView(detail);
        gap(controls,12);
        start=button("Start paper bot",GREEN,BG);controls.addView(start,new LinearLayout.LayoutParams(-1,dp(49)));
        start.setOnClickListener(v->toggle());
        gap(controls,8);
        reset=button("Reset simulatie",LINE,WHITE);controls.addView(reset,new LinearLayout.LayoutParams(-1,dp(45)));
        reset.setOnClickListener(v->confirmReset());
        gap(controls,8);
        leverageButton=button("Auto Leverage · max. 2×",LINE,WHITE);
        controls.addView(leverageButton,new LinearLayout.LayoutParams(-1,dp(45)));
        leverageButton.setOnClickListener(v->chooseLeverage());
        controls.addView(label("Bij Auto Leverage kiest de bot per nieuwe positie. Wijzig de limiet tijdens pauze zonder open posities.",12,MUTED,false));
        gap(page,18);
        page.addView(label("Zelflerende strategie",20,WHITE,true));gap(page,8);
        LinearLayout learned=panel(page);
        learningStatus=label("Leerdata verzamelen",16,GREEN,true);learned.addView(learningStatus);
        gap(learned,4);learningStats=label("",14,WHITE,false);learned.addView(learningStats);
        gap(learned,4);learningLast=label("",13,MUTED,false);learned.addView(learningLast);
        gap(learned,8);learningToggle=button("Adaptieve rangschikking",LINE,WHITE);
        learned.addView(learningToggle,new LinearLayout.LayoutParams(-1,dp(45)));learningToggle.setOnClickListener(v->toggleLearning());
        gap(learned,6);learningClear=button("Wis leergeheugen",LINE,WHITE);learned.addView(learningClear,new LinearLayout.LayoutParams(-1,dp(45)));learningClear.setOnClickListener(v->clearLearning());
        learned.addView(label("Minimaal 20 vergelijkbare afgeronde trades per groep; maximaal ±20% aanpassing van signaalprioriteit. Risicogrenzen blijven gelijk; Auto Leverage gebruikt dezelfde leerresultaten.",12,MUTED,false));
        gap(page,18);
        page.addView(label("Risicobewaking",20,WHITE,true));gap(page,8);
        LinearLayout risk=panel(page);
        dayrisk=label("Dagresultaat 0,00% / stop bij −5%",16,WHITE,true);risk.addView(dayrisk);gap(risk,6);
        riskSummary=label("",13,MUTED,false);risk.addView(riskSummary);gap(risk,4);
        capitalSummary=label("",13,MUTED,false);risk.addView(capitalSummary);gap(risk,4);
        market=label("Wacht op marktgegevens",13,GREEN,true);risk.addView(market);
        scanDetail=label("Koerspunten 0/6 · Signalen 0",13,MUTED,false);risk.addView(scanDetail);gap(risk,8);
        risk.addView(label("Simulatie: 0,25% fee + 0,10% slippage per uitvoering; marge 0,01% leenkosten/uur, 3% onderhoudsmarge en 2% liquidatiekosten. Stops kunnen worden overschreden.",12,MUTED,false));
        gap(page,18);
        page.addView(label("Open posities",20,WHITE,true));gap(page,8);positions=panel(page);
        gap(page,18);page.addView(label("Transactielog",20,WHITE,true));gap(page,8);activity=panel(page);
        gap(page,16);
        TextView warning=label("Trading Pro 3.0 • v0.18  •  Live spot is een aparte experimentele pilot. De bot start niet automatisch opnieuw na een reboot of systeemstop.",12,MUTED,false);
        page.addView(warning);
        setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30){
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                scroll.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return insets;
            });
            scroll.requestApplyInsets();
        }
    }
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(refresh);handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
    private void toggle(){
        if(BotService.running){
            new AlertDialog.Builder(this).setTitle("Bot pauzeren?").setMessage("Open papieren posities blijven staan; stops en koersbewaking werken niet tijdens pauze.")
                .setNegativeButton("Annuleren",null).setPositiveButton("Pauzeren",(d,w)->{
                    startService(new Intent(this,BotService.class).setAction(BotService.STOP));render();}).show();
        }else{
            try{Store.load(this);}catch(Exception e){new AlertDialog.Builder(this).setMessage("Lokale opslag kan niet worden gelezen. Reset alleen als verlies van de simulatiehistorie akkoord is.").setPositiveButton("OK",null).show();return;}
            if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},77);return;
            }
            launch();
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results){
        super.onRequestPermissionsResult(code,p,results);
        if(code==77){
            if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)launch();
            else new AlertDialog.Builder(this).setMessage("Sta meldingen toe om de paperbot zichtbaar te laten draaien.").setPositiveButton("OK",null).show();
        }
    }
    private void launch(){
        try{startForegroundService(new Intent(this,BotService.class));status.setText("Bot starten…");}
        catch(Exception e){status.setText("Start mislukt: "+e.getClass().getSimpleName());}
    }
    private void chooseLeverage(){
        if(BotService.running)return;
        try{
            Engine e=Store.load(this);if(!e.positions.isEmpty())return;
            String[] options={"Auto · max. 1× (spot)","Auto · max. 2×","Auto · max. 3×",
                "Handmatig · 1×","Handmatig · 2×","Handmatig · 3×","Handmatig · 5×","Handmatig · 10×"};
            new AlertDialog.Builder(this).setTitle("Kies paper-hefboom")
                .setItems(options,(dialog,index)->{
                    boolean auto=index<3;
                    int lev=auto?index+1:Engine.LEVERAGES[index-3];
                    if(lev==1){applyLeverage(lev,auto);return;}
                    new AlertDialog.Builder(this).setTitle((auto?"Auto · max. ":"Handmatig · ")+lev+"×")
                        .setMessage(auto?"Alleen paper. De bot kiest per positie; 3× vereist positieve vergelijkbare resultaten en rustige koersdata. Geen hogere hefboom na verlies. Zwakke shorts worden overgeslagen. Risicogrenzen blijven gelden.":"Alleen paper. Hefboom vergroot verliezen en liquidatierisico. De bot gebruikt deze vaste hefboom voor nieuwe posities.")
                        .setNegativeButton("Annuleren",null).setPositiveButton("Opslaan",(d,w)->applyLeverage(lev,auto)).show();
                }).setNegativeButton("Annuleren",null).show();
        }catch(Exception e){status.setText("Instellingen niet beschikbaar");}
    }
    private void applyLeverage(int lev,boolean auto){
        if(BotService.running)return;
        try{Engine e=Store.load(this);if(!e.positions.isEmpty())return;e.leverage=lev;e.autoLeverage=auto;
            if(!Store.save(this,e))throw new Exception();render();
        }catch(Exception e){status.setText("Opslaan hefboom mislukt");}
    }
    private void confirmReset(){
        if(BotService.running)return;
        new AlertDialog.Builder(this).setTitle("Simulatie resetten?").setMessage("Dit wist de paperposities, transacties en historie en herstelt het saldo naar € 1.000, Auto Leverage max. 2× en het standaardprofiel Aggressive. Het leergeheugen en je live-concept blijven bewaard.")
            .setNegativeButton("Annuleren",null).setPositiveButton("Resetten",(d,w)->{
                if(BotService.running)return;
                try{Engine old=Store.load(this);Engine next=Engine.newPaper();next.learner=old.learner;if(!Store.save(this,next))throw new Exception();render();}catch(Exception e){
                    new AlertDialog.Builder(this).setTitle("Opslag kan niet worden hersteld").setMessage("Volledig resetten kan ook het leergeheugen wissen. Weet je zeker dat je dit wilt?")
                        .setNegativeButton("Annuleren",null).setPositiveButton("Alles resetten",(dd,ww)->{
                            if(BotService.running)return;
                            try{if(!Store.save(this,Engine.newPaper()))throw new Exception();render();}catch(Exception ex){status.setText("Reset mislukt");}
                        }).show();
                }
            }).show();
    }
    private void toggleLearning(){
        if(BotService.running)return;
        try{
            Engine e=Store.load(this);e.learner.adaptive=!e.learner.adaptive;
            if(!Store.save(this,e))throw new IllegalStateException();render();
        }catch(Exception e){Toast.makeText(this,"Leerinstelling niet opgeslagen.",Toast.LENGTH_LONG).show();}
    }
    private void clearLearning(){
        if(BotService.running)return;
        new AlertDialog.Builder(this).setTitle("Leergeheugen wissen?").setMessage("Alle opgeslagen leerresultaten worden verwijderd. Saldo en posities blijven behouden. Eventuele nog open trades kunnen na sluiting weer nieuwe leerdata toevoegen.")
            .setNegativeButton("Annuleren",null).setPositiveButton("Wissen",(d,w)->{
                if(BotService.running)return;
                try{Engine e=Store.load(this);e.learner.outcomes.clear();e.learningDecision="Nog geen nieuw gekozen signaal";
                    if(!Store.save(this,e))throw new IllegalStateException();render();
                }catch(Exception e){Toast.makeText(this,"Wissen mislukt",Toast.LENGTH_LONG).show();}
            }).show();
    }
    private void render(){
        try{
            Engine e=Store.load(this);long now=System.currentTimeMillis();
            boolean isRunning=BotService.running;
            balance.setText(euro.format(e.equity()));
            double total=e.equity()-Engine.START;pnl.setText(signed(total)+" totaal ("+pct(total/Engine.START)+")");pnl.setTextColor(total>=0?GREEN:RED);
            cash.setText(euro.format(e.cash));exposure.setText(euro.format(e.invested()));
            gross.setText("Bruto blootstelling "+euro.format(e.gross())+"  ·  ingelegde marge/kosten "+euro.format(e.committed())+(e.positions.values().stream().anyMatch(x->x.leverage>1)?"  ·  rente "+euro.format(e.financing()):""));
            status.setText(BotService.notice);status.setTextColor(isRunning?GREEN:AMBER);
            detail.setText((e.lastUpdate>0?"Laatste verwerking: "+new SimpleDateFormat("HH:mm:ss",new Locale("nl","NL")).format(new Date(e.lastUpdate)):"Nog geen marktgegevens")
                +(e.anyStale(now)?"  ·  Positiewaarde verouderd":"")+(isRunning?"":"  ·  Geen koersbewaking"));
            start.setText(isRunning?"Pauzeer paper bot":"Start paper bot");start.setBackground(round(isRunning?AMBER:GREEN,12));
            reset.setEnabled(!isRunning);reset.setAlpha(isRunning?.45f:1f);
            boolean canChange=!isRunning&&e.positions.isEmpty();
            leverageButton.setEnabled(canChange);leverageButton.setAlpha(canChange?1f:.45f);
            leverageButton.setText(e.autoLeverage?"Auto Leverage · max. "+e.leverage+"×":"Vaste hefboom "+e.leverage+"×");
            riskSummary.setText("Max. "+num(e.settings.riskPct)+"% gepland risico per trade  ·  "+e.settings.maxPositions+" posities");
            capitalSummary.setText("Max. "+num(e.settings.totalPct)+"% eigen kapitaal  ·  "+num(e.settings.coinPct)+"% per nieuwe positie");
            settingsButton.setContentDescription("Settings, paper-profiel "+e.settings.profile);
            dayrisk.setText("Dagresultaat "+pct(e.dayPnl())+"  /  stop −"+num(e.settings.dayLossPct)+"%"+(e.halted?"  •  ACTIEF":""));dayrisk.setTextColor(e.halted?RED:WHITE);
            market.setText(e.settings.profile+"  ·  "+e.scanned+" actuele EUR-markten • "+e.eligible+" filtergeschikt");
            scanDetail.setText("Koerspunten max "+e.sampleMax+"/6 nodig · "+e.ready+" gereed · "+e.signals+" signalen");
            chart.values=e.curve;chart.invalidate();
            TradeLearner.Stats learned=e.learner.overall();
            learningStatus.setText(e.learner.adaptive?"Adaptieve prioriteit aan · paper":"Alleen observeren · paper");
            learningStats.setText(learned.count+" afgesloten trades in leergeheugen"+(learned.count==0?"":" · "+Math.round(100d*learned.wins/learned.count)+"% winsttrades\nTotaal netto "+signed(learned.pnl)));
            learningLast.setText("Laatste nieuwe positie: "+e.learningDecision+(learned.count>0?"\nLaatste afgesloten: "+e.learner.outcomes.get(learned.count-1).market+" "+signed(e.learner.outcomes.get(learned.count-1).pnl):""));
            learningToggle.setText(e.learner.adaptive?"Prioriteit uitzetten":"Prioriteit inschakelen");
            learningToggle.setEnabled(!isRunning);learningToggle.setAlpha(isRunning?.45f:1f);
            learningClear.setEnabled(!isRunning);learningClear.setAlpha(isRunning?.45f:1f);
            positions.removeAllViews();
            if(e.positions.isEmpty())positions.addView(label("Nog geen open paperposities.",14,MUTED,false));
            else for(Engine.Position p:e.positions.values()){
                line(positions,p.market+" "+p.direction()+" "+p.leverage+"×",signed(p.pnl()),p.pnl()>=0?GREEN:RED);
                positions.addView(label(euro.format(p.notional())+" bruto  •  "+euro.format(p.value())+" netto  •  stop "+price(p.stop)+"  •  doel "+price(p.target)
                    +(p.leverage>1?"  •  liq. ~"+price(p.liquidationPrice())+"  •  rente "+euro.format(p.financing()):"")+(p.exitReason.isEmpty()?"":"  •  "+p.exitReason),12,MUTED,false));
                if(!p.leverageReason.isEmpty())positions.addView(label(p.leverageReason,12,MUTED,false));rule(positions);
            }
            activity.removeAllViews();
            if(e.events.isEmpty())activity.addView(label("Transacties verschijnen hier na een signaal.",14,MUTED,false));
            else for(int i=0;i<Math.min(20,e.events.size());i++){
                Engine.Event x=e.events.get(i);line(activity,x.side+"  "+x.market,euro.format(x.eur),(x.side.equals("KOOP")||x.side.equals("SHORT"))?GREEN:x.side.equals("LIQUIDATIE")?RED:WHITE);
                activity.addView(label(new SimpleDateFormat("dd MMM HH:mm",new Locale("nl","NL")).format(new Date(x.time))+"  •  "+x.reason+((x.side.equals("VERKOOP")||x.side.equals("DEK SHORT")||x.side.equals("LIQUIDATIE"))?"  •  "+signed(x.pnl):""),12,MUTED,false));rule(activity);
            }
        }catch(Exception e){
            status.setText("Opslagfout • bot niet gebruiken");
        }
    }
    private String num(double n){return java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString();}
    private void settingsMenu(){
        try{
            Engine e=Store.load(this);TradingSettings live=Store.loadLiveDraft(this);
            String[] choices={"Paper Trading • "+e.settings.profile,"Live Trading • "+live.profile+" (spot)"};
            new AlertDialog.Builder(this).setTitle("Settings").setItems(choices,(d,i)->openSettings(i==1))
                .setNegativeButton("Sluiten",null).show();
        }catch(Exception e){new AlertDialog.Builder(this).setMessage("Instellingen konden niet worden geladen.").setPositiveButton("OK",null).show();}
    }
    private void openSettings(boolean live){
        try{
            Engine engine=Store.load(this);
            if(live&&LiveService.isBusy()){new AlertDialog.Builder(this).setMessage("Stop de live service voor je live-instellingen wijzigt. Open liveposities worden dan niet bewaakt.").setPositiveButton("OK",null).show();return;}
            if(!live&&(BotService.running||!engine.positions.isEmpty())){
                new AlertDialog.Builder(this).setMessage("Paper-instellingen wijzigen kan alleen als de bot gepauzeerd is en er geen open posities zijn. Live-instellingen alleen wijzigen als de live-service uit staat.").setPositiveButton("OK",null).show();return;
            }
            TradingSettings original=live?Store.loadLiveDraft(this):engine.settings;
            ScrollView scroll=new ScrollView(this);
            LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(dp(20),dp(8),dp(20),dp(12));scroll.addView(fields);
            fields.addView(label(live?"LIVE SPOT — dit profiel geldt bij de volgende live start. Echt geld; geen hefboom.":"PAPER — instellingen gelden bij de volgende botstart. Stops kunnen worden overschreden.",13,AMBER,true));
            TextView current=label("Profiel: "+original.profile,16,WHITE,true);fields.addView(current);
            Button presets=button("Kies handelsprofiel",LINE,WHITE);fields.addView(presets);gap(fields,8);
            String[] labels={"Max. gelijktijdige posities (1–15)","Gepland risico per trade % (0,1–1)","Dagverliesgrens % (0,5–5)",live?"Max. eigen kapitaal % (1–100)":"Max. eigen kapitaal % (1–80)",live?"Max. per coin % (1–40, dynamisch)":"Max. per positie % (1–10)","Momentumdrempel % (0,2–3)","Min. 24-uursvolume EUR (100.000+)","Max. spread % (0,05–0,5)","Cooldown na exit in minuten (1–60)"};
            EditText[] entries=new EditText[labels.length];
            for(int i=0;i<entries.length;i++){
                fields.addView(label(labels[i],13,MUTED,true));
                EditText edit=new EditText(this);edit.setSingleLine(true);edit.setTextColor(WHITE);
                edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|(i==0||i==8?0:android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL));
                fields.addView(edit,new LinearLayout.LayoutParams(-1,-2));entries[i]=edit;
            }
            fillSettings(entries,original);
            presets.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Handelsprofiel")
                .setItems(java.util.Arrays.copyOf(TradingSettings.PROFILES,4),(d,i)->{
                    TradingSettings preset=live?TradingSettings.livePreset(i):TradingSettings.preset(i);fillSettings(entries,preset);current.setText("Profiel: "+preset.profile);
                }).setNegativeButton("Annuleren",null).show());
            fields.addView(label("Handmatig aangepaste waarden worden als Custom opgeslagen. De maxima zijn pilotgrenzen, geen garantie tegen verliezen.",12,MUTED,false));
            if(live)fields.addView(label("Live startkapitaal en absolute maximumorder: invullen in Live instellen. Dynamische orderlimiet op basis van bovenstaande percentages. Geen live-hefboom. Boven 80% is er minder cashreserve; 100% gebruikt maximaal het vaste botbudget. Order-, risico- en dagverlieslimieten blijven actief.",13,MUTED,false));
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(live?"Live Trading instellingen":"Paper Trading instellingen")
                .setView(scroll).setNegativeButton("Annuleren",null).setPositiveButton("Opslaan",null).create();
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    double[] values=new double[entries.length];
                    for(int i=0;i<entries.length;i++)values[i]=Double.parseDouble(entries[i].getText().toString().trim().replace(',','.'));
                    if(values[0]!=Math.rint(values[0])||values[8]!=Math.rint(values[8])||values[0]<1||values[0]>15||values[8]<1||values[8]>60)throw new IllegalArgumentException();
                    TradingSettings chosen=new TradingSettings("Custom",(int)values[0],values[1],values[2],values[3],values[4],values[5],values[6],values[7],(int)values[8],live);
                    for(int i=0;i<4;i++){TradingSettings preset=live?TradingSettings.livePreset(i):TradingSettings.preset(i);if(chosen.sameValues(preset)){chosen=preset;break;}}
                    boolean saved;
                    if(live){
                        if(LiveService.isBusy()){Toast.makeText(this,"Live service is actief",Toast.LENGTH_LONG).show();return;}
                        if((chosen.totalPct>80&&chosen.totalPct>original.totalPct)||(chosen.coinPct>25&&chosen.coinPct>original.coinPct)){
                            final TradingSettings confirmed=chosen;
                            new AlertDialog.Builder(this).setTitle("Meer livekapitaal investeren?")
                                .setMessage("Je verlaagt de cashreserve. Dit verhoogt het verliesrisico. Er worden geen orders geplaatst door deze instelling op te slaan. Het nieuwe percentage geldt bij een volgende expliciete live-start.")
                                .setNegativeButton("Annuleren",null).setPositiveButton("Bevestig instelling",(d,w)->{
                                    try{if(LiveService.isBusy()||!Store.saveLiveDraft(this,confirmed))throw new IllegalStateException();
                                        dialog.dismiss();render();Toast.makeText(this,"Live-profiel opgeslagen",Toast.LENGTH_SHORT).show();
                                    }catch(Exception ex){Toast.makeText(this,"Instellingen niet opgeslagen",Toast.LENGTH_LONG).show();}
                                }).show();return;
                        }
                        saved=Store.saveLiveDraft(this,chosen);
                    }
                    else{
                        Engine latest=Store.load(this);
                        if(BotService.running||!latest.positions.isEmpty()){Toast.makeText(this,"Pauzeer eerst en wacht tot posities zijn gesloten.",Toast.LENGTH_LONG).show();return;}
                        latest.settings=chosen;saved=Store.save(this,latest);
                    }
                    if(!saved)throw new IllegalStateException("Opslag mislukt");
                    dialog.dismiss();render();Toast.makeText(this,live?"Live-profiel opgeslagen":"Paper-instellingen opgeslagen",Toast.LENGTH_SHORT).show();
                }catch(IllegalArgumentException ex){Toast.makeText(this,"Ongeldige waarde. Controleer alle grenzen; per positie mag niet hoger zijn dan totaal.",Toast.LENGTH_LONG).show();}
                catch(Exception ex){Toast.makeText(this,"Instellingen niet opgeslagen.",Toast.LENGTH_LONG).show();}
            });
        }catch(Exception e){Toast.makeText(this,"Instellingen niet beschikbaar",Toast.LENGTH_LONG).show();}
    }
    private void fillSettings(EditText[] f,TradingSettings s){
        double[] a={s.maxPositions,s.riskPct,s.dayLossPct,s.totalPct,s.coinPct,s.momentumPct,s.minimumVolume,s.spreadPct,s.cooldownMinutes};
        for(int i=0;i<f.length;i++)f[i].setText(num(a[i]));
    }
    private String signed(double x){return (x>=0?"+":"−")+euro.format(Math.abs(x));}
    private String pct(double x){return String.format(new Locale("nl","NL"),"%+.2f%%",x*100);}
    private String price(double x){return String.format(Locale.US,"%.8f",x).replaceAll("0+$","").replaceAll("\\.$","");}
    private int dp(float x){return Math.round(getResources().getDisplayMetrics().density*x);}
    private GradientDrawable round(int fill,int radius){GradientDrawable b=new GradientDrawable();b.setColor(fill);b.setCornerRadius(dp(radius));return b;}
    private TextView label(String t,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(true);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;
    }
    private LinearLayout panel(LinearLayout parent){
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setBackground(round(PANEL,18));box.setPadding(dp(16),dp(14),dp(16),dp(14));parent.addView(box,new LinearLayout.LayoutParams(-1,-2));return box;
    }
    private LinearLayout row(LinearLayout parent){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);parent.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    private TextView metric(LinearLayout r,String name){
        LinearLayout col=new LinearLayout(this);col.setOrientation(1);r.addView(col,new LinearLayout.LayoutParams(0,-2,1));
        col.addView(label(name,12,MUTED,false));TextView t=label("—",20,WHITE,true);col.addView(t);return t;
    }
    private Button button(String text,int bg,int color){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(color);b.setBackground(round(bg,12));return b;}
    private void gap(LinearLayout p,int h){View v=new View(this);p.addView(v,new LinearLayout.LayoutParams(-1,dp(h)));}
    private void rule(LinearLayout p){View v=new View(this);v.setBackgroundColor(LINE);LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,dp(1));l.setMargins(0,dp(10),0,dp(10));p.addView(v,l);}
    private void line(LinearLayout p,String a,String b,int c){LinearLayout r=row(p);r.addView(label(a,15,WHITE,true),new LinearLayout.LayoutParams(0,-2,1));r.addView(label(b,15,c,true));}
    private final class CurveView extends View{
        List<Double> values=Collections.emptyList(); final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        CurveView(){super(MainActivity.this);}
        @Override public void onDraw(Canvas c){
            super.onDraw(c);float w=getWidth(),h=getHeight(),margin=dp(8);
            paint.setColor(LINE);paint.setStrokeWidth(dp(1));
            for(int i=1;i<4;i++){float y=h*i/4;c.drawLine(0,y,w,y,paint);}
            if(values.size()<2){
                paint.setColor(GREEN);paint.setStrokeWidth(dp(2));c.drawLine(0,h/2,w,h/2,paint);return;
            }
            double min=Collections.min(values),max=Collections.max(values),range=Math.max(max-min,1);
            Path line=new Path();for(int i=0;i<values.size();i++){
                float x=(w-2*margin)*i/(values.size()-1)+margin;
                float y=(float)(h-margin-(values.get(i)-min)/range*(h-2*margin));if(i==0)line.moveTo(x,y);else line.lineTo(x,y);
            }
            int color=values.get(values.size()-1)>=values.get(0)?GREEN:RED;paint.setColor(color);paint.setStrokeWidth(dp(2));paint.setStyle(Paint.Style.STROKE);c.drawPath(line,paint);paint.setStyle(Paint.Style.FILL);
        }
    }
}
