package nl.bitvavotradingpro.paper;

import java.util.*;

public final class AutoLeverageTest {
    private static int checks=0;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    private static Engine.Quote q(){return EngineTest.q("AUTO-EUR",10,1e6,1000,1000,EngineTest.T);}
    private static AutoLeverage.Choice choose(Engine e,boolean shortSide,double momentum,double distance,double consistency){
        return AutoLeverage.choose(e,q(),shortSide,momentum,distance,consistency,TradeLearner.strategy(e.settings));
    }
    private static void seed(Engine e,boolean shortSide,int lev,double pnl,int n){
        String strategy=TradeLearner.strategy(e.settings);
        for(int i=0;i<n;i++)e.learner.add(new TradeLearner.Outcome(EngineTest.T,"AUTO-EUR",strategy,"Test",shortSide,lev,.012,100,pnl));
    }
    public static void main(String[] args){
        Engine e=Engine.newPaper();
        check(e.autoLeverage&&e.leverage==2,"new paper defaults to auto ceiling 2x");
        check(choose(e,false,.012,.02,1).leverage==2,"stable paper long can use 2x");
        check(choose(e,true,.012,.02,1).leverage==2,"stable paper short can use 2x");
        check(choose(e,false,.012,.04,1).leverage==1,"volatile long falls back to spot");
        check(choose(e,true,.012,.04,1).leverage==0,"volatile short is skipped, not opened at unsupported 1x");
        check(choose(e,false,.006,.02,1).leverage==1,"marginal signal does not use leverage");
        check(choose(e,false,.012,.02,.5).leverage==1,"choppy signal does not use leverage");
        check(choose(e,false,.039,.02,1).leverage==1,"price spike does not raise leverage");
        Engine.Quote wide=new Engine.Quote("AUTO-EUR",9.98,10.02,1000,1000,1e6,9,5,10000,EngineTest.T);
        check(AutoLeverage.choose(e,wide,false,.012,.02,1,TradeLearner.strategy(e.settings)).leverage==1,"wide spread prevents leverage");
        e.dayStart=1050;
        check(choose(e,false,.012,.02,1).leverage==1&&choose(e,true,.012,.02,1).leverage==0,"loss never triggers higher leverage");
        e.dayStart=1000;e.leverage=3;
        check(choose(e,false,.012,.02,1).leverage==2,"3x needs evidence");
        seed(e,false,2,12,19);
        check(choose(e,false,.012,.02,1).leverage==2,"19 outcomes insufficient for 3x");
        seed(e,false,2,12,1);
        check(choose(e,false,.012,.02,1).leverage==3,"sufficient comparable positive outcomes allow 3x under stricter gates");
        check(choose(e,true,.012,.02,1).leverage==2,"long evidence cannot justify short escalation");
        check(choose(e,false,.012,.025,1).leverage==2,"3x requires tighter range");
        e.leverage=2;
        check(choose(e,false,.012,.02,1).leverage==2,"configured ceiling always wins");
        e.leverage=10;
        check(choose(e,false,.012,.02,1).leverage==3,"automatic pilot never goes above 3x");
        seed(e,false,3,-15,20);
        check(choose(e,false,.012,.02,1).leverage==2,"negative comparable 3x results prevent 3x");
        seed(e,false,2,-15,40);
        check(choose(e,false,.012,.02,1).leverage==1,"negative 2x outcomes cause spot fallback");
        e.learner.adaptive=false;
        check(choose(e,false,.012,.02,1).leverage==2,"observer mode never uses learned escalation");
        // Actual entries, not only policy helper.
        Engine mixed=Engine.newPaper();mixed.leverage=3;
        for(int i=0;i<7;i++){
            long now=EngineTest.T+i*30_000;
            mixed.step(Arrays.asList(EngineTest.q("STABLE-EUR",10*(1+.002*i),1e6,1000,1000,now),
                EngineTest.q("VOLATILE-EUR",10*(1+.005*i),1e6,1000,1000,now)),now);
        }
        check(mixed.positions.get("STABLE-EUR").leverage==2&&mixed.positions.get("VOLATILE-EUR").leverage==1,"one account holds different chosen leverages simultaneously");
        check(mixed.positions.get("STABLE-EUR").leverageReason.contains("Rustig momentum"),"choice has recorded rationale");
        check(mixed.committed()<=mixed.equity()*mixed.settings.total()+.001&&mixed.cash>=0,"adaptive margin respects existing allocation and cash limits");
        Engine.Position stable=mixed.positions.get("STABLE-EUR");
        mixed.leverage=1;
        mixed.step(Arrays.asList(EngineTest.q("STABLE-EUR",stable.entry,1e6,1000,1000,EngineTest.T+210_000),
            EngineTest.q("VOLATILE-EUR",mixed.positions.get("VOLATILE-EUR").entry,1e6,1000,1000,EngineTest.T+210_000)),EngineTest.T+210_000);
        check(mixed.positions.get("STABLE-EUR").leverage==2,"open leverage remains unchanged after policy ceiling changes");
        System.out.println("ALL "+checks+" AUTO LEVERAGE CHECKS PASSED");
    }
}
