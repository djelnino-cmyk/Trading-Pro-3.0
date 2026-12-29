package nl.bitvavotradingpro.paper;

import java.math.*;
import java.util.*;

public final class LiveStrategyTest {
    static int checks;
    static BigDecimal d(String x){return new BigDecimal(x);}
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    static LiveCore.Position position(String m,String qty,String entry){
        BigDecimal e=d(entry), q=d(qty);
        LiveCore.Position p=new LiveCore.Position(m,q,q.multiply(e),e,e.multiply(d(".97")),e.multiply(d("1.075")),e,e);p.trailDistance=.03;return p;
    }
    static void mark(LiveCore.Position p,String price){p.last=d(price);p.high=p.high.max(p.last);}
    static final LiveCore.Rule RULE=new LiveCore.Rule(d(".001"),d("100000"),d("5"),d("100000"),d(".001"),3);
    static final class Mock implements LiveCore.Broker {
        LiveCore.State s;int posts;LiveCore.Order last;Mock(LiveCore.State s){this.s=s;}
        public Map<String,LiveCore.Balance> balances(){Map<String,LiveCore.Balance> b=new HashMap<>();
            b.put("EUR",new LiveCore.Balance(d("2000"),d("0")));
            for(LiveCore.Position p:s.positions.values())b.put(p.market.replace("-EUR",""),new LiveCore.Balance(p.qty,d("0")));return b;}
        public LiveCore.Rule rule(String m){return RULE;}
        public void submit(LiveCore.Order o){if(s.pending!=o)throw new AssertionError();posts++;last=o;}
        public LiveCore.Execution lookup(LiveCore.Order o){throw new AssertionError();}
    }
    public static void main(String[] args)throws Exception{
        TradingSettings s=TradingSettings.livePreset(2);long t=EngineTest.T;
        check(s.coinPct==25&&TradingSettings.preset(2).coinPct==10,"live cap 25%, paper unchanged");
        Engine.Quote q=EngineTest.q("AAA-EUR",10,1e6,10000,10000,t);
        double weak=LiveCore.allocation(s,q,.006,.02),strong=LiveCore.allocation(s,q,.03,.02);
        check(strong>weak&&strong<=.25&&weak>0,"stronger signal increases allocation within cap");
        check(LiveCore.allocation(s,q,.03,.05)<strong,"volatile signal reduces allocation");
        LiveCore.Position p=position("AAA-EUR","10","100");
        mark(p,"102.5");LiveCore.dynamicExit(p,false);
        check(p.exit.isEmpty()&&p.stop.compareTo(d("97"))==0,"small gains do not prematurely tighten or exit");
        mark(p,"108");LiveCore.dynamicExit(p,true);
        check(p.exit.isEmpty()&&p.target.compareTo(d("110"))>0&&p.stop.compareTo(d("100"))>0,"strong momentum extends target and protects gain");
        BigDecimal prior=p.stop;mark(p,"107");LiveCore.dynamicExit(p,false);
        check(p.exit.isEmpty()&&p.stop.equals(prior),"trailing stop never falls");
        mark(p,"104");LiveCore.dynamicExit(p,false);check(p.exit.equals("Trailing stop"),"reversal triggers protected exit");
        p=position("AAA-EUR","10","100");mark(p,"96");LiveCore.dynamicExit(p,true);check(p.exit.equals("Stop-loss"),"hard stop takes priority");
        p=position("AAA-EUR","10","100");mark(p,"108");LiveCore.dynamicExit(p,false);check(p.exit.equals("Take profit"),"weak momentum exits at target");
        p=position("AAA-EUR","10","100");mark(p,"115");LiveCore.dynamicExit(p,true);check(p.exit.isEmpty()&&p.target.compareTo(d("115"))>0,"strong winner may run beyond old 15% target");
        mark(p,"120");LiveCore.dynamicExit(p,true);check(p.exit.equals("Take profit"),"maximum target cannot extend beyond 20%");
        Deque<Engine.Quote> h=new ArrayDeque<>();
        for(int i=0;i<3;i++)h.add(EngineTest.q("AAA-EUR",10+i*.1,1e6,1000,1000,t+i*30000));
        check(LiveCore.strongMomentum(h,h.peekLast(),s),"three fresh rising quotes permit extension");
        check(!LiveCore.strongMomentum(h,EngineTest.q("AAA-EUR",11,1e6,1000,1000,t+180000),s),"stale samples cannot extend");
        check(LiveCore.belowMinimum(d(".3"),d("10"),RULE)&&!LiveCore.belowMinimum(d("1"),d("10"),RULE),"dust distinguished from sellable positions");
        LiveCore.State a=new LiveCore.State("account",d("1000"),d("1000"));
        LiveCore.Position dust=position("AAA-EUR",".3","10"),other=position("BBB-EUR","10","10");
        dust.exit="Stop-loss";other.exit="Stop-loss";a.positions.put(dust.market,dust);a.positions.put(other.market,other);a.cash=d("897");
        Mock m=new Mock(a);LiveCore core=new LiveCore(a,m,x->{},s);
        core.step(Arrays.asList(EngineTest.q("AAA-EUR",10,1e6,1000,1000,t),EngineTest.q("BBB-EUR",10,1e6,1000,1000,t)),t,()->false,()->true);
        check(dust.dust&&a.positions.get(dust.market)==dust&&m.posts==1&&m.last.market.equals("BBB-EUR")&&!m.last.buy,"dust retained, other exit proceeds");
        check(DisplayFormat.number(d(".0050499458201471037187625642552824891036659898238942")).equals("0,00504995"),"display rounds price without changing underlying value");
        check(DisplayFormat.event("VERKOOP AAA-EUR • 76.0300000000 EUR • resultaat -2.95").equals("VERKOOP AAA-EUR • 76,03 EUR • resultaat -2,95"),"historical EUR display rounded");
        System.out.println("ALL "+checks+" LIVE STRATEGY CHECKS PASSED");
    }
}
