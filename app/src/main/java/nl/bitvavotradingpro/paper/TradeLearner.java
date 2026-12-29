package nl.bitvavotradingpro.paper;

import java.util.*;

/** On-device, bounded online learning from fully closed positions, with isolated paper and live journals.
 * Never changes the candidate filter, leverage, risk, sizing or exit rules.
 */
public final class TradeLearner {
    public static final int CAPACITY=600, MIN_GROUP=20;
    public boolean adaptive=true;
    public final List<Outcome> outcomes=new ArrayList<>();
    public static final class Outcome {
        public final long closed;
        public final String market, strategy, reason;
        public final boolean shortSide;
        public final int leverage;
        public final double momentum, cost, pnl;
        public Outcome(long closed,String market,String strategy,String reason,boolean shortSide,int leverage,double momentum,double cost,double pnl){
            if(closed<=0||market==null||!market.endsWith("-EUR")||strategy==null||strategy.isEmpty()||reason==null||
                !Engine.validLeverage(leverage)||shortSide&&leverage==1||!Double.isFinite(momentum)||momentum<0||
                !Engine.finitePositive(cost)||!Double.isFinite(pnl))throw new IllegalArgumentException("Invalid outcome");
            this.closed=closed;this.market=market;this.strategy=strategy;this.reason=reason;
            this.shortSide=shortSide;this.leverage=leverage;this.momentum=momentum;this.cost=cost;this.pnl=pnl;
        }
    }
    public static String strategy(TradingSettings s){
        return s.maxPositions+"|"+s.riskPct+"|"+s.dayLossPct+"|"+s.totalPct+"|"+s.coinPct+"|"+
            s.momentumPct+"|"+s.minimumVolume+"|"+s.spreadPct+"|"+s.cooldownMinutes;
    }
    public void add(Outcome x){outcomes.add(x);while(outcomes.size()>CAPACITY)outcomes.remove(0);}
    static int band(double m){return m<.01?0:m<.02?1:2;}
    public static final class Stats {
        public int count,wins;
        public double pnl, clipped,gains,losses;
        void add(Outcome x){count++;if(x.pnl>0){wins++;gains+=x.pnl;}else losses-=x.pnl;pnl+=x.pnl;clipped+=Math.max(-.15,Math.min(.15,x.pnl/x.cost));}
        // Prior of 20 neutral trades reduces influence of small samples. No risk escalation.
        double shrunk(){return count<MIN_GROUP?0:clipped/(count+20d);}
        public boolean ready(){return count>=MIN_GROUP;}
    }
    public Stats overall(){Stats s=new Stats();for(Outcome x:outcomes)s.add(x);return s;}
    public Stats coin(String market,boolean shortSide,int leverage,String strategy){
        Stats s=new Stats();
        for(Outcome x:outcomes)if(x.shortSide==shortSide&&x.leverage==leverage&&x.strategy.equals(strategy)&&x.market.equals(market))s.add(x);
        return s;
    }
    public Stats signal(double momentum,boolean shortSide,int leverage,String strategy){
        Stats s=new Stats();
        for(Outcome x:outcomes)if(x.shortSide==shortSide&&x.leverage==leverage&&x.strategy.equals(strategy)&&band(x.momentum)==band(momentum))s.add(x);
        return s;
    }
    /** Live only: preserve legacy outcomes, add recent regime context. Ranking, never sizing. */
    public double adaptiveMultiplier(String market,double momentum,String baseStrategy,String regime,long now){
        if(!adaptive)return 1;
        double[] sum=new double[3],weight=new double[3];int[] count=new int[3];
        for(Outcome x:outcomes){
            if(x.closed>now||x.shortSide||x.leverage!=1||!(x.strategy.equals(baseStrategy)||x.strategy.startsWith(baseStrategy+"|regime=")))continue;
            double w=Math.pow(.5,Math.max(0,now-x.closed)/(30d*86400000d));
            double r=Math.max(-.15,Math.min(.15,x.pnl/x.cost));
            boolean[] match={market.equals(x.market),band(momentum)==band(x.momentum),x.strategy.equals(baseStrategy+"|regime="+regime)};
            for(int i=0;i<match.length;i++)if(match[i]){count[i]++;sum[i]+=w*r;weight[i]+=w;}
        }
        double score=1;
        for(int i=0;i<3;i++)if(count[i]>=MIN_GROUP)score+=1.5*sum[i]/(weight[i]+20);
        return Math.max(.80,Math.min(1.20,score));
    }
    /** Recent confirmed losses can only extend cooldown, never increase sizing. */
    int recentLosses(String market,long now){
        int losses=0;
        for(int i=outcomes.size()-1;i>=0;i--){Outcome x=outcomes.get(i);if(x.closed>now||now-x.closed>24*3600000L||!market.equals(x.market)||x.shortSide||x.leverage!=1)continue;if(x.pnl>=0)break;if(++losses>=2)break;}
        return losses;
    }
    /** Temporary pause based only on actual closed net outcomes; never increases exposure.
     * Coin: two consecutive losses within 24h, pause 1h after latest loss.
     * Regime: at least 20 matching outcomes in 30d, negative net and profit factor <1,
     * pause 6h after the latest loss. Old strategies are not mixed with the new policy. */
    boolean lossPause(String market,String strategy,String regime,long now){
        if(recentLosses(market,now)>=2){
            long latest=0;for(Outcome x:outcomes)if(x.market.equals(market)&&!x.shortSide&&x.leverage==1&&x.closed<=now)latest=Math.max(latest,x.closed);
            if(now-latest<3600000L)return true;
        }
        Stats s=new Stats();long latestLoss=0;
        for(Outcome x:outcomes)if(!x.shortSide&&x.leverage==1&&x.closed<=now&&now-x.closed<=30L*86400000L&&x.strategy.equals(strategy+"|regime="+regime)){
            s.add(x);if(x.pnl<0)latestLoss=Math.max(latestLoss,x.closed);
        }
        return s.ready()&&s.pnl<0&&s.gains<s.losses&&now-latestLoss<6*3600000L;
    }
    public double multiplier(String market,double momentum,boolean shortSide,int leverage,String strategy){
        if(!adaptive)return 1;
        Stats a=coin(market,shortSide,leverage,strategy), b=signal(momentum,shortSide,leverage,strategy);
        double value=1+2*a.shrunk()+2*b.shrunk();
        return Math.max(.80,Math.min(1.20,value));
    }
}
