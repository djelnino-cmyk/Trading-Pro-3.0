package nl.bitvavotradingpro.paper;

import java.util.Deque;
import java.math.BigDecimal;

/** Experimental, fail-closed spot entry policy. Thresholds are hypotheses, not forecasts. */
final class ProfitPolicy {
    static final String VERSION="live-v17";
    // Estimated taker fee per leg; actual confirmed fees remain authoritative.
    static final double FEE=.0025, SLIP=.001, MIN_NET_RR=1.5;
    // Experimental breakpoints. Absent data must never be treated as a sideways market.
    enum Market { UNKNOWN, STRESS, SELECTIVE, NORMAL }
    static Market market(TrendAnalysis.Signal btc) {
        if(btc==null||!btc.ready||!Double.isFinite(btc.m15)||!Double.isFinite(btc.m60)
                ||!Double.isFinite(btc.m240))return Market.UNKNOWN;
        if(btc.m15<=-.015||btc.m60<=-.03||btc.m240<=-.05)return Market.STRESS;
        return btc.m15>0&&btc.m60>0&&btc.m240>0?Market.NORMAL:Market.SELECTIVE;
    }
    static boolean relativeAllows(String market,TrendAnalysis.Signal coin,TrendAnalysis.Signal btc){
        if(coin==null||!coin.ready||!coin.bullish)return false;
        switch(market(btc)){
            case NORMAL:return LiveCore.relativeStrengthAllows(market,coin.m60,btc.m60);
            case SELECTIVE:
                return !"BTC-EUR".equals(market)&&coin.m5>0&&coin.m15>=.005&&coin.m60>=.015
                    &&coin.m240>0&&coin.m60-btc.m60>=.01;
            default:return false;
        }
    }
    static String btcStatus(TrendAnalysis.Signal b){
        String prefix=market(b)==Market.STRESS?"BTC koopstop":market(b)==Market.SELECTIVE?"BTC blokkeert aankoop · alleen proef (niet alle trends positief)":"BTC positief";
        return prefix+" · "+window("15m",b.m15,-.015)+" · "+window("1u",b.m60,-.03)+" · "+window("4u",b.m240,-.05);
    }
    private static String window(String label,double move,double limit){
        return label+" "+AdaptiveScanner.percent(move)+(move<=limit?" (grens "+AdaptiveScanner.percent(limit)+")":"");
    }
    static String rejection(String name,TrendAnalysis.Signal coin,TrendAnalysis.Signal btc){
        if(market(btc)==Market.SELECTIVE){
            if("BTC-EUR".equals(name))return "Selectief: uitsluitend altcoins";
            if(coin.m5<=0)return "Altcoin 5m niet positief";
            if(coin.m15<.005)return "Altcoin 15m onder +0,50%";
            if(coin.m60<.015)return "Altcoin 1u onder +1,50%";
            if(coin.m240<=0)return "Altcoin 4u niet positief";
            return "Voorsprong op BTC 1u onder 1 procentpunt";
        }
        return "Voorsprong op BTC 1u onder 0,20 procentpunt";
    }
    static boolean steady(Deque<Engine.Quote> h, Engine.Quote q){
        if(h==null||h.size()<8||h.peekLast().timestamp!=q.timestamp||
            q.timestamp-h.peekFirst().timestamp<210_000)return false;
        int up=0,n=0;Engine.Quote prev=null;
        for(Engine.Quote x:h){if(prev!=null){n++;if(x.mid()>prev.mid())up++;}prev=x;}
        return n>0&&up/(double)n>=.60;
    }
    static double distance(double old,TrendAnalysis.Signal coin){
        if(coin==null||!coin.ready||!Double.isFinite(coin.atr)||coin.atr<=0)return Double.NaN;
        double result=Math.max(old,2.5*coin.atr);
        return result<=.05?result:Double.NaN;
    }
    static double roundTrip(Engine.Quote q){return 2*FEE+2*SLIP+q.spread();}
    static boolean worthwhile(Engine.Quote q,double distance){
        double cost=roundTrip(q),target=Math.max(.05,2.5*distance);
        return Double.isFinite(distance)&&distance>=.02&&distance<=.05&&
            (target-cost)/(distance+cost)>=MIN_NET_RR;
    }
    // Require minimum sellable quantity and notional even after a planned stop and
    // conservative base-fee/price buffer. Never increase quantity to meet minimum.
    static boolean sellableAtStop(LiveCore.Rule r, BigDecimal qty,BigDecimal price,double distance){
        BigDecimal net=qty.multiply(BigDecimal.ONE.subtract(LiveCore.FEE_BUFFER));
        BigDecimal stop=price.multiply(LiveCore.d(1-distance)).multiply(BigDecimal.ONE.subtract(LiveCore.PRICE_BUFFER));
        stop=r.price(stop,true);
        return LiveCore.pos(stop)&&!LiveCore.belowMinimum(net,stop,r);
    }
    static boolean newPosition(LiveCore.Position p){return p.learningStrategy.startsWith(VERSION+"|");}
}
