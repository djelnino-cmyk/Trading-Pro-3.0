package nl.bitvavotradingpro.paper;
import android.content.*;
import java.util.*;

public final class StoreTest {
    static final class TestContext extends Context {
        final Map<String,String> values=new HashMap<>();
        boolean fail=false;
        public SharedPreferences getSharedPreferences(String name,int mode){
            return new SharedPreferences(){
                public String getString(String k,String d){return values.getOrDefault(k,d);}
                public Editor edit(){return new Editor(){
                    String key,value;
                    public Editor putString(String k,String v){key=k;value=v;return this;}
                    public boolean commit(){if(fail)return false;values.put(key,value);return true;}
                };}
            };
        }
    }
    static void check(boolean yes,String description){if(!yes)throw new AssertionError(description);System.out.println("PASS "+description);}
    public static void main(String[] args)throws Exception{
        TestContext ctx=new TestContext();
        Engine initial=Store.load(ctx);initial.leverage=5;initial.autoLeverage=false;Store.save(ctx,initial);
        ScanSession scan=new ScanSession(new ScanSession.Repository(){
            public Engine load()throws Exception{return Store.load(ctx);}
            public void save(Engine e)throws Exception{if(!Store.save(ctx,e))throw new IllegalStateException("test write failure");}
        });
        long t=EngineTest.T;
        for(int i=0;i<7;i++){
            double mid=10*(1-.002*i);long at=t+i*30_000;
            scan.process(Collections.singletonList(new Engine.Quote("TEST-EUR",mid*.999,mid*1.001,1000,1000,1e6,10.5,5,100000,at)),at);
        }
        Engine persisted=Store.load(ctx);check(persisted.positions.size()==1&&persisted.leverage==5,"actual JSON store preserves leveraged trade across service scans");
        Engine.Position p=persisted.positions.values().iterator().next();
        check(p.shortSide&&p.leverage==5&&Math.abs(p.margin-p.qty*p.entry/5)<1e-8,"actual JSON round trip preserves short direction, leverage, margin");
        check(persisted.sampleMax>=6&&persisted.signals>0&&persisted.cash<1000,"actual JSON round trip preserves warmup diagnostics and cash");
        double eq=persisted.equity();
        Store.save(ctx,persisted);check(Math.abs(Store.load(ctx).equity()-eq)<1e-8,"paper equity invariant after serialization");
        TestContext separate=new TestContext();
        Engine paper=Store.load(separate);paper.settings=TradingSettings.preset(1);Store.save(separate,paper);
        Store.saveLiveDraft(separate,TradingSettings.preset(3));
        check(Store.load(separate).settings.profile.equals("Balanced"),"paper settings persisted independently");
        check(Store.loadLiveDraft(separate).profile.equals("Ultra Aggressive"),"live draft persisted separately");
        Store.save(separate,new Engine());
        check(Store.load(separate).settings.profile.equals("Aggressive")&&Store.loadLiveDraft(separate).profile.equals("Ultra Aggressive"),"paper reset leaves live draft intact");
        String raw=separate.values.get("engine");org.json.JSONObject legacy=new org.json.JSONObject(raw);legacy.remove("settings");separate.values.put("engine",legacy.toString());
        check(Store.load(separate).settings.profile.equals("Aggressive"),"legacy v0.2 state receives unchanged aggressive defaults");
        // Source-level storage regressions for v0.4. Requires org.json for JVM execution.
        TestContext learning=new TestContext();
        Engine learned=Store.load(learning);learned.learner.adaptive=false;EngineTest.warm(learned,1);
        Engine.Position next=learned.positions.values().iterator().next();
        learned.step(Collections.singletonList(EngineTest.q(next.market,next.stop*.98,1e6,next.qty/2,1000,t+210_000)),t+210_000);
        double initialCost=next.learningCost, partialPnl=next.learningPnl;
        Store.save(learning,learned);
        Engine reopened=Store.load(learning);Engine.Position restored=reopened.positions.get(next.market);
        check(!reopened.learner.adaptive&&reopened.learner.outcomes.isEmpty()&&Math.abs(restored.learningCost-initialCost)<1e-8&&Math.abs(restored.learningPnl-partialPnl)<1e-8,"learning mode and partial result survive serialization");
        reopened.step(Collections.singletonList(EngineTest.q(next.market,next.entry,1e6,1000,1000,t+240_000)),t+240_000);
        Store.save(learning,reopened);Engine closed=Store.load(learning);
        check(closed.learner.outcomes.size()==1&&Math.abs(closed.learner.outcomes.get(0).pnl-closed.realized)<1e-8,"complete outcome survives serialization");
        org.json.JSONObject v2=new org.json.JSONObject(learning.values.get("engine"));
        v2.put("version",2);v2.remove("learning");learning.values.put("engine",v2.toString());
        Engine migrated=Store.load(learning);
        check(Math.abs(migrated.equity()-closed.equity())<1e-8&&migrated.learner.outcomes.isEmpty(),"v0.3 migration preserves paper equity without inventing training data");
        TestContext auto=new TestContext();
        Engine autoState=Store.load(auto);check(autoState.autoLeverage&&autoState.leverage==2,"fresh paper uses auto max 2x");
        autoState.leverage=3;Store.save(auto,autoState);
        check(Store.load(auto).autoLeverage&&Store.load(auto).leverage==3,"automatic ceiling survives reload");
        autoState.autoLeverage=false;autoState.leverage=5;Store.save(auto,autoState);
        check(!Store.load(auto).autoLeverage&&Store.load(auto).leverage==5,"explicit manual option survives reload");
        ctx.fail=true;boolean stopped=false;
        try{scan.process(EngineTest.quotes(1,10,t+240_000),t+240_000);}catch(IllegalStateException e){stopped=true;}
        check(stopped&&Math.abs(Store.load(ctx).equity()-eq)<1e-8,"failed persistence does not commit simulated changes");
        check(Store.loadLiveDraft(new TestContext()).coinPct==25,"new live profile allows 25 percent");
        TestContext legacyLive=new TestContext();
        legacyLive.values.put("live_setup_draft",Store.encodeSettings(TradingSettings.preset(2)).toString());
        check(Store.loadLiveDraft(legacyLive).coinPct==25,"legacy aggressive preset migrates");
        Store.saveLiveDraft(legacyLive,TradingSettings.preset(2));
        check(Store.loadLiveDraft(legacyLive).coinPct==10,"explicit lower cap is not overwritten");
        LiveCore.State liveState=new LiveCore.State("account",new java.math.BigDecimal("1000"),new java.math.BigDecimal("100"));
        LiveCore.Position livePosition=LiveStrategyTest.position("AAA-EUR","0.3","10");
        livePosition.dust=true;livePosition.trimmed=true;livePosition.exit="Stop-loss";liveState.positions.put(livePosition.market,livePosition);
        liveState.pending=new LiveCore.Order(java.util.UUID.randomUUID().toString(),"BBB-EUR",true,
            new java.math.BigDecimal("10"),new java.math.BigDecimal("1"),.03,"Momentum",t,true);
        livePosition.learningStrategy="live-test";livePosition.learningCost=new java.math.BigDecimal("3");livePosition.learningMomentum=.012;
        livePosition.learningPnl=new java.math.BigDecimal(".15");
        liveState.pending.learningStrategy="live-test";liveState.pending.learningMomentum=.025;
        liveState.learner.add(new TradeLearner.Outcome(t,"CCC-EUR","live-test","Take profit",false,1,.02,10,.5));
        LiveStore.save(legacyLive,liveState);LiveCore.State restoredLive=LiveStore.load(legacyLive);
        check(restoredLive.positions.get("AAA-EUR").trimmed,"partial profit marker survives reload");
        check(restoredLive.learner.outcomes.size()==1&&restoredLive.learner.outcomes.get(0).pnl==.5&&restoredLive.pending.learningMomentum==.025&&restoredLive.positions.get("AAA-EUR").learningPnl.compareTo(new java.math.BigDecimal(".15"))==0,"live learning, pending metadata and partial close accumulation survive reload");
        check(restoredLive.pending.dynamic&&restoredLive.positions.get("AAA-EUR").trailDistance==.03&&restoredLive.positions.get("AAA-EUR").dust,"live dynamic position, dust and pending marker survive reload");
        org.json.JSONObject legacyJournal=new org.json.JSONObject(legacyLive.values.get("state"));
        org.json.JSONObject legacyPosition=legacyJournal.getJSONArray("positions").getJSONObject(0);
        legacyPosition.remove("trimmed");legacyPosition.remove("learningStrategy");legacyJournal.remove("liveLearning");legacyJournal.getJSONObject("pending").remove("learningStrategy");
        legacyPosition.remove("trailDistance");legacyPosition.remove("dust");legacyJournal.getJSONObject("pending").remove("dynamic");
        legacyLive.values.put("state",legacyJournal.toString());restoredLive=LiveStore.load(legacyLive);
        check(!restoredLive.pending.dynamic&&restoredLive.positions.get("AAA-EUR").trailDistance==0&&restoredLive.positions.get("AAA-EUR").stop.equals(livePosition.stop),"legacy live journal preserves stop and old policy");
        check(!restoredLive.positions.get("AAA-EUR").trimmed,"legacy position defaults to no partial profit");
        check(restoredLive.learner.outcomes.isEmpty()&&restoredLive.positions.get("AAA-EUR").learningStrategy.isEmpty(),"legacy journal does not fabricate learning outcomes");
        System.out.println("ALL STORAGE CHECKS PASSED");
    }
}
