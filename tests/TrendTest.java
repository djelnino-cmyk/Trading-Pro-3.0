package nl.bitvavotradingpro.paper;

import java.util.*;

public final class TrendTest {
    static int checks;
    static void check(boolean b,String name){if(!b)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    static List<TrendAnalysis.Bar> bars(long now,boolean up){
        List<TrendAnalysis.Bar>b=new ArrayList<>();double last=100;
        for(int i=0;i<60;i++){double c=last*(1+(i%3==0?-.003: .003)*(up?1:-1));b.add(new TrendAnalysis.Bar(now-(60-i)*TrendAnalysis.BAR,last,Math.max(last,c)*1.001,Math.min(last,c)*.999,c,100));last=c;}return b;
    }
    public static void main(String[] args)throws Exception{
        long t=EngineTest.T;
        TrendAnalysis.Signal bull=TrendAnalysis.analyze(bars(t,true),t);
        check(bull.ready&&bull.bullish&&bull.m240>0,"multi-timeframe closed candles confirm bullish trend");
        check(!TrendAnalysis.analyze(bars(t,false),t).bullish,"bearish trend rejected");
        List<TrendAnalysis.Bar>b=bars(t,true);b.remove(9);check(!TrendAnalysis.analyze(b,t).ready,"missing candle refuses entry");
        b=bars(t,true);b.add(new TrendAnalysis.Bar(t,1,1000,1,1000,100));check(TrendAnalysis.analyze(b,t).m5==bull.m5,"open candle excluded");
        check(!TrendAnalysis.analyze(bars(t,true),t+600000).ready,"stale candles cannot authorize");
        b=bars(t,true);TrendAnalysis.Bar last=b.remove(b.size()-1);b.add(new TrendAnalysis.Bar(last.time,last.open,last.high*1.3,last.low,last.close*1.25,100));check(!TrendAnalysis.analyze(b,t).bullish,"anti-FOMO rejects price spike");
        TradingSettings s=TradingSettings.livePreset(2);LiveCore.State state=AdaptiveTest.state();AdaptiveTest.Mock mock=new AdaptiveTest.Mock(state);
        AdaptiveTest.warm(new LiveCore(state,mock,x->{},s,(m,n)->TrendAnalysis.unavailable()),t,true);
        check(mock.posts==0,"live candidate without candle confirmation never submits");
        state=AdaptiveTest.state();mock=new AdaptiveTest.Mock(state);AdaptiveTest.warm(new LiveCore(state,mock,x->{},s,(m,n)->bull),t,true);
        check(mock.posts==0,"invalid strongest rule and bounded second candle fetch do not bypass confirmation");
        state=AdaptiveTest.state();mock=new AdaptiveTest.Mock(state);
        LiveCore core=new LiveCore(state,mock,x->{},s,(m,n)->ProfitReplay.trend(m,true));
        for(int i=0;i<10&&mock.posts==0;i++){
            long n=t+i*30000L;
            core.step(Arrays.asList(AdaptiveTest.q("BBB-EUR",10+i*.025,n,1e6),AdaptiveTest.q("BTC-EUR",100,n,0)),n,()->true,()->true);
        }
        check(mock.posts==1&&mock.last.market.equals("BBB-EUR"),"confirmed bullish candidate and BTC reach existing mock order guard");
        PostTradeReview review=new PostTradeReview();review.add("AAA-EUR",t,10);Map<String,Engine.Quote> q=new HashMap<>();
        long n=t+900000;q.put("AAA-EUR",AdaptiveTest.q("AAA-EUR",11,n,1e6));review.update(q,n);
        check(review.entries.get(0).returns[0]>.09,"post-sale actual quote observed");
        review.update(Collections.emptyMap(),t+1900000);check(review.entries.get(0).done[1]&&Double.isNaN(review.entries.get(0).returns[1]),"missing post-sale quote not invented");
        check(new TradingSettings("Custom",15,1,5,80,40,.6,100000,.5,5,true).coinPct==40&&s.coinPct==25,"new manual per-coin cap keeps default unchanged");
        boolean rejected=false;try{new TradingSettings("Custom",15,1.1,5,80,40,.6,100000,.5,5,true);}catch(IllegalArgumentException ex){rejected=true;}check(rejected,"hard live risk cap unchanged");
        TradeLearner l=new TradeLearner();for(int i=0;i<2;i++)l.add(new TradeLearner.Outcome(t-i*1000,"AAA-EUR","s","Stop",false,1,.02,100,-2));check(l.recentLosses("AAA-EUR",t)==2,"repeated confirmed losses tracked");
        check(LiveCore.relativeStrengthAllows("BTC-EUR",.005,.02),"BTC is exempt from relative-strength filter");
        check(!LiveCore.relativeStrengthAllows("ALT-EUR",.011,.010),"altcoin must beat BTC by at least 0.20 percentage point");
        check(LiveCore.relativeStrengthAllows("ALT-EUR",.013,.010),"stronger altcoin passes relative-strength filter");
        check(LiveCore.relativeStrengthAllows("ALT-EUR",.012,.010),"boundary relative strength accepted");
        check(!LiveCore.relativeStrengthAllows("ALT-EUR",.010,Double.NaN),"missing benchmark refuses relative comparison");
        check(!LiveCore.relativeStrengthAllows("ALT-EUR",Double.NaN,.010),"non-finite candidate rejected when benchmark known");
        System.out.println("ALL "+checks+" TREND CHECKS PASSED");
    }
}
