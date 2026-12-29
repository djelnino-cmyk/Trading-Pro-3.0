package nl.bitvavotradingpro.paper;

import org.json.*;
import java.net.*;
import java.io.*;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Only GET balance/market/order and POST spot IOC limit order are implemented. */
final class LiveApi implements LiveCore.Broker {
    static final String BASE="https://api.bitvavo.com";
    final String key,secret;final long operatorId;
    LiveApi(String key,String secret,long operatorId){
        if(key==null||key.length()!=64||secret==null||secret.isEmpty()||operatorId<=0)throw new IllegalArgumentException("Invalid credentials");
        this.key=key;this.secret=secret;this.operatorId=operatorId;
    }
    private String request(String method,String path,String body,boolean auth)throws Exception{
        // Fixed host; no redirects, retries, or user-controlled destination.
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();
        c.setRequestMethod(method);c.setInstanceFollowRedirects(false);c.setConnectTimeout(10_000);c.setReadTimeout(10_000);c.setUseCaches(false);
        c.setRequestProperty("Accept","application/json");
        if(auth){
            long now=System.currentTimeMillis();c.setRequestProperty("Bitvavo-Access-Key",key);
            c.setRequestProperty("Bitvavo-Access-Timestamp",Long.toString(now));
            c.setRequestProperty("Bitvavo-Access-Window","10000");
            c.setRequestProperty("Bitvavo-Access-Signature",LiveSignature.sign(secret,now,method,path,body));
        }
        try{
            if("POST".equals(method)){
                c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream o=c.getOutputStream()){o.write(bytes);}
            }
            int code=c.getResponseCode();
            if(code!=200){
                int error=0;
                // Inspect only a bounded error payload and retain only the numeric error code.
                try(InputStream in=c.getErrorStream()){
                    if(in!=null){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buffer=new byte[512];int n;
                        while(b.size()<4096&&(n=in.read(buffer,0,Math.min(buffer.length,4096-b.size())))!=-1)b.write(buffer,0,n);
                        error=new JSONObject(b.toString("UTF-8")).optInt("errorCode",0);}
                }catch(Exception ignored){}
                throw new LiveFailure(code,error);
            }
            try(InputStream in=c.getInputStream();ByteArrayOutputStream b=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){b.write(buf,0,n);if(b.size()>5_000_000)throw new IOException("Large response");}
                return b.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    private static BigDecimal number(JSONObject j,String key)throws Exception{return new BigDecimal(j.getString(key));}
    private static String market(String m){if(m==null||!m.matches("[A-Z0-9]+-EUR"))throw new IllegalArgumentException("Invalid market");return m;}
    @Override public Map<String,LiveCore.Balance> balances()throws Exception{
        return parseBalances(request("GET","/v2/balance","",true));
    }
    static Map<String,LiveCore.Balance> parseBalances(String raw)throws Exception{
        JSONArray a;
        try{JSONTokener t=new JSONTokener(raw);Object root=t.nextValue();
            if(!(root instanceof JSONArray)||t.nextClean()!=0)throw new JSONException("Balance response");
            a=(JSONArray)root;
        }catch(Exception e){throw new LiveFailure.BalanceData("JSON-respons");}
        Map<String,LiveCore.Balance> out=new HashMap<>();
        for(int i=0;i<a.length();i++){
            JSONObject x=a.optJSONObject(i);if(x==null)throw new LiveFailure.BalanceData("saldo-item");
            Object symbol=x.opt("symbol");
            if(!(symbol instanceof String)||!((String)symbol).matches("[A-Z0-9]+"))throw new LiveFailure.BalanceData("symbol");
            BigDecimal free=balanceNumber(x,"available"),locked=balanceNumber(x,"inOrder");
            if(out.put((String)symbol,new LiveCore.Balance(free,locked))!=null)throw new LiveFailure.BalanceData("dubbele munt");
        }
        // Bitvavo omits zero balances, so a valid empty array is zero, not an API failure.
        return out;
    }
    private static BigDecimal balanceNumber(JSONObject j,String field)throws LiveFailure.BalanceData{
        try{
            Object v=j.opt(field);if(!(v instanceof String)&&!(v instanceof Number))throw new NumberFormatException();
            BigDecimal n=new BigDecimal(v.toString());
            if(n.signum()<0||n.precision()>40||Math.abs((long)n.scale())>40)throw new NumberFormatException();
            return n;
        }catch(NumberFormatException e){throw new LiveFailure.BalanceData(field);}
    
    }
    @Override public LiveCore.Rule rule(String m)throws Exception{
        return parseMarketRule(m,request("GET","/v2/markets?market="+market(m),"",false));
    }
    // A single-market GET actually returns an object. Accept the documented singleton array
    // as well, but never accept arbitrary markets, missing fields, or guessed exchange limits.
    static LiveCore.Rule parseMarketRule(String requested,String raw)throws Exception{
        String m=market(requested);Object root;
        try{
            JSONTokener t=new JSONTokener(raw);root=t.nextValue();
            if(t.nextClean()!=0)throw new JSONException("Trailing JSON");
        }catch(Exception e){throw new LiveFailure.MarketData(m,"JSON-respons");}
        JSONObject j;
        if(root instanceof JSONObject)j=(JSONObject)root;
        else if(root instanceof JSONArray){
            JSONArray a=(JSONArray)root;
            if(a.length()==0)return null;
            if(a.length()!=1||!(a.opt(0) instanceof JSONObject))throw new LiveFailure.MarketData(m,"responsvorm");
            j=(JSONObject)a.opt(0);
        }else throw new LiveFailure.MarketData(m,"responsvorm");
        if(!m.equals(strictString(j,"market",m)))throw new LiveFailure.MarketData(m,"market komt niet overeen");
        if(!m.substring(0,m.length()-4).equals(strictString(j,"base",m)))throw new LiveFailure.MarketData(m,"base");
        if(!"EUR".equals(strictString(j,"quote",m)))throw new LiveFailure.MarketData(m,"quote");
        if(!"trading".equals(strictString(j,"status",m)))return null;
        Object list=j.opt("orderTypes");
        if(!(list instanceof JSONArray))throw new LiveFailure.MarketData(m,"orderTypes");
        JSONArray types=(JSONArray)list;boolean limit=false;
        for(int i=0;i<types.length();i++){
            Object type=types.opt(i);
            if(!(type instanceof String))throw new LiveFailure.MarketData(m,"orderTypes");
            if("limit".equals(type))limit=true;
        }
        if(!limit)return null;
        BigDecimal minBase=decimal(j,"minOrderInBaseAsset",m),maxBase=decimal(j,"maxOrderInBaseAsset",m),
            minQuote=decimal(j,"minOrderInQuoteAsset",m),maxQuote=decimal(j,"maxOrderInQuoteAsset",m),tick=decimal(j,"tickSize",m);
        int decimals;
        try{decimals=decimal(j,"quantityDecimals",m).intValueExact();}
        catch(ArithmeticException e){throw new LiveFailure.MarketData(m,"quantityDecimals");}
        try{return new LiveCore.Rule(minBase,maxBase,minQuote,maxQuote,tick,decimals);}
        catch(IllegalArgumentException e){throw new LiveFailure.MarketData(m,"orderlimieten of precisie");}
    }
    private static String strictString(JSONObject j,String field,String market)throws LiveFailure.MarketData{
        Object value=j.opt(field);
        if(!(value instanceof String)||((String)value).isEmpty())throw new LiveFailure.MarketData(market,field);
        return (String)value;
    }
    private static BigDecimal decimal(JSONObject j,String field,String market)throws LiveFailure.MarketData{
        Object value=j.opt(field);
        if(!(value instanceof String)&&!(value instanceof Number))throw new LiveFailure.MarketData(market,field);
        try{
            BigDecimal n=new BigDecimal(value.toString());
            if(n.precision()>40||Math.abs((long)n.scale())>40)throw new NumberFormatException();
            return n;
        }catch(NumberFormatException e){throw new LiveFailure.MarketData(market,field);}
    }
    @Override public void submit(LiveCore.Order o)throws Exception{
        JSONObject body=new JSONObject().put("market",market(o.market)).put("side",o.buy?"buy":"sell").put("orderType","limit")
            .put("operatorId",operatorId).put("clientOrderId",o.id).put("amount",o.qty.toPlainString()).put("price",o.price.toPlainString())
            .put("timeInForce","IOC").put("selfTradePrevention","cancelNewest").put("responseRequired",true);
        request("POST","/v2/order",body.toString(),true);
    }
    @Override public LiveCore.Execution lookup(LiveCore.Order o)throws Exception{
        JSONObject j=new JSONObject(request("GET","/v2/order?market="+market(o.market)+"&clientOrderId="+o.id,"",true));
        String status=j.getString("status"), side=j.getString("side");
        if(!"buy".equals(side)&&!"sell".equals(side))throw new JSONException("Invalid side");
        boolean terminal="filled".equals(status)||"canceled".equals(status)||"expired".equals(status);
        BigDecimal qty=number(j,"filledAmount"),quote=number(j,"filledAmountQuote");
        JSONArray fills=j.optJSONArray("fills");boolean settled=terminal;
        if(qty.signum()>0){
            if(fills==null||fills.length()==0)settled=false;
            else{
                BigDecimal total=BigDecimal.ZERO;
                for(int i=0;i<fills.length();i++){JSONObject f=fills.getJSONObject(i);total=total.add(number(f,"amount"));if(!f.optBoolean("settled",false))settled=false;}
                if(total.compareTo(qty)!=0)settled=false;
            }
        }
        BigDecimal fee=settled&&qty.signum()>0?number(j,"feePaid"):BigDecimal.ZERO;
        String currency=settled&&qty.signum()>0?j.getString("feeCurrency"):"EUR";
        return new LiveCore.Execution(j.getString("clientOrderId"),j.getString("market"),"buy".equals(side),terminal,settled,qty,quote,fee,currency);
    }
}
