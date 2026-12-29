package nl.bitvavotradingpro.paper;

import android.app.Activity;
import android.os.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;

/** Read-only public market screen, independent of the order engine. */
public final class MarketChartActivity extends Activity {
    private static final int BG=0xff0c121c,PANEL=0xff172332,LINE=0xff2a394b,WHITE=0xffeff5fb,MUTED=0xff9aabbe,GREEN=0xff58e2ab,RED=0xffff8393;
    private static final int[] COUNTS={20,40,80,160,240};
    private final ExecutorService io=Executors.newSingleThreadExecutor();private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable timer=()->load(false);
    private final SimpleDateFormat date=new SimpleDateFormat("dd MMM HH:mm",new Locale("nl","NL"));
    private LinearLayout page;private EditText marketInput;private Spinner intervals;private Button reload;private TextView title,details,status,zoomLabel;private CandleView chart;
    private boolean visible=false,destroyed=false,busy=false;private int zoom=2,loadedInterval=1;private String loadedMarket="BTC-EUR";private long retryAfter=0;
    private List<CandleFeed.Candle> candles=Collections.emptyList();
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);page=new LinearLayout(this);page.setOrientation(1);page.setPadding(dp(18),dp(16),dp(18),dp(24));scroll.addView(page);
        page.addView(label("Marktgrafiek",25,WHITE,true));page.addView(label("BITVAVO • OPENBARE KOERSEN",12,GREEN,true));button(page,"Terug naar portefeuille",v->finish());
        LinearLayout filters=panel(page);filters.addView(label("Kies EUR-markt",12,MUTED,false));marketInput=new EditText(this);marketInput.setTextColor(WHITE);marketInput.setSingleLine(true);marketInput.setHint("BTC-EUR");String preferred=getIntent().getStringExtra("market");marketInput.setText(preferred!=null&&preferred.matches("[A-Z0-9]{1,24}-EUR")?preferred:"BTC-EUR");filters.addView(marketInput);
        filters.addView(label("Interval per candle",12,MUTED,false));intervals=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,CandleFeed.INTERVALS);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);intervals.setAdapter(a);intervals.setSelection(1);filters.addView(intervals);reload=button(filters,"Marktgrafiek laden",v->load(true));
        LinearLayout card=panel(page);title=label("—",22,WHITE,true);card.addView(title);details=label("—",13,MUTED,false);card.addView(details);chart=new CandleView();card.addView(chart,new LinearLayout.LayoutParams(-1,dp(310)));
        LinearLayout row=new LinearLayout(this);Button minus=plainButton("−",v->changeZoom(1)),plus=plainButton("+",v->changeZoom(-1));minus.setContentDescription("Uitzoomen");plus.setContentDescription("Inzoomen");row.addView(minus,new LinearLayout.LayoutParams(0,dp(43),1));zoomLabel=label("80 candles",14,WHITE,true);zoomLabel.setGravity(Gravity.CENTER);row.addView(zoomLabel,new LinearLayout.LayoutParams(0,dp(43),2));row.addView(plus,new LinearLayout.LayoutParams(0,dp(43),1));card.addView(row);
        status=label("Koersdata laden…",13,MUTED,false);card.addView(status);card.addView(label("Groen: slot boven opening • rood: slot eronder. Volumebalken onderaan. De laatste candle kan nog wijzigen.",12,MUTED,false));setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30){scroll.setOnApplyWindowInsetsListener((v,i)->{Insets x=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());scroll.setPadding(x.left,x.top,x.right,x.bottom);return i;});scroll.requestApplyInsets();}
    }
    private int dp(float d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout panel(LinearLayout parent){LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(14),dp(10),dp(14),dp(12));card.setBackground(bg(PANEL,18));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(8),0,dp(8));parent.addView(card,p);return card;}
    private TextView label(String t,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(4),0,dp(4));if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    private Button plainButton(String name,View.OnClickListener click){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextColor(WHITE);b.setBackground(bg(LINE,10));b.setOnClickListener(click);return b;}
    private Button button(LinearLayout parent,String name,View.OnClickListener click){Button b=plainButton(name,click);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(44));p.setMargins(0,dp(4),0,dp(7));parent.addView(b,p);return b;}
    private void changeZoom(int delta){zoom=Math.max(0,Math.min(COUNTS.length-1,zoom+delta));zoomLabel.setText(COUNTS[zoom]+" candles");chart.invalidate();}
    @Override protected void onResume(){super.onResume();visible=true;load(candles.isEmpty());}
    @Override protected void onPause(){visible=false;ui.removeCallbacks(timer);super.onPause();}
    @Override protected void onDestroy(){destroyed=true;visible=false;ui.removeCallbacks(timer);io.shutdownNow();super.onDestroy();}
    private void schedule(){ui.removeCallbacks(timer);if(visible&&!destroyed)ui.postDelayed(timer,Math.max(30000,retryAfter-System.currentTimeMillis()));}
    private void load(boolean fromControls){
        if(!visible||destroyed||busy)return;
        if(System.currentTimeMillis()<retryAfter){status.setText("Koerslimiet bereikt • wacht voor nieuw verzoek");schedule();return;}
        String market=fromControls?marketInput.getText().toString().trim().toUpperCase(Locale.ROOT):loadedMarket;if(!market.contains("-"))market+="-EUR";
        int interval=fromControls?intervals.getSelectedItemPosition():loadedInterval;
        if(!market.matches("[A-Z0-9]{1,24}-EUR")){status.setText("Voer een geldige EUR-markt in, bijvoorbeeld BTC-EUR");return;}
        final String requestMarket=market;final int requestInterval=interval;busy=true;reload.setEnabled(false);intervals.setEnabled(false);status.setText("Openbare koersdata ophalen…");
        io.submit(()->{try{List<CandleFeed.Candle> result=CandleFeed.fetch(requestMarket,requestInterval);ui.post(()->{if(destroyed)return;candles=result;loadedMarket=requestMarket;loadedInterval=requestInterval;render();finishLoad();});}catch(Exception e){boolean throttle=e instanceof MarketFeed.Throttled;ui.post(()->{if(destroyed)return;if(throttle)retryAfter=System.currentTimeMillis()+900000;status.setText(throttle?"Koerslimiet • wacht 15 min":"Koersdata niet beschikbaar • controleer markt/netwerk. Vorige grafiek blijft zichtbaar.");finishLoad();});}});
    }
    private void finishLoad(){busy=false;reload.setEnabled(true);intervals.setEnabled(true);schedule();}
    private String price(double value){return String.format(Locale.US,"%s",java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString());}
    private void render(){title.setText(loadedMarket+" · "+CandleFeed.INTERVALS[loadedInterval]);if(candles.isEmpty()){details.setText("Geen transacties in dit interval");status.setText("Geen candles ontvangen");}else{CandleFeed.Candle c=candles.get(candles.size()-1);details.setText("€ "+price(c.close)+"\nOpen "+price(c.open)+"  Hoog "+price(c.high)+"\nLaag "+price(c.low)+"  Slot "+price(c.close)+"\nVolume "+price(c.volume));status.setText("Laatste candle: "+date.format(new Date(c.time))+" · opgehaald "+date.format(new Date()));}chart.invalidate();}
    private final class CandleView extends View{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final ScaleGestureDetector scale;
        CandleView(){super(MarketChartActivity.this);setContentDescription("Candlestickgrafiek met koers en volume; knijp of gebruik plus/min");scale=new ScaleGestureDetector(MarketChartActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){float factor=1;public boolean onScaleBegin(ScaleGestureDetector d){factor=1;return true;}public boolean onScale(ScaleGestureDetector d){factor*=d.getScaleFactor();if(factor>1.3f){changeZoom(-1);factor=1;}else if(factor<.77f){changeZoom(1);factor=1;}return true;}});}
        @Override public boolean onTouchEvent(MotionEvent e){if(e.getPointerCount()>1)getParent().requestDisallowInterceptTouchEvent(true);scale.onTouchEvent(e);if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)getParent().requestDisallowInterceptTouchEvent(false);return true;}
        private float y(double x,double lo,double hi,float t,float b){return b-(float)((x-lo)/(hi-lo))*(b-t);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float left=dp(3),right=getWidth()-dp(69),top=dp(9),bottom=getHeight()*.73f,volTop=bottom+dp(12),volBottom=getHeight()-dp(24);if(right<=left||bottom<=top)return;
            if(candles.isEmpty()){p.setColor(MUTED);p.setTextSize(dp(14));c.drawText("Wacht op koersdata",left,(top+bottom)/2,p);return;}
            long duration=CandleFeed.DURATIONS[loadedInterval],end=candles.get(candles.size()-1).time+duration,start=end-(long)COUNTS[zoom]*duration;double lo=Double.MAX_VALUE,hi=-Double.MAX_VALUE,maxVolume=0;List<CandleFeed.Candle> shown=new ArrayList<>();for(CandleFeed.Candle x:candles)if(x.time>=start){shown.add(x);lo=Math.min(lo,x.low);hi=Math.max(hi,x.high);maxVolume=Math.max(maxVolume,x.volume);}double pad=Math.max((hi-lo)*.07,hi*.00003);lo-=pad;hi+=pad;maxVolume=Math.max(maxVolume,1e-12);
            p.setTextSize(dp(10));p.setStyle(Paint.Style.FILL);for(int i=0;i<5;i++){float yy=top+i*(bottom-top)/4;p.setColor(LINE);p.setStrokeWidth(dp(1));c.drawLine(left,yy,right,yy,p);p.setColor(MUTED);String val=String.format(Locale.US,"%.6g",hi-(hi-lo)*i/4);c.drawText(val,right+dp(4),yy+dp(4),p);}float width=Math.max(1,(right-left)/COUNTS[zoom]*.66f);for(CandleFeed.Candle x:shown){float xx=left+(right-left)*(float)(((double)(x.time-start)+duration/2.0)/(end-start));int color=x.close>=x.open?GREEN:RED;p.setColor(color);p.setStrokeWidth(Math.max(1,dp(1)));c.drawLine(xx,y(x.high,lo,hi,top,bottom),xx,y(x.low,lo,hi,top,bottom),p);float yy1=y(Math.max(x.open,x.close),lo,hi,top,bottom),yy2=y(Math.min(x.open,x.close),lo,hi,top,bottom);c.drawRect(xx-width/2,yy1,xx+width/2,Math.max(yy1+1,yy2),p);p.setAlpha(145);c.drawRect(xx-width/2,volBottom-(float)(x.volume/maxVolume)*(volBottom-volTop),xx+width/2,volBottom,p);p.setAlpha(255);}p.setColor(MUTED);c.drawText(date.format(new Date(start)),left,getHeight()-dp(5),p);String t=date.format(new Date(end));c.drawText(t,right-p.measureText(t),getHeight()-dp(5),p);
        }
    }
}
