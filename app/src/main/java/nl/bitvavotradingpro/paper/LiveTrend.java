package nl.bitvavotradingpro.paper;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** Display-only history, separate from the durable order journal. Never affects trading. */
final class LiveTrend {
    private static final long INTERVAL=60_000L, RETENTION=48*60*60*1000L;
    private static final int LIMIT=2880;
    static final class Sample {final long time;final double value;Sample(long time,double value){this.time=time;this.value=value;}}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("live_trend_v1",Context.MODE_PRIVATE);}
    static List<Sample> read(Context c,String account){
        List<Sample> result=new ArrayList<>();
        try{
            String raw=prefs(c).getString("trend",null);if(raw==null)return result;
            JSONObject j=new JSONObject(raw);if(!account.equals(j.optString("account")))return result;
            JSONArray a=j.getJSONArray("points");long last=0;
            for(int i=Math.max(0,a.length()-LIMIT);i<a.length();i++){
                JSONArray p=a.getJSONArray(i);long t=p.getLong(0);double v=p.getDouble(1);
                if(t>last&&Double.isFinite(v)&&v>=0){result.add(new Sample(t,v));last=t;}
            }
        }catch(Exception ignored){result.clear();}return result;
    }
    static void record(Context c,LiveCore.State s){
        try{
            if(s.pending!=null||s.blocked||s.lastUpdate<=0)return;
            long t=s.lastUpdate;double v=s.equity().doubleValue();if(!Double.isFinite(v)||v<0)return;
            List<Sample> points=read(c,s.account);
            if(!points.isEmpty()){
                long last=points.get(points.size()-1).time;if(t-last<INTERVAL)return;
            }
            points.add(new Sample(t,v));
            JSONArray a=new JSONArray();for(int i=Math.max(0,points.size()-LIMIT);i<points.size();i++){
                Sample p=points.get(i);if(t-p.time<=RETENTION)a.put(new JSONArray().put(p.time).put(p.value));
            }
            prefs(c).edit().putString("trend",new JSONObject().put("account",s.account).put("points",a).toString()).apply();
        }catch(Exception ignored){/* Chart cache must not interfere with live order monitoring. */}
    }
}
