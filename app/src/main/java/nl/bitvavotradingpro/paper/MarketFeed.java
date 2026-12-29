package nl.bitvavotradingpro.paper;

import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Two documented public GET endpoints; no auth and no private account requests. */
final class MarketFeed {
    private static final String BASE="https://api.bitvavo.com/v2";
    static final class Throttled extends IOException {
        Throttled(String s){super(s);}
    }
    private JSONArray get(String path)throws Exception{
        URL url=new URL(BASE+path);
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setRequestMethod("GET"); c.setConnectTimeout(10000); c.setReadTimeout(10000);
        c.setRequestProperty("Accept","application/json"); c.setUseCaches(false);
        c.setInstanceFollowRedirects(false);
        try{
            int code=c.getResponseCode();
            if(code==429)throw new Throttled("Bitvavo rate limit • 15 minuten wachten");
            if(code!=200)throw new LiveFailure(code,0);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream b=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){b.write(buf,0,n);if(b.size()>5_000_000)throw new IOException("Onverwacht grote respons");}
                return new JSONArray(b.toString(StandardCharsets.UTF_8.name()));
            }
        }finally{c.disconnect();}
    }
    List<Engine.Quote> fetch()throws Exception{
        JSONArray markets=get("/markets");Map<String,double[]> allowed=new HashMap<>();
        for(int i=0;i<markets.length();i++){
            JSONObject m=markets.getJSONObject(i);
            String name=m.optString("market");
            if("trading".equals(m.optString("status")) && "EUR".equals(m.optString("quote")) &&
                    name.endsWith("-EUR")){
                double min=m.optDouble("minOrderInQuoteAsset",Double.NaN);
                double max=m.optDouble("maxOrderInQuoteAsset",Double.NaN);
                if(Engine.finitePositive(min)&&Engine.finitePositive(max)&&max>=min)allowed.put(name,new double[]{min,max});
            }
        }
        if(allowed.isEmpty())throw new IOException("Geen verhandelbare EUR-markten");
        JSONArray tickers=get("/ticker/24h");List<Engine.Quote> list=new ArrayList<>();
        for(int i=0;i<tickers.length();i++){
            JSONObject t=tickers.getJSONObject(i);String m=t.optString("market");
            double[] limits=allowed.get(m);if(limits==null)continue;
            list.add(new Engine.Quote(m,t.optDouble("bid"),t.optDouble("ask"),t.optDouble("bidSize"),
                t.optDouble("askSize"),t.optDouble("volumeQuote"),t.optDouble("open"),limits[0],limits[1],t.optLong("timestamp",0)));
        }
        if(list.isEmpty())throw new IOException("Geen EUR-koersen");
        return list;
    }
}
