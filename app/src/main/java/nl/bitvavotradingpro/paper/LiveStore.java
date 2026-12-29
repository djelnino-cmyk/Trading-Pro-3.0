package nl.bitvavotradingpro.paper;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.math.BigDecimal;

final class LiveStore {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("live_state_v1",Context.MODE_PRIVATE);}
    private static BigDecimal d(JSONObject o,String k)throws Exception{return new BigDecimal(o.getString(k));}
    static LiveCore.State load(Context c)throws Exception {
        String raw=prefs(c).getString("state",null);if(raw==null)return null;
        JSONObject j=new JSONObject(raw);if(j.getInt("version")!=1)throw new JSONException("Unknown live journal");
        LiveCore.State s=new LiveCore.State(j.getString("account"),d(j,"budget"),d(j,"maxOrder"));
        s.cash=d(j,"cash");s.dayStart=d(j,"dayStart");s.realized=d(j,"realized");s.day=j.getString("day");
        s.status=j.getString("status");s.halted=j.getBoolean("halted");s.blocked=j.getBoolean("blocked");s.lastUpdate=j.getLong("lastUpdate");
        if(s.cash.signum()<0&&!s.blocked||s.dayStart.signum()<0)throw new JSONException("Invalid live amounts");
        JSONArray ps=j.getJSONArray("positions");for(int i=0;i<ps.length();i++){
            JSONObject a=ps.getJSONObject(i);String m=a.getString("market");
            LiveCore.Position p=new LiveCore.Position(m,d(a,"qty"),d(a,"cost"),d(a,"entry"),d(a,"stop"),d(a,"target"),d(a,"high"),d(a,"last"));
            if(!m.matches("[A-Z0-9]+-EUR")||!LiveCore.pos(p.qty)||!LiveCore.pos(p.cost)||!LiveCore.pos(p.entry)||!LiveCore.pos(p.stop)||
                !LiveCore.pos(p.target)||!LiveCore.pos(p.high)||!LiveCore.pos(p.last)||s.positions.put(m,p)!=null)throw new JSONException("Invalid live position");
            p.confirmedAt=a.optLong("confirmedAt",0);
            p.originVersion=a.optString("originVersion","");p.entryReason=a.optString("entryReason","");
            if(p.confirmedAt>0){
                p.netConfirmed=d(a,"netConfirmed");p.feesEur=d(a,"feesEur");p.feesBase=d(a,"feesBase");
            }
            p.exit=a.getString("exit");p.trailDistance=a.has("trailDistance")?a.getDouble("trailDistance"):0;
            if(!Double.isFinite(p.trailDistance)||(p.trailDistance!=0&&(p.trailDistance<.02||p.trailDistance>.04)))throw new JSONException("Invalid trailing distance");
            p.dust=a.optBoolean("dust",false);p.trimmed=a.optBoolean("trimmed",false);
            p.learningStrategy=a.optString("learningStrategy","");
            if(!p.learningStrategy.isEmpty()){
                p.learningMomentum=a.getDouble("learningMomentum");p.learningCost=d(a,"learningCost");p.learningPnl=d(a,"learningPnl");
                if(!Double.isFinite(p.learningMomentum)||p.learningMomentum<0||!LiveCore.pos(p.learningCost)||!Double.isFinite(p.learningCost.doubleValue())||!Double.isFinite(p.learningPnl.doubleValue()))throw new JSONException("Invalid learning position");
            }
        }
        JSONObject pending=j.optJSONObject("pending");if(pending!=null)s.pending=new LiveCore.Order(pending.getString("id"),pending.getString("market"),
            pending.getBoolean("buy"),d(pending,"qty"),d(pending,"price"),pending.getDouble("distance"),pending.getString("reason"),pending.getLong("created"),pending.optBoolean("dynamic",false));
        if(s.pending!=null)s.pending.originVersion=pending.optString("originVersion","");
        if(s.pending!=null&&pending.has("learningStrategy")){
            s.pending.learningStrategy=pending.getString("learningStrategy");s.pending.learningMomentum=pending.getDouble("learningMomentum");
            if(!Double.isFinite(s.pending.learningMomentum)||s.pending.learningMomentum<0)throw new JSONException("Invalid learning order");
        }
        JSONArray learned=j.optJSONArray("liveLearning");
        if(learned!=null)for(int i=0;i<learned.length();i++){
            JSONObject a=learned.getJSONObject(i);
            s.learner.add(new TradeLearner.Outcome(a.getLong("closed"),a.getString("market"),a.getString("strategy"),a.getString("reason"),false,1,a.getDouble("momentum"),a.getDouble("cost"),a.getDouble("pnl")));
        }
        JSONArray reviews=j.optJSONArray("postTradeReview");
        if(reviews!=null)for(int i=0;i<reviews.length();i++){
            JSONObject a=reviews.getJSONObject(i);String market=a.getString("market");long closed=a.getLong("closed");double exit=a.getDouble("exit");
            if(!market.matches("[A-Z0-9]+-EUR")||closed<=0||!Double.isFinite(exit)||exit<=0)throw new JSONException("Invalid review");
            s.review.add(market,closed,exit);PostTradeReview.Entry e=s.review.entries.get(s.review.entries.size()-1);
            JSONArray r=a.getJSONArray("returns"),done=a.getJSONArray("done");
            for(int k=0;k<3;k++){e.done[k]=done.getBoolean(k);if(!r.isNull(k))e.returns[k]=r.getDouble(k);}
        }
        JSONObject cd=j.getJSONObject("cooldowns");java.util.Iterator<String> keys=cd.keys();while(keys.hasNext()){String k=keys.next();s.cooldowns.put(k,cd.getLong(k));}
        JSONArray events=j.getJSONArray("events");for(int i=0;i<events.length();i++)s.events.add(events.getString(i));
        return s;
    }
    static void save(Context c,LiveCore.State s)throws Exception{
        JSONObject j=new JSONObject().put("version",1).put("account",s.account).put("budget",s.budget.toPlainString()).put("maxOrder",s.maxOrder.toPlainString())
            .put("cash",s.cash.toPlainString()).put("dayStart",s.dayStart.toPlainString()).put("realized",s.realized.toPlainString()).put("day",s.day)
            .put("status",s.status).put("halted",s.halted).put("blocked",s.blocked).put("lastUpdate",s.lastUpdate);
        JSONArray ps=new JSONArray();for(LiveCore.Position p:s.positions.values())ps.put(new JSONObject().put("market",p.market).put("qty",p.qty.toPlainString())
            .put("cost",p.cost.toPlainString()).put("entry",p.entry.toPlainString()).put("stop",p.stop.toPlainString()).put("target",p.target.toPlainString())
            .put("confirmedAt",p.confirmedAt).put("originVersion",p.originVersion).put("entryReason",p.entryReason)
            .put("netConfirmed",p.netConfirmed.toPlainString()).put("feesEur",p.feesEur.toPlainString()).put("feesBase",p.feesBase.toPlainString())
            .put("high",p.high.toPlainString()).put("last",p.last.toPlainString()).put("exit",p.exit).put("trailDistance",p.trailDistance).put("dust",p.dust).put("trimmed",p.trimmed).put("learningStrategy",p.learningStrategy).put("learningMomentum",p.learningMomentum).put("learningCost",p.learningCost.toPlainString()).put("learningPnl",p.learningPnl.toPlainString()));
        j.put("positions",ps);
        JSONObject cd=new JSONObject();for(String k:s.cooldowns.keySet())cd.put(k,s.cooldowns.get(k));j.put("cooldowns",cd);
        JSONArray ev=new JSONArray();for(String event:s.events)ev.put(event);j.put("events",ev);
        if(s.pending!=null){LiveCore.Order o=s.pending;j.put("pending",new JSONObject().put("id",o.id).put("market",o.market).put("buy",o.buy)
            .put("qty",o.qty.toPlainString()).put("price",o.price.toPlainString()).put("distance",o.distance).put("reason",o.reason).put("created",o.created).put("originVersion",o.originVersion).put("dynamic",o.dynamic).put("learningStrategy",o.learningStrategy).put("learningMomentum",o.learningMomentum));}
        JSONArray learned=new JSONArray();
        for(TradeLearner.Outcome o:s.learner.outcomes)learned.put(new JSONObject().put("closed",o.closed).put("market",o.market).put("strategy",o.strategy).put("reason",o.reason).put("momentum",o.momentum).put("cost",o.cost).put("pnl",o.pnl));
        j.put("liveLearning",learned);
        JSONArray reviews=new JSONArray();
        for(PostTradeReview.Entry e:s.review.entries){JSONArray r=new JSONArray(),done=new JSONArray();for(int k=0;k<3;k++){r.put(Double.isFinite(e.returns[k])?e.returns[k]:JSONObject.NULL);done.put(e.done[k]);}reviews.put(new JSONObject().put("market",e.market).put("closed",e.closed).put("exit",e.exit).put("returns",r).put("done",done));}
        j.put("postTradeReview",reviews);
        if(!prefs(c).edit().putString("state",j.toString()).commit())throw new IllegalStateException("Live journal save failed");
    }
}
