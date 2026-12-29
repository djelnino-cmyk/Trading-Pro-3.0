package nl.bitvavotradingpro.paper;

import java.util.Deque;
import java.math.BigDecimal;

/** Experimental, fail-closed spot entry policy. Thresholds are hypotheses, not forecasts. */
final class ProfitPolicy {
    static final String VERSION="live-v17";
    // Estimated taker fee per leg; actual confirmed fees remain authoritative.
    static final double FEE=.0025, SLIP=.001, MIN_NET_RR=1.5;
    static boolean marketAllows(TrendAnalysis.Signal btc) {
        return btc!=null&&btc.ready&&btc.m15>0&&btc.m60>0&&btc.m240>0;
    }
    static boolean relativeAllows(String market,TrendAnalysis.Signal coin,TrendAnalysis.Signal btc){
        return marketAllows(btc)&&coin!=null&&coin.ready&&coin.bullish&&
            LiveCore.relativeStrengthAllows(market,coin.m60,btc.m60);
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
