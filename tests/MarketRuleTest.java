package nl.bitvavotradingpro.paper;

import java.math.BigDecimal;
import org.json.JSONObject;

/** Public BTC-EUR response observed directly. No network/authentication/orders. */
public final class MarketRuleTest {
    private static int checks=0;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    private static final String FIXTURE="{\"market\":\"BTC-EUR\",\"status\":\"trading\",\"base\":\"BTC\",\"quote\":\"EUR\",\"pricePrecision\":null,\"minOrderInBaseAsset\":\"0.00011192\",\"minOrderInQuoteAsset\":\"5.00\",\"maxOrderInBaseAsset\":\"22383.02874217\",\"maxOrderInQuoteAsset\":\"1000000000.00\",\"quantityDecimals\":8,\"notionalDecimals\":2,\"tickSize\":\"1.00\",\"maxOpenOrders\":400,\"feeCategory\":\"A\",\"orderTypes\":[\"market\",\"limit\",\"stopLoss\",\"stopLossLimit\",\"takeProfit\",\"takeProfitLimit\"]}";
    private static LiveCore.Rule parse(String raw)throws Exception{return LiveApi.parseMarketRule("BTC-EUR",raw);}
    private static String set(String key,Object value)throws Exception{return new JSONObject(FIXTURE).put(key,value).toString();}
    private static String remove(String key)throws Exception{JSONObject j=new JSONObject(FIXTURE);j.remove(key);return j.toString();}
    private static boolean rejected(String raw,String field)throws Exception{
        try{parse(raw);return false;}catch(LiveFailure.MarketData e){return e.getMessage().contains(field)&&e.getMessage().contains("BTC-EUR");}
    }
    public static void main(String[] args)throws Exception{
        LiveCore.Rule r=parse(FIXTURE);
        check(r!=null&&r.quantityDecimals==8&&r.minQuote.compareTo(new BigDecimal("5.00"))==0&&r.tick.compareTo(new BigDecimal("1"))==0,"actual single-market object parsed");
        check(parse("["+FIXTURE+"]")!=null,"documented singleton array accepted");
        check(parse(set("quantityDecimals","8")).quantityDecimals==8,"numeric string precision accepted");
        check(parse(set("status","halted"))==null,"halted market cannot trade");
        check(parse(set("orderTypes",new org.json.JSONArray("[\"market\"]")))==null,"no limit order support means no trade");
        check(parse("[]")==null,"empty market response cannot trade");
        check(rejected("["+FIXTURE+","+FIXTURE+"]","responsvorm"),"multiple markets rejected");
        check(rejected(set("market","ETH-EUR"),"market"),"wrong market rejected");
        check(rejected(set("quote","USD"),"quote"),"wrong quote rejected");
        check(rejected(set("base","ETH"),"base"),"wrong base rejected");
        java.util.Map<String,LiveCore.Balance> balances=LiveApi.parseBalances("[{\"symbol\":\"EUR\",\"available\":\"153\",\"inOrder\":\"25\"}]");
        check(balances.get("EUR").available.compareTo(new BigDecimal("153"))==0&&balances.get("EUR").locked.compareTo(new BigDecimal("25"))==0,"available and reserved decoded independently");
        check(LiveApi.parseBalances("[]").isEmpty(),"empty valid balance response accepted");
        for(String bad:new String[]{"{}", "[{\"symbol\":\"EUR\",\"available\":\"153\"}]", "[{\"symbol\":\"EUR\",\"available\":\"-1\",\"inOrder\":\"0\"}]" }){
            boolean rejected=false;try{LiveApi.parseBalances(bad);}catch(LiveFailure.BalanceData e){rejected=true;}check(rejected,"invalid balance fails closed");
        }
        check(rejected(remove("tickSize"),"tickSize"),"missing tick size rejected with field");
        check(rejected(set("tickSize","0"),"orderlimieten"),"zero tick size rejected");
        check(rejected(set("quantityDecimals",8.5),"quantityDecimals"),"fractional precision rejected");
        check(rejected(set("quantityDecimals",40),"orderlimieten"),"excessive precision rejected");
        check(rejected(set("minOrderInQuoteAsset","5000000000"),"orderlimieten"),"inverted limits rejected");
        check(rejected(set("maxOrderInBaseAsset","NaN"),"maxOrderInBaseAsset"),"non-numeric limit rejected");
        check(rejected(set("orderTypes","limit"),"orderTypes"),"wrong order type shape rejected");
        check(rejected("{broken","JSON-respons"),"malformed JSON rejected");
        check(rejected(FIXTURE+" garbage","JSON-respons"),"trailing junk rejected");
        System.out.println("ALL "+checks+" MARKET RULE JSON CHECKS PASSED");
    }
}
