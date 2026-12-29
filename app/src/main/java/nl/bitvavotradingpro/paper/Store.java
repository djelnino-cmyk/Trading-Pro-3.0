package nl.bitvavotradingpro.paper;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;

final class Store {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("paper",Context.MODE_PRIVATE);}
    static Engine load(Context c)throws Exception {
        String raw=prefs(c).getString("engine",null);
        if(raw==null)return Engine.newPaper();
        JSONObject j=new JSONObject(raw); if(j.getInt("version")!=1&&j.getInt("version")!=2&&j.getInt("version")!=3&&j.getInt("version")!=4)throw new JSONException("Onbekende opslagversie");
        Engine e=new Engine();if(j.has("settings"))e.settings=decodeSettings(j.getJSONObject("settings"));e.cash=j.getDouble("cash");e.dayStart=j.getDouble("dayStart");
        e.day=j.getString("day");e.halted=j.getBoolean("halted");e.realized=j.getDouble("realized");
        e.status=j.getString("status");e.scanned=j.getInt("scanned");e.eligible=j.getInt("eligible");e.trades=j.getInt("trades");
        e.lastUpdate=j.getLong("lastUpdate");
        e.leverage=j.optInt("leverage",1);if(!Engine.validLeverage(e.leverage))throw new JSONException("Ongeldige leverage");
        e.autoLeverage=j.optBoolean("autoLeverage",true);if(e.autoLeverage)e.leverage=Math.min(e.leverage,AutoLeverage.AUTO_MAX);
        e.ready=j.optInt("ready",0);e.signals=j.optInt("signals",0);e.sampleMax=j.optInt("sampleMax",0);
        JSONArray ps=j.getJSONArray("positions");
        for(int i=0;i<ps.length();i++){
            JSONObject a=ps.getJSONObject(i);Engine.Position p=new Engine.Position();
            p.market=a.getString("market");p.qty=a.getDouble("qty");p.cost=a.getDouble("cost");
            p.entry=a.getDouble("entry");p.stop=a.getDouble("stop");p.target=a.getDouble("target");
            p.high=a.getDouble("high");p.lastBid=a.getDouble("lastBid");p.opened=a.getLong("opened");
            p.quoteAt=a.getLong("quoteAt");p.exitReason=a.getString("exitReason");
            p.leverageReason=a.optString("leverageReason","Eerdere positie");
            p.margin=a.optDouble("margin",p.qty*p.entry);p.leverage=a.optInt("leverage",1);p.shortSide=a.optBoolean("shortSide",false);
            if(!Engine.validLeverage(p.leverage)||!Engine.finitePositive(p.margin)||(p.shortSide&&p.leverage==1))throw new JSONException("Ongeldige marge");
            if(!Engine.finitePositive(p.qty)||!Engine.finitePositive(p.cost)||!Engine.finitePositive(p.lastBid))throw new JSONException("Ongeldige positie");
            p.learningCost=a.optDouble("learningCost",0);p.learningPnl=a.optDouble("learningPnl",0);
            p.learningMomentum=a.optDouble("learningMomentum",0);p.learningStrategy=a.optString("learningStrategy","");
            if(!Double.isFinite(p.learningCost)||p.learningCost<0||!Double.isFinite(p.learningPnl)||!Double.isFinite(p.learningMomentum)||p.learningMomentum<0||p.learningCost>0&&p.learningStrategy.isEmpty())throw new JSONException("Ongeldige leerdata");
            e.positions.put(p.market,p);
        }
        JSONArray events=j.getJSONArray("events");
        for(int i=0;i<events.length();i++){JSONObject a=events.getJSONObject(i);e.events.add(new Engine.Event(
            a.getLong("time"),a.getString("market"),a.getString("side"),a.getString("reason"),a.getDouble("eur"),a.getDouble("pnl")));}
        JSONArray curve=j.getJSONArray("curve");for(int i=0;i<curve.length();i++)e.curve.add(curve.getDouble(i));
        JSONObject cd=j.getJSONObject("cooldowns");java.util.Iterator<String> keys=cd.keys();
        while(keys.hasNext()){String k=keys.next();e.cooldowns.put(k,cd.getLong(k));}
        if(j.has("learning")){
            JSONObject l=j.getJSONObject("learning");e.learner.adaptive=l.getBoolean("adaptive");
            e.learningDecision=l.optString("decision","Nog geen nieuw gekozen signaal");
            JSONArray list=l.getJSONArray("outcomes");
            for(int i=0;i<list.length();i++){
                JSONObject a=list.getJSONObject(i);
                e.learner.add(new TradeLearner.Outcome(a.getLong("closed"),a.getString("market"),a.getString("strategy"),a.getString("reason"),
                    a.getBoolean("shortSide"),a.getInt("leverage"),a.getDouble("momentum"),a.getDouble("cost"),a.getDouble("pnl")));
            }
        }
        if(!Double.isFinite(e.cash)||e.cash<-.00001||!Engine.finitePositive(e.dayStart))throw new JSONException("Ongeldig saldo");
        return e;
    }
    static JSONObject encodeSettings(TradingSettings s)throws JSONException{
        return new JSONObject().put("profile",s.profile).put("maxPositions",s.maxPositions)
            .put("riskPct",s.riskPct).put("dayLossPct",s.dayLossPct).put("totalPct",s.totalPct)
            .put("coinPct",s.coinPct).put("momentumPct",s.momentumPct).put("minimumVolume",s.minimumVolume)
            .put("spreadPct",s.spreadPct).put("cooldownMinutes",s.cooldownMinutes);
    }
    static TradingSettings decodeSettings(JSONObject j)throws JSONException{
        return decodeSettings(j,false);
    }
    private static TradingSettings decodeSettings(JSONObject j,boolean live)throws JSONException{
        return new TradingSettings(j.getString("profile"),j.getInt("maxPositions"),j.getDouble("riskPct"),
            j.getDouble("dayLossPct"),j.getDouble("totalPct"),j.getDouble("coinPct"),j.getDouble("momentumPct"),
            j.getDouble("minimumVolume"),j.getDouble("spreadPct"),j.getInt("cooldownMinutes"),live);
    }
    static TradingSettings loadLiveDraft(Context c)throws Exception{
        String raw=prefs(c).getString("live_setup_draft",null);
        if(raw==null)return TradingSettings.livePreset(2);
        JSONObject j=new JSONObject(raw);TradingSettings s=decodeSettings(j,true);
        // Only migrate exact legacy aggressive presets, not user-defined caps.
        if(!j.optBoolean("liveV011",false))for(int i=2;i<=3;i++)
            if(s.profile.equals(TradingSettings.PROFILES[i])&&s.sameValues(TradingSettings.preset(i)))return TradingSettings.livePreset(i);
        return s;
    }
    static boolean saveLiveDraft(Context c,TradingSettings s)throws Exception{
        return prefs(c).edit().putString("live_setup_draft",encodeSettings(s).put("liveV011",true).toString()).commit();
    }
    static boolean save(Context c,Engine e)throws Exception{
        JSONObject j=new JSONObject();j.put("version",4).put("settings",encodeSettings(e.settings)).put("cash",e.cash).put("dayStart",e.dayStart)
            .put("day",e.day).put("halted",e.halted).put("realized",e.realized).put("status",e.status)
            .put("scanned",e.scanned).put("eligible",e.eligible).put("trades",e.trades).put("lastUpdate",e.lastUpdate).put("leverage",e.leverage).put("autoLeverage",e.autoLeverage).put("ready",e.ready).put("signals",e.signals).put("sampleMax",e.sampleMax);
        JSONArray p=new JSONArray(),ev=new JSONArray(),curve=new JSONArray();JSONObject cd=new JSONObject();
        for(Engine.Position x:e.positions.values())p.put(new JSONObject().put("market",x.market).put("qty",x.qty)
            .put("cost",x.cost).put("entry",x.entry).put("stop",x.stop).put("target",x.target).put("high",x.high)
            .put("lastBid",x.lastBid).put("opened",x.opened).put("quoteAt",x.quoteAt).put("exitReason",x.exitReason).put("margin",x.margin).put("leverage",x.leverage).put("shortSide",x.shortSide).put("leverageReason",x.leverageReason)
            .put("learningCost",x.learningCost).put("learningPnl",x.learningPnl).put("learningMomentum",x.learningMomentum).put("learningStrategy",x.learningStrategy));
        for(Engine.Event x:e.events)ev.put(new JSONObject().put("time",x.time).put("market",x.market).put("side",x.side)
            .put("reason",x.reason).put("eur",x.eur).put("pnl",x.pnl));
        for(double x:e.curve)curve.put(x);for(String k:e.cooldowns.keySet())cd.put(k,e.cooldowns.get(k));
        j.put("positions",p).put("events",ev).put("curve",curve).put("cooldowns",cd);
        JSONArray outcomes=new JSONArray();
        for(TradeLearner.Outcome x:e.learner.outcomes)outcomes.put(new JSONObject().put("closed",x.closed).put("market",x.market)
            .put("strategy",x.strategy).put("reason",x.reason).put("shortSide",x.shortSide).put("leverage",x.leverage)
            .put("momentum",x.momentum).put("cost",x.cost).put("pnl",x.pnl));
        j.put("learning",new JSONObject().put("adaptive",e.learner.adaptive).put("decision",e.learningDecision).put("outcomes",outcomes));
        return prefs(c).edit().putString("engine",j.toString()).commit();
    }
}
