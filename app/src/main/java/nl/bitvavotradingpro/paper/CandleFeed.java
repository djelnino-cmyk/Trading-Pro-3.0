package nl.bitvavotradingpro.paper;

import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;

/** Public read-only OHLCV data. Never receives or transmits account credentials. */
final class CandleFeed {
    static final String[] INTERVALS={"1m","5m","15m","30m","1h","4h","1d"};
    static final long[] DURATIONS={60000,300000,900000,1800000,3600000,14400000,86400000};
    static final class Candle {
        final long time;final double open,high,low,close,volume;
        Candle(long t,double o,double h,double l,double c,double v){
            if(t<=0||!good(o)||!good(h)||!good(l)||!good(c)||!Double.isFinite(v)||v<0||h<Math.max(o,c)||l>Math.min(o,c)||h<l)throw new IllegalArgumentException("Invalid candle");
            time=t;open=o;high=h;low=l;close=c;volume=v;
        }
        private static boolean good(double x){return Double.isFinite(x)&&x>0;}
    }
    static List<Candle> parse(JSONArray raw)throws Exception{
        TreeMap<Long,Candle> sorted=new TreeMap<>();
        for(int i=0;i<raw.length();i++){
            JSONArray a=raw.getJSONArray(i);Candle c=new Candle(a.getLong(0),a.getDouble(1),a.getDouble(2),a.getDouble(3),a.getDouble(4),a.getDouble(5));sorted.put(c.time,c);
        }
        return new ArrayList<>(sorted.values());
    }
    static List<Candle> fetch(String market,int interval)throws Exception{
        if(market==null||!market.matches("[A-Z0-9]{1,24}-EUR")||interval<0||interval>=INTERVALS.length)throw new IllegalArgumentException("Ongeldige markt");
        HttpURLConnection c=(HttpURLConnection)new URL("https://api.bitvavo.com/v2/"+market+"/candles?interval="+INTERVALS[interval]+"&limit=240").openConnection();
        c.setRequestMethod("GET");c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setUseCaches(false);c.setInstanceFollowRedirects(false);c.setRequestProperty("Accept","application/json");
        try{
            int code=c.getResponseCode();if(code==429)throw new MarketFeed.Throttled("Koerslimiet • later opnieuw proberen");if(code!=200)throw new IOException("Bitvavo HTTP "+code);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream b=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){b.write(buf,0,n);if(b.size()>1_000_000)throw new IOException("Ongeldige respons");}
                return parse(new JSONArray(b.toString("UTF-8")));
            }
        }finally{c.disconnect();}
    }
}
