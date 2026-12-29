package nl.bitvavotradingpro.paper;

import java.util.*;

public final class LearningTest {
    private static int checks=0;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    private static TradeLearner.Outcome outcome(String market,String strategy,boolean shortSide,int lev,double momentum,double result){
        return new TradeLearner.Outcome(EngineTest.T,market,strategy,"Stop-loss / target",shortSide,lev,momentum,100,result);
    }
    private static void seed(Engine e,int n){
        String strategy=TradeLearner.strategy(e.settings);
        for(int i=0;i<n;i++){
            e.learner.add(outcome("A-EUR",strategy,false,1,.012,-15));
            e.learner.add(outcome("B-EUR",strategy,false,1,.012,15));
        }
    }
    private static void twoMarkets(Engine e){
        for(int i=0;i<7;i++){
            long now=EngineTest.T+i*30_000;
            double price=10*(1+.002*i);
            e.step(Arrays.asList(EngineTest.q("A-EUR",price,1e6,1000,1000,now),EngineTest.q("B-EUR",price,1e6,1000,1000,now)),now);
        }
    }
    public static void main(String[] args){
        Engine e=new Engine();
        e.settings=new TradingSettings("Custom",1,1,5,80,10,.6,100000,.5,5);
        String strategy=TradeLearner.strategy(e.settings);
        double momentum=.012;
        seed(e,9); // Both contextual groups and aggregate momentum/side group below threshold.
        check(e.learner.multiplier("B-EUR",momentum,false,1,strategy)==1,"insufficient matched samples leave priorities unchanged");
        seed(e,21);
        check(e.learner.multiplier("B-EUR",momentum,false,1,strategy)>1,"profitable context ranked higher");
        check(e.learner.multiplier("A-EUR",momentum,false,1,strategy)<1,"losing context ranked lower");
        check(e.learner.multiplier("B-EUR",momentum,true,1,strategy)==1,"long results not applied to shorts");
        check(e.learner.multiplier("B-EUR",momentum,false,2,strategy)==1,"1x results not applied to 2x");
        check(e.learner.multiplier("B-EUR",momentum,false,1,"different settings")==1,"settings isolate learned outcomes");
        check(e.learner.multiplier("B-EUR",momentum,false,1,strategy)<=1.2&&e.learner.multiplier("A-EUR",momentum,false,1,strategy)>=.8,"priority modifiers bounded");
        twoMarkets(e);
        check(e.positions.size()==1&&e.positions.containsKey("B-EUR"),"trained priority actually influences entry when capital/position limits bind");
        check(e.committed()<=e.equity()*.10+.1,"trained priority does not increase allocation");
        Engine off=new Engine();off.settings=e.settings;seed(off,30);off.learner.adaptive=false;
        twoMarkets(off);
        check(off.positions.size()==1&&off.positions.containsKey("A-EUR"),"observer mode retains baseline deterministic ranking");
        // Partial exit accumulates exact realized PnL and adds a sample only once fully closed.
        Engine partial=new Engine();EngineTest.warm(partial,1);
        Engine.Position p=partial.positions.values().iterator().next();
        double entryCost=p.cost;
        partial.step(Collections.singletonList(EngineTest.q(p.market,p.stop*.98,1e6,p.qty/2,1000,EngineTest.T+210_000)),EngineTest.T+210_000);
        check(partial.positions.size()==1&&partial.learner.outcomes.isEmpty(),"partial fill does not train prematurely");
        partial.step(Collections.singletonList(EngineTest.q(p.market,p.entry,1e6,1000,1000,EngineTest.T+240_000)),EngineTest.T+240_000);
        check(partial.positions.isEmpty()&&partial.learner.outcomes.size()==1,"full close adds exactly one outcome");
        TradeLearner.Outcome x=partial.learner.outcomes.get(0);
        check(Math.abs(x.cost-entryCost)<1e-8&&Math.abs(x.pnl-partial.realized)<1e-8,"combined result includes original cost and full realized net PnL");
        partial.step(EngineTest.quotes(1,10,EngineTest.T+270_000),EngineTest.T+270_000);
        check(partial.learner.outcomes.size()==1,"closed trade not counted again next scan");
        Engine observer=new Engine();observer.learner.adaptive=false;EngineTest.warm(observer,1);
        Engine.Position op=observer.positions.values().iterator().next();
        observer.step(Collections.singletonList(EngineTest.q(op.market,op.target*1.01,1e6,1000,1000,EngineTest.T+210_000)),EngineTest.T+210_000);
        check(observer.learner.outcomes.size()==1&&observer.learner.outcomes.get(0).pnl>0,"observer still records successful trades");
        Engine legacy=new Engine();EngineTest.warm(legacy,1);
        Engine.Position lp=legacy.positions.values().iterator().next();lp.learningCost=0;lp.learningStrategy="";
        legacy.step(Collections.singletonList(EngineTest.q(lp.market,lp.target*1.01,1e6,1000,1000,EngineTest.T+210_000)),EngineTest.T+210_000);
        check(legacy.positions.isEmpty()&&legacy.learner.outcomes.isEmpty(),"legacy open position closes normally but is not incorrectly trained");
        Engine trailing=new Engine();EngineTest.warm(trailing,1);
        Engine.Position tp=trailing.positions.values().iterator().next();
        trailing.step(Collections.singletonList(EngineTest.q(tp.market,tp.entry*1.03,1e6,1000,1000,EngineTest.T+210_000)),EngineTest.T+210_000);
        trailing.step(Collections.singletonList(EngineTest.q(tp.market,tp.stop*.999,1e6,1000,1000,EngineTest.T+240_000)),EngineTest.T+240_000);
        check(trailing.learner.outcomes.size()==1&&"Trailing stop".equals(trailing.learner.outcomes.get(0).reason),"profitable ratcheted stop is labelled trailing stop");
        for(int i=0;i<700;i++)e.learner.add(outcome("CAP-EUR",strategy,false,1,.03,99));
        check(e.learner.outcomes.size()==TradeLearner.CAPACITY&&e.learner.outcomes.get(0).market.equals("CAP-EUR"),"rolling memory bounds and evicts old outcomes");
        check(e.learner.multiplier("CAP-EUR",.03,false,1,strategy)==1.2,"extreme profits are clipped and cannot dominate rank beyond bound");
        System.out.println("ALL "+checks+" LEARNING CHECKS PASSED");
    }
}
