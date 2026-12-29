package nl.bitvavotradingpro.paper;

import java.util.*;
import java.math.*;

public final class AdaptiveTest {
    static int checks;
    static BigDecimal d(String x){return new BigDecimal(x);}
    static void check(boolean b,String name){if(!b)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    static Engine.Quote q(String name,double p,long t,double vol){return new Engine.Quote(name,p*.999,p*1.001,10000,10000,vol,9,5,100000,t);}
    static final class Mock implements LiveCore.Broker {
        LiveCore.State s;int posts,rules;boolean fail;LiveCore.Order last;Mock(LiveCore.State s){this.s=s;}
        public Map<String,LiveCore.Balance> balances(){Map<String,LiveCore.Balance> b=new HashMap<>();b.put("EUR",new LiveCore.Balance(d("2000"),d("0")));for(LiveCore.Position p:s.positions.values())b.put(p.market.replace("-EUR",""),new LiveCore.Balance(p.qty,d("0")));return b;}
        public LiveCore.Rule rule(String market)throws Exception{rules++;if(fail)throw new java.io.IOException("mock");return new LiveCore.Rule(d(".001"),d("100000"),market.equals("AAA-EUR")?d("500"):d("5"),d("100000"),d(".001"),3);}
        public void submit(LiveCore.Order o){if(s.pending!=o)throw new AssertionError("no persisted intent");posts++;last=o;}
        public LiveCore.Execution lookup(LiveCore.Order o){return new LiveCore.Execution(o.id,o.market,o.buy,true,true,o.qty,o.qty.multiply(o.price),d("0"),"EUR");}
    }
    static LiveCore.State state(){return new LiveCore.State("account",d("1000"),d("100"));}
    static void warm(LiveCore c,long t,boolean on)throws Exception{
        for(int i=0;i<6;i++)c.step(Arrays.asList(q("AAA-EUR",10+i*.1,t+i*30000,1e6),q("BBB-EUR",10+i*.03,t+i*30000,1e6)),t+i*30000,()->on,()->true);
    }
    public static void main(String[] args)throws Exception{
        long t=EngineTest.T;TradingSettings settings=TradingSettings.livePreset(2);
        AdaptiveScanner scan=new AdaptiveScanner();Engine.Quote last=null;
        for(int i=0;i<=120;i++){last=q("AAA-EUR",10+i*.02,t+i*30000,1e6+i*10000);scan.update(Collections.singletonList(last));}
        AdaptiveScanner.Metrics m=scan.metrics(last);
        check(m.m5>0&&m.m15>m.m5&&m.m60>m.m15,"5/15/60 minute history distinct");
        check(m.breakout&&m.volume5>0,"new high and rolling turnover increase detected");
        check(m.rankFactor()<=1.25,"scanner ranking factor bounded");
        last=q("AAA-EUR",15,t+4_000_000,1e6);scan.update(Collections.singletonList(last));
        check(Double.isNaN(scan.metrics(last).m60),"history gap resets without fabricated data");
        TradeLearner l=new TradeLearner();String base="live-v13|"+TradeLearner.strategy(settings);
        for(int i=0;i<19;i++)l.add(new TradeLearner.Outcome(t-1000,"AAA-EUR",base,"closed",false,1,.02,100,10));
        check(l.adaptiveMultiplier("AAA-EUR",.02,base,"trend-rustig",t)==1,"nineteen results cannot rerank");
        l.add(new TradeLearner.Outcome(t-1000,"AAA-EUR",base+"|regime=trend-rustig","closed",false,1,.02,100,10));
        double factor=l.adaptiveMultiplier("AAA-EUR",.02,base,"trend-rustig",t);
        check(factor>1&&factor<=1.2,"existing v13 and new context outcomes learn together");
        check(l.adaptiveMultiplier("AAA-EUR",.02,base,"trend-rustig",t+180L*86400000)<factor,"historical influence decays");
        check(l.adaptiveMultiplier("AAA-EUR",.02,"different-settings","trend-rustig",t)==1,"settings isolated");
        LiveCore.State s=state();Mock mock=new Mock(s);LiveCore core=new LiveCore(s,mock,x->{},settings);warm(core,t,true);
        check(mock.posts==1&&mock.last.market.equals("BBB-EUR")&&mock.rules==2,"strongest invalid exchange minimum falls through to second candidate");
        check(mock.last.qty.multiply(mock.last.price).multiply(d("1.01")).compareTo(s.maxOrder)<=0,"fallback preserves maximum order including buffer");
        check(core.scanDetails.get("AAA-EUR").contains("risicolimiet"),"scanner explains rejected market");
        LiveCore.State fail=state();Mock fm=new Mock(fail);fm.fail=true;
        boolean thrown=false;try{warm(new LiveCore(fail,fm,x->{},settings),t,true);}catch(java.io.IOException e){thrown=true;}
        check(thrown&&fm.posts==0,"API error never falls through to another order");
        LiveCore.State paused=state();Mock pm=new Mock(paused);warm(new LiveCore(paused,pm,x->{},settings),t,false);
        check(pm.posts==0,"paused scanner remains read only");
        LiveCore.Position p=LiveStrategyTest.position("BBB-EUR","10","10");
        LiveCore.Rule rule=LiveStrategyTest.RULE;
        check(LiveCore.trimQuantity(p,rule,d("11"),d("1000")).compareTo(d("4"))==0,"40 percent partial profit sizing");
        LiveCore.Position small=LiveStrategyTest.position("BBB-EUR",".6","10");
        check(LiveCore.trimQuantity(small,rule,d("11"),d("1000")).signum()==0,"no deliberate dust on partial profit");
        LiveCore.State trim=state();trim.positions.put(p.market,p);trim.cash=d("900");p.target=d("11.8");p.learningStrategy=base;p.learningMomentum=.02;p.learningCost=p.cost;
        Mock tm=new Mock(trim);LiveCore tc=new LiveCore(trim,tm,x->{},settings);
        for(int i=0;i<3;i++){long n=t+i*30000;tc.step(Collections.singletonList(q(p.market,10.6+i*.20,n,1e6)),n,()->true,()->true);}
        check(tm.posts==1&&LiveCore.TRIM.equals(tm.last.reason)&&!tm.last.buy,"confirmed rising winner prepares one partial exit");
        tc.step(Collections.emptyList(),t+90000,()->true,()->true);
        check(p.trimmed&&p.exit.isEmpty()&&p.qty.compareTo(d("6"))==0&&trim.learner.outcomes.isEmpty(),"partial fill preserves remaining trend and no premature learning");
        tc.step(Collections.singletonList(q(p.market,11.1,t+120000,1e6)),t+120000,()->true,()->true);
        check(tm.posts==1,"one-time trim never repeats");
        tc.step(Collections.singletonList(q(p.market,9.5,t+150000,1e6)),t+150000,()->false,()->true);
        check(tm.posts==2&&!tm.last.buy&&!LiveCore.TRIM.equals(tm.last.reason),"hard exit retains priority after trim and while paused");
        tc.step(Collections.emptyList(),t+180000,()->false,()->true);
        check(trim.positions.isEmpty()&&trim.learner.outcomes.size()==1&&Math.abs(trim.learner.outcomes.get(0).pnl-trim.realized.doubleValue())<.0000001,"partial plus final net outcome learned exactly once");
        AdaptiveScanner.Shadow shadow=new AdaptiveScanner.Shadow();
        Engine.Quote a=q("AAA-EUR",10,t,1e6),b=q("BBB-EUR",10,t,1e6);
        List<AdaptiveScanner.Candidate> rank=Arrays.asList(new AdaptiveScanner.Candidate(b,m,.01,.02,2,base),new AdaptiveScanner.Candidate(a,m,.02,.02,1,base));
        shadow.sample(new HashMap<>(),rank,t);
        Map<String,Engine.Quote> end=new HashMap<>();end.put("AAA-EUR",q("AAA-EUR",10.1,t+900000,1e6));end.put("BBB-EUR",q("BBB-EUR",11,t+900000,1e6));
        shadow.sample(end,Collections.emptyList(),t+900000);
        check(shadow.completed==1&&shadow.adaptiveSum>shadow.baseSum,"matched shadow comparison after costs");
        System.out.println("ALL "+checks+" ADAPTIVE CHECKS PASSED");
    }
}
