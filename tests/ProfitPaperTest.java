package nl.bitvavotradingpro.paper;

import java.math.BigDecimal;

/** Assertions against the candidate. The same replay can be run on v0.16. */
public final class ProfitPaperTest extends ProfitReplay {
    public static void main(String[] args)throws Exception{
        Result down=replay(false,false,true),missing=replay(true,true,true),loss=replay(true,false,true),win=replay(true,false,false);
        down.print("bearish BTC + alt reversal");missing.print("missing BTC");loss.print("confirmed trend then reversal");win.print("confirmed trend then rally");
        check(down.b.buys==0&&down.state.equity().compareTo(d(800))==0,"bearish market rejects entries");
        check(missing.b.buys==0,"missing market data fails closed");
        check(loss.b.buys>0&&loss.b.sells>0&&loss.state.realized.signum()<0,"hard stop closes losing simulated trade");
        check(win.b.buys>0&&win.b.sells>0&&win.state.realized.signum()>0,"winner realizes simulated net profit");
        check(loss.b.fees.signum()>0&&win.b.fees.signum()>0,"paper fills deduct both real-modelled fee legs");
        Engine.Quote low=new Engine.Quote("X-EUR",9.999,10.001,100,100,1e6,9,5,10000,EngineTest.T);
        Engine.Quote wide=new Engine.Quote("X-EUR",9.975,10.025,100,100,1e6,9,5,10000,EngineTest.T);
        check(ProfitPolicy.worthwhile(low,.02)&&!ProfitPolicy.worthwhile(wide,.02),"spread-adjusted minimum net reward/risk");
        check(!ProfitPolicy.sellableAtStop(LiveStrategyTest.RULE,d(.5),d(10),.02),"reject buy leaving unsellable stop notional");
        check(ProfitPolicy.sellableAtStop(LiveStrategyTest.RULE,d(1),d(10),.03),"adequate notional stays eligible");
        check(ProfitPolicy.distance(.02,trend("BTC-EUR",true))==.02,"ATR never lowers original stop distance");
        check(!ProfitPolicy.relativeAllows("ALT-EUR",trend("BTC-EUR",true),trend("BTC-EUR",true)),"relative strength requires actual outperformance");
        TradeLearner l=new TradeLearner();long t=EngineTest.T;String strategy=ProfitPolicy.VERSION+"|s";
        for(int i=0;i<20;i++)l.add(new TradeLearner.Outcome(t-i*1000,"ALT-EUR",strategy+"|regime=trend","Stop",false,1,.02,100,-2));
        check(l.lossPause("ALT-EUR",strategy,"trend",t),"repeated losses pause coin entries");
        check(l.lossPause("OTHER-EUR",strategy,"trend",t),"negative net regime pauses after adequate sample");
        check(!l.lossPause("OTHER-EUR",strategy,"trend",t+6*3600000L),"regime pause expires");
        check(!l.lossPause("OTHER-EUR","other","trend",t),"strategy versions isolated");
        LiveCore.Position p=LiveStrategyTest.position("BBB-EUR","10","100");p.learningStrategy=strategy;p.trailDistance=.02;
        LiveStrategyTest.mark(p,"104");LiveCore.dynamicExit(p,false);
        check(p.stop.compareTo(d(101))>=0,"profitable trail activates earlier for new positions");
        BigDecimal before=p.stop;LiveStrategyTest.mark(p,"103");LiveCore.dynamicExit(p,false);
        check(p.stop.compareTo(before)>=0,"trail never relaxes");
        System.out.println("ALL "+checks+" PROFIT PAPER CHECKS PASSED");
    }
}
