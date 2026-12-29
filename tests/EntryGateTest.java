package nl.bitvavotradingpro.paper;

import java.math.BigDecimal;
import java.util.*;

public final class EntryGateTest {
    private static int checks;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    private static BigDecimal d(String x){return new BigDecimal(x);}
    private static final long T=EngineTest.T;
    private static final class Mock implements LiveCore.Broker {
        int posts, reads, rules; boolean failBalance, foreign; BigDecimal available=d("800");
        public Map<String,LiveCore.Balance> balances()throws Exception{
            reads++;
            if(failBalance)throw new java.io.IOException("mock only");
            return Collections.singletonMap("EUR",new LiveCore.Balance(available,BigDecimal.ZERO));
        }
        public LiveCore.Rule rule(String market){rules++;return new LiveCore.Rule(d("0.001"),d("100000"),d("5"),d("100000"),d("0.001"),3);}
        public void submit(LiveCore.Order o){posts++;}
        public LiveCore.Execution lookup(LiveCore.Order o){throw new AssertionError("No real transport");}
    }
    private static LiveCore.State state(){return new LiveCore.State("account",d("800"),d("800"));}
    public static void main(String[] args)throws Exception{
        EntryGate gate=new EntryGate();gate.start(true,"start");
        check(gate.allowed(),"explicit initial authorization");
        gate.fault("simulated network error");
        check(!gate.allowed()&&!gate.waiting(),"transient error disarms entries");
        check(!gate.complete(-1,true,"")&&!gate.allowed(),"successful scan never auto-rearms");
        check(gate.request()&&!gate.allowed()&&gate.waiting(),"explicit resume requests preflight only");
        long token=gate.token();
        gate.pause("manual stop");
        check(!gate.complete(token,true,"")&&!gate.allowed(),"manual stop invalidates in-flight preflight");
        check(gate.lastFault().equals("simulated network error"),"pause does not erase original fault");
        gate.request();token=gate.token();gate.fault("new fault");
        check(!gate.complete(token,true,"")&&!gate.allowed(),"fresh fault cancels pending request");
        gate.request();token=gate.token();
        check(!gate.complete(token,false,"not ready")&&!gate.allowed()&&!gate.waiting(),"failed preflight stays stopped");
        Mock m=new Mock(); LiveCore.State s=state();LiveCore core=new LiveCore(s,m,x->{},TradingSettings.defaults());
        for(int i=0;i<6;i++)core.step(EngineTest.quotes(1,10*(1+.002*i),T+i*30_000),T+i*30_000,gate::allowed,()->true);
        check(m.posts==0&&core.signalCount>0,"strong signal while paused cannot buy");
        check(core.balanceSnapshot!=null&&core.balanceSnapshot.at>0&&core.balanceSnapshot.eur.available.compareTo(d("800"))==0&&m.reads==6,"balance diagnostics work with entries paused");
        gate.request();token=gate.token();
        core.step(EngineTest.quotes(1,10.12,T+180000),T+180000,gate::allowed,()->true);
        check(core.resumeReady&&m.posts==0,"fresh preflight does not place buy");
        check(gate.complete(token,core.resumeReady,"")&&gate.allowed(),"explicit resume with valid preflight arms future scans");
        core.step(EngineTest.quotes(1,10.14,T+210000),T+210000,gate::allowed,()->true);
        check(m.posts==1&&s.pending!=null,"next eligible scan may issue exactly one mock order");
        LiveCore.State low=state();Mock lm=new Mock();lm.available=d("799");LiveCore lc=new LiveCore(low,lm,x->{},TradingSettings.defaults());
        lc.step(EngineTest.quotes(1,10,T),T,()->false,()->true);
        check(low.blocked&&!lc.resumeReady&&lm.posts==0,"insufficient EUR retains hard block");
        Mock stale=new Mock();LiveCore.State st=state();LiveCore sc=new LiveCore(st,stale,x->{},TradingSettings.defaults());
        sc.step(Collections.emptyList(),T,()->false,()->true);
        check(stale.reads==1&&sc.balanceSnapshot!=null&&sc.balanceSnapshot.at>0&&sc.freshCount==0&&!sc.resumeReady&&stale.posts==0,"balance checked even with no fresh quotes, no rearm");
        stale.failBalance=true;
        boolean thrown=false;try{sc.step(EngineTest.quotes(1,10,T),T,()->false,()->true);}catch(java.io.IOException e){thrown=true;}
        check(thrown&&!sc.resumeReady&&stale.posts==0,"failed balance cannot enable resume");
        LiveCore.State bad=state();Mock bm=new Mock();LiveCore bc=new LiveCore(bad,bm,x->{throw new java.io.IOException("mock storage failure");},TradingSettings.defaults());
        gate.pause("test");gate.request();token=gate.token();thrown=false;
        try{bc.step(EngineTest.quotes(1,10,T),T,gate::allowed,()->true);}catch(java.io.IOException e){thrown=true;gate.fault("journal");}
        check(thrown&&!gate.complete(token,true,"")&&!gate.allowed()&&bm.posts==0,"journal failure cancels resume");
        Mock probe=new Mock();LiveCore pc=new LiveCore(state(),probe,x->{},TradingSettings.defaults());
        check(pc.probeRule(EngineTest.quotes(1,10,T),T)!=null&&probe.rules==1&&probe.posts==0,"read-only market probe performs no order");
        check(pc.probeRule(Collections.emptyList(),T)==null&&probe.rules==1&&probe.posts==0,"no fresh market means no probe and no order");
        check(new LiveFailure(429,105).getMessage().equals("Bitvavo HTTP 429 / foutcode 105")&&LiveFailure.throttled(new LiveFailure(429,105)),"safe numeric API error classification");
        { EntryGate restored=new EntryGate();restored.restoreFault("previous error",123);check(!restored.allowed()&&restored.lastFaultAt()==123&&restored.lastFault().equals("previous error"),"restored diagnostics do not restore permission"); }
        System.out.println("ALL "+checks+" ENTRY GATE CHECKS PASSED");
    }
}
