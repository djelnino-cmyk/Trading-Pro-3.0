package nl.bitvavotradingpro.paper;

import java.math.BigDecimal;
import java.util.UUID;

public final class CapitalTest {
    static int checks;
    static BigDecimal d(String x){return new BigDecimal(x);}
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    static boolean eq(BigDecimal value,String expected){return value.compareTo(d(expected))==0;}
    public static void main(String[] args){
        TradingSettings original=TradingSettings.livePreset(2);
        TradingSettings full=new TradingSettings("Custom",15,1,5,100,25,.6,100000,.5,5,true);
        check(original.totalPct==80&&TradingSettings.preset(2).totalPct==80,"existing presets unchanged");
        boolean rejected=false;try{new TradingSettings("Custom",15,1,5,100,10,.6,100000,.5,5);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"paper still capped at 80%");
        rejected=false;try{new TradingSettings("Custom",15,1,5,101,25,.6,100000,.5,5,true);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"live cap cannot exceed 100%");
        LiveCore.State state=new LiveCore.State("account",d("800"),d("100"));
        state.cash=d("153");state.positions.put("AAA-EUR",new LiveCore.Position("AAA-EUR",d("1"),d("647"),d("647"),d("610"),d("700"),d("647"),d("634.62")));
        LiveCore.Balance balance=new LiveCore.Balance(d("153"),d("25"));
        LiveCore.Capital c=new LiveCore.Capital(state,original,balance);
        check(eq(c.invested,"647")&&eq(c.marked,"634.62")&&eq(c.ceiling,"630.096")&&eq(c.headroom,"0")&&eq(c.spendable,"0"),"80% allocation blocks new entry even with 153 EUR cash");
        c=new LiveCore.Capital(state,full,balance);
        check(eq(c.ceiling,"800")&&eq(c.headroom,"153")&&eq(c.spendable,"153"),"explicit full-budget mode releases original reserve even with marked loss");
        check(eq(c.free,"153")&&eq(c.reserved,"25"),"exchange locked not subtracted twice or added to cash");
        Engine.Quote q=EngineTest.q("BBB-EUR",10,1e6,10000,10000,EngineTest.T);
        check(c.allowed(state,full,q,.03,.02).compareTo(state.maxOrder)<=0,"absolute order cap still enforced");
        c=new LiveCore.Capital(state,full,new LiveCore.Balance(d("2000"),d("0")));
        check(eq(c.spendable,"153"),"unallocated exchange cash never used");
        c=new LiveCore.Capital(state,full,new LiveCore.Balance(d("152"),d("25")));
        check(eq(c.spendable,"0"),"ledger discrepancy cannot be hidden by exchange reservation");
        state.pending=new LiveCore.Order(UUID.randomUUID().toString(),"BBB-EUR",true,d("2"),d("10"),.03,"test",1000);
        c=new LiveCore.Capital(state,full,balance);
        check(eq(c.pendingBuy,"20.20")&&eq(c.spendable,"0"),"pending buy reservation displayed separately; no concurrent purchase");
        state.pending=null;state.blocked=true;
        check(eq(new LiveCore.Capital(state,full,balance).spendable,"0"),"hard block retained");
        state.blocked=false;state.halted=true;
        check(eq(new LiveCore.Capital(state,full,balance).spendable,"0"),"day halt retained");
        check(eq(new LiveCore.Capital(state,full,null).spendable,"0"),"missing balance never permits entry");
        System.out.println("ALL "+checks+" CAPITAL CHECKS PASSED");
    }
}
