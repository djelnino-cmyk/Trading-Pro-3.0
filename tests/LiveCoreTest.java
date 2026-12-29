package nl.bitvavotradingpro.paper;

import java.util.*;
import java.math.*;

public final class LiveCoreTest {
    private static int checks=0;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    private static BigDecimal d(String x){return new BigDecimal(x);}
    private static LiveCore.State state(){return new LiveCore.State("account",d("1000"),d("50"));}
    private static final long T=EngineTest.T;
    private static final class Mock implements LiveCore.Broker {
        int posts,lookups;boolean timeout,unknown,unsettled,partial,failSave,foreign;
        LiveCore.Order last;LiveCore.State s;boolean persisted=false;
        Mock(LiveCore.State state){s=state;}
        public Map<String,LiveCore.Balance> balances(){
            Map<String,LiveCore.Balance> b=new HashMap<>();b.put("EUR",new LiveCore.Balance(d("2000"),d("0")));
            if(foreign)b.put("COIN0",new LiveCore.Balance(d("10"),d("0")));
            for(LiveCore.Position p:s.positions.values())b.put(p.market.substring(0,p.market.length()-4),new LiveCore.Balance(p.qty,d("0")));
            return b;
        }
        public LiveCore.Rule rule(String market){return new LiveCore.Rule(d("0.001"),d("100000"),d("5"),d("100000"),d("0.001"),3);}
        public void submit(LiveCore.Order o)throws Exception{
            if(!persisted||s.pending!=o)throw new AssertionError("POST without durable intent");
            posts++;last=o;if(timeout)throw new java.io.IOException("No response");
        }
        public LiveCore.Execution lookup(LiveCore.Order o)throws Exception{
            lookups++;if(unknown)throw new java.io.IOException("Unknown");
            BigDecimal qty=partial?o.qty.divide(d("2"),3,RoundingMode.DOWN):o.qty;
            BigDecimal quote=qty.multiply(o.price);
            return new LiveCore.Execution(o.id,o.market,o.buy,true,!unsettled,qty,quote,quote.multiply(d(".0025")),"EUR");
        }
        LiveCore core(){return new LiveCore(s,this,x->{if(failSave)throw new java.io.IOException("Disk fault");persisted=x.pending!=null;},TradingSettings.defaults());}
    }
    private static void warm(LiveCore c,boolean entries)throws Exception{
        for(int i=0;i<6;i++)c.step(EngineTest.quotes(1,10*(1+.002*i),T+i*30_000),T+i*30_000,()->entries,()->true);
    }
    public static void main(String[] args)throws Exception{
        LiveCore.State a=state();Mock m=new Mock(a);LiveCore c=m.core();warm(c,true);
        check(m.posts==1&&a.pending!=null,"live signal submits one durably recorded IOC intent");
        check(m.last.buy&&m.last.qty.multiply(m.last.price).multiply(d("1.01")).compareTo(a.maxOrder)<=0,"absolute order cap includes fee buffer");
        check(m.last.qty.scale()<=3&&m.last.price.remainder(d(".001")).signum()==0,"quantity and price match market precision");
        check(a.positions.isEmpty()&&a.cash.compareTo(a.budget)==0,"unconfirmed order not treated as position");
        m.unsettled=true;c.step(Collections.emptyList(),T+180000,()->true,()->true);
        check(m.posts==1&&a.pending!=null&&a.positions.isEmpty(),"unsettled fills cannot book position or create new order");
        m.unsettled=false;m.partial=true;c.step(Collections.emptyList(),T+210000,()->true,()->true);
        check(a.positions.size()==1&&a.pending==null&&m.posts==1,"terminal partial buy records actual executed quantity only");
        LiveCore.Position p=a.positions.values().iterator().next();
        check(p.qty.compareTo(m.last.qty)<0&&a.cash.add(p.cost).compareTo(a.budget)==0,"ledger accounts for actual fee and partial size");
        m.partial=false;c.step(EngineTest.quotes(1,p.target.doubleValue()*1.02,T+240000),T+240000,()->false,()->true);
        check(m.posts==2&&!m.last.buy&&m.last.qty.compareTo(p.qty)<=0,"exit still works with new entries paused and cannot oversell");
        c.step(Collections.emptyList(),T+270000,()->false,()->true);
        check(a.positions.isEmpty()&&a.realized.signum()>0,"confirmed exit records net realized result");
        check(a.learner.outcomes.size()==1&&a.learner.outcomes.get(0).pnl==a.realized.doubleValue(),"live learner records only actual confirmed full exit");
        check(a.learner.multiplier("COIN0-EUR",.01,false,1,a.learner.outcomes.get(0).strategy)==1,"one live trade cannot change ranking");
        LiveCore.State b=state();Mock bm=new Mock(b);bm.timeout=true;LiveCore bc=bm.core();warm(bc,true);
        check(b.pending!=null&&b.blocked&&bm.posts==1,"ambiguous POST latches block and keeps client ID");
        bm.unknown=true;bc.step(Collections.emptyList(),T+180000,()->true,()->true);
        check(bm.posts==1&&b.pending!=null,"lookup failure never replays POST");
        bm.unknown=false;bc=bm.core();bc.step(Collections.emptyList(),T+210000,()->true,()->true);
        check(bm.posts==1&&b.pending==null&&b.positions.size()==1&&b.blocked,"restart reconciles original intent exactly once and stays blocked");
        LiveCore.State f=state();Mock fm=new Mock(f);fm.foreign=true;warm(fm.core(),true);
        check(fm.posts==0,"existing external coin excluded from purchases");
        LiveCore.State paused=state();Mock pm=new Mock(paused);warm(pm.core(),false);check(pm.posts==0,"new orders require explicit arm");
        LiveCore.State bad=state();Mock dm=new Mock(bad);LiveCore dc=dm.core();
        for(int i=0;i<5;i++)dc.step(EngineTest.quotes(1,10*(1+.002*i),T+i*30000),T+i*30000,()->true,()->true);
        dm.failSave=true;boolean stopped=false;try{dc.step(EngineTest.quotes(1,10.1,T+150000),T+150000,()->true,()->true);}catch(Exception ex){stopped=true;}
        check(stopped&&dm.posts==0,"journal failure prevents real order");
        LiveCore.State stale=state();Mock sm=new Mock(stale);LiveCore sc=sm.core();
        for(int i=0;i<7;i++)sc.step(EngineTest.quotes(1,10+i,T+i*30000-300000),T+i*30000,()->true,()->true);
        check(sm.posts==0,"stale quotes cannot trade");
        check(LiveSignature.sign("secret",1700000000000L,"GET","/v2/balance","").equals("ce9a94857d1ec9779477d9159a19670a80ea11393e31f116950910225cfade55"),"HMAC request signing matches reference vector");
        System.out.println("ALL "+checks+" LIVE CORE CHECKS PASSED");
    }
}
