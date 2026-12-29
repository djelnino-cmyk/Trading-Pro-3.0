package nl.bitvavotradingpro.paper;

import java.util.*;
import java.math.BigDecimal;
import org.json.JSONObject;

/** Real store, synthetic fills. No transport or credentials. */
public final class JournalTest extends ProfitReplay {
    static final class Fill implements LiveCore.Broker {
        LiveCore.Execution x;
        public Map<String,LiveCore.Balance> balances(){throw new AssertionError();}
        public LiveCore.Rule rule(String m){throw new AssertionError();}
        public void submit(LiveCore.Order o){throw new AssertionError();}
        public LiveCore.Execution lookup(LiveCore.Order o){return x;}
    }
    static LiveCore.State settle(StoreTest.TestContext ctx,LiveCore.State s,boolean buy,double qty,
            double price,double fee,String currency,long t)throws Exception{
        LiveCore.Order o=new LiveCore.Order(UUID.randomUUID().toString(),"ALT-EUR",buy,d(qty),d(price),.02,
            buy?"Momentum":"Stop-loss",t-1000,true);
        o.originVersion=buy?"fixture-A":"fixture-B";
        if(buy){o.learningStrategy="live-v17|test";o.learningMomentum=.01;}
        s.pending=o;LiveStore.save(ctx,s);
        s=LiveStore.load(ctx);
        Fill f=new Fill();f.x=new LiveCore.Execution(o.id,o.market,buy,true,true,o.qty,o.qty.multiply(o.price),d(fee),currency);
        LiveCore core=new LiveCore(s,f,state->LiveStore.save(ctx,state),TradingSettings.livePreset(2));
        core.appVersion="fixture-C";
        core.step(Collections.emptyList(),t,()->false,()->true);
        return LiveStore.load(ctx);
    }
    public static void main(String[] args)throws Exception{
        StoreTest.TestContext ctx=new StoreTest.TestContext();
        long t=EngineTest.T;
        LiveCore.State s=settle(ctx,new LiveCore.State("offline",d(800),d(150)),true,10,10,.1,"ALT",t);
        LiveCore.Position p=s.positions.get("ALT-EUR");
        check(p.confirmedAt==t&&p.originVersion.equals("fixture-A")&&p.entryReason.equals("Momentum"),"origin survives pending restart");
        check(p.qty.compareTo(d(9.9))==0&&p.feesBase.compareTo(d(.1))==0,"base fee affects quantity exactly once");
        s=settle(ctx,s,false,4,9,.09,"EUR",t+30000);
        p=s.positions.get("ALT-EUR");
        check(p.netConfirmed.compareTo(s.realized)==0&&p.feesEur.compareTo(d(.09))==0,"partial P&L persisted");
        check(s.events.get(0).contains("Deelverkoop")&&s.learner.outcomes.isEmpty(),"no premature close");
        JSONObject old=new JSONObject(ctx.values.get("state"));
        JSONObject pos=old.getJSONArray("positions").getJSONObject(0);
        for(String k:new String[]{"confirmedAt","originVersion","entryReason","feesEur","feesBase","netConfirmed"})pos.remove(k);
        s=settle(ctx,s,false,5.9,11,.16,"EUR",t+60000);
        String event=DisplayFormat.event(s.events.get(0));
        check(s.positions.isEmpty()&&s.realized.compareTo(d(.65))==0&&s.cash.compareTo(d(800.65))==0,"net equals proceeds minus cost across sales");
        check(event.contains("netto hele positie €0,65")&&event.contains("kosten totaal €0,25 + ALT 0,1"),"native fees separate and full net shown");
        check(event.contains("fixture-A")&&event.contains("Stop-loss")&&event.contains("Momentum")&&event.contains("Bevestigd"),"entry and exit context");
        check(s.learner.outcomes.size()==1&&s.learner.outcomes.get(0).pnl==.65,"one learned close");
        ctx.values.put("state",old.toString());
        LiveCore.State legacy=LiveStore.load(ctx);
        check(legacy.positions.get("ALT-EUR").confirmedAt==0&&legacy.positions.get("ALT-EUR").qty.compareTo(d(5.9))==0,"legacy partial retained");
        legacy=settle(ctx,legacy,false,5.9,11,.16,"EUR",t+60000);
        String line=legacy.events.get(0);
        check(line.contains("Instap onbekend")&&line.contains("versie onbekend")&&line.contains("kosten totaal onbekend")&&line.contains("netto hele positie €0,65"),"legacy unknowns explicit, known net preserved");
        System.out.println("ALL "+checks+" JOURNAL CHECKS PASSED");
    }
}
