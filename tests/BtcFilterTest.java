package nl.bitvavotradingpro.paper;

import java.util.Arrays;

public final class BtcFilterTest extends ProfitReplay {
    static TrendAnalysis.Signal signal(double a,double b,double c){
        return new TrendAnalysis.Signal(true,true,"test","test",.003,a,b,c,60,.5,.005,.006);
    }
    static AltTrial last;
    static Result run(TrendAnalysis.Signal btc,boolean reversal,boolean paused)throws Exception{
        LiveCore.State s=new LiveCore.State("offline",d(800),d(150));
        PaperBroker b=new PaperBroker(s);
        LiveCore c=new LiveCore(s,b,x->{},TradingSettings.livePreset(2),
            (m,n)->m.equals("BTC-EUR")?btc:trend(m,true));
        for(int i=0;i<45;i++){
            long n=EngineTest.T+30000L*i;
            double price=i<12?10+i*.025:reversal?9.5:i<20?11.5:10.9;
            c.step(Arrays.asList(AdaptiveTest.q("BBB-EUR",price,n,1e6),
                AdaptiveTest.q("BTC-EUR",100,n,0)),n,()->!paused,()->true);
        }
        last=c.trial;
        return new Result(s,b);
    }
    static String statusAtSignal(TrendAnalysis.Signal btc)throws Exception{
        LiveCore.State s=new LiveCore.State("offline",d(800),d(150));
        LiveCore c=new LiveCore(s,new PaperBroker(s),x->{},TradingSettings.livePreset(2),(m,n)->btc);
        for(int i=0;i<=7;i++){
            long n=EngineTest.T+30000L*i;
            c.step(Arrays.asList(AdaptiveTest.q("BBB-EUR",10+i*.025,n,1e6),
                AdaptiveTest.q("BTC-EUR",100,n,0)),n,()->true,()->true);
        }
        return s.status;
    }
    public static void main(String[] args)throws Exception{
        TrendAnalysis.Signal soft=signal(-.002,-.01,-.015);
        Result win=run(soft,false,false);AltTrial up=last;Result loss=run(soft,true,false);
        win.print("soft BTC / alt rally");loss.print("soft BTC / alt reversal");
        if(args.length>0)return;
        check(win.b.buys==0&&win.b.sells==0&&win.state.cash.compareTo(d(800))==0,"rally shadow only");
        check(loss.b.buys==0&&loss.b.sells==0&&loss.state.cash.compareTo(d(800))==0,"loss shadow only");
        check(up.count==1&&up.wins==1&&up.sum>0,"positive observation");
        check(last.count==1&&last.wins==0&&last.sum<0,"negative observation");
        System.out.println(up.summary()+"\n"+last.summary());
        check(run(soft,false,true).b.buys==0&&last.count==1,"pause respected");
        AltTrial stale=new AltTrial();
        stale.open(AdaptiveTest.q("BBB-EUR",10,EngineTest.T,1e6),EngineTest.T);
        stale.update(java.util.Collections.emptyMap(),EngineTest.T+1000000);
        check(stale.missed==1&&stale.count==0,"no invented prices");
        check(run(signal(-.015,.01,.02),false,false).b.buys==0,"rapid BTC drop blocks");
        check(run(TrendAnalysis.unavailable(),false,false).b.buys==0,"unknown BTC blocks");
        check(!ProfitPolicy.relativeAllows("ALT-EUR",signal(.006,-.001,.02),soft),"falling alt rejected");
        check(!ProfitPolicy.relativeAllows("BTC-EUR",trend("BBB-EUR",true),soft),"no BTC exception");
        check(!ProfitPolicy.relativeAllows("ALT-EUR",trend("BBB-EUR",true),signal(0,.02,.02)),"small relative advantage rejected");
        check(statusAtSignal(signal(-.015,.01,.02)).contains("15m -1.50% (grens"),"15m trigger explained");
        check(statusAtSignal(signal(.001,-.03,.02)).contains("1u -3.00% (grens"),"hour trigger explained");
        check(statusAtSignal(signal(.001,.01,-.05)).contains("4u -5.00% (grens"),"4h trigger explained");
        check(statusAtSignal(TrendAnalysis.unavailable()).contains("BTC-data ontbreken"),"unavailable data explained");
        long now=EngineTest.T;
        java.util.List<TrendAnalysis.Bar> bars=TrendTest.bars(now,true);
        check(TrendAnalysis.analyze(bars.subList(0,30),now).reason.contains("30/50"),"insufficient bars counted");
        check(TrendAnalysis.analyze(bars,now+600000).reason.contains("verouderd"),"stale candle explained");
        bars.remove(20);
        check(TrendAnalysis.analyze(bars,now).reason.contains("onderbreking"),"gap explained");
        System.out.println("ALL "+checks+" BTC FILTER CHECKS PASSED");
    }
}
