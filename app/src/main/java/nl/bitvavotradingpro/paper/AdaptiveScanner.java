package nl.bitvavotradingpro.paper;

import java.util.*;

/** All signals use locally observed, timestamped public quotes; no extra API requests. */
final class AdaptiveScanner {
    private static final long MIN=60_000L;
    private final Map<String,Deque<Engine.Quote>> observed=new HashMap<>();
    static final class Metrics {
        final double m5,m15,m60,volume5,drawdown,volatility;
        final boolean breakout;
        Metrics(double m5,double m15,double m60,double volume5,double drawdown,double volatility,boolean breakout){
            this.m5=m5;this.m15=m15;this.m60=m60;this.volume5=volume5;this.drawdown=drawdown;this.volatility=volatility;this.breakout=breakout;
        }
        String regime(){return (breakout?"uitbraak":(Double.isFinite(m15)&&m15>0?"trend":"kort"))+"-"+(volatility>.03?"volatiel":"rustig");}
        double rankFactor(){
            double factor=1;
            if(breakout)factor+=.10;
            if(Double.isFinite(m15)&&m15>0)factor+=.05;
            if(Double.isFinite(m60)&&m60>0)factor+=.05;
            if(Double.isFinite(volume5)&&volume5>.02)factor+=.05;
            if(Double.isFinite(m15)&&m15<0)factor-=.10;
            if(Double.isFinite(m60)&&m60<0)factor-=.05;
            if(volatility>.06)factor-=.10;
            return Math.max(.80,Math.min(1.25,factor));
        }
    }
    void update(Collection<Engine.Quote> quotes){
        Set<String> seen=new HashSet<>();
        for(Engine.Quote q:quotes){
            seen.add(q.market);Deque<Engine.Quote> h=observed.computeIfAbsent(q.market,k->new ArrayDeque<>());
            if(!h.isEmpty()&&(q.timestamp<h.peekLast().timestamp||q.timestamp-h.peekLast().timestamp>90_000))h.clear();
            if(h.isEmpty()||q.timestamp-h.peekLast().timestamp>=20_000)h.add(q);
            while(!h.isEmpty()&&(q.timestamp-h.peekFirst().timestamp>61*MIN||h.size()>190))h.removeFirst();
        }
        observed.keySet().retainAll(seen);
    }
    private static Engine.Quote at(Deque<Engine.Quote> h, long target){
        Engine.Quote best=null;long diff=Long.MAX_VALUE;
        for(Engine.Quote q:h){long delta=Math.abs(q.timestamp-target);if(delta<diff){best=q;diff=delta;}}
        return diff<=60_000?best:null;
    }
    private static double change(Engine.Quote now,Engine.Quote old){return old==null?Double.NaN:now.mid()/old.mid()-1;}
    Metrics metrics(Engine.Quote q){
        Deque<Engine.Quote> h=observed.get(q.market);
        if(h==null||h.isEmpty()||h.peekLast().timestamp!=q.timestamp)return new Metrics(Double.NaN,Double.NaN,Double.NaN,Double.NaN,0,0,false);
        Engine.Quote a5=at(h,q.timestamp-5*MIN),a15=at(h,q.timestamp-15*MIN),a60=at(h,q.timestamp-60*MIN);
        double hi=q.mid(),lo=q.mid(),priorHigh=0;
        for(Engine.Quote x:h)if(q.timestamp-x.timestamp<=5*MIN){
            hi=Math.max(hi,x.mid());lo=Math.min(lo,x.mid());
            if(x.timestamp<q.timestamp)priorHigh=Math.max(priorHigh,x.mid());
        }
        double m5=change(q,a5),m15=change(q,a15),m60=change(q,a60);
        // Rolling 24h quote turnover change, not measured 5 minute executed volume.
        double vol=a5!=null&&a5.volume>0?q.volume/a5.volume-1:Double.NaN;
        boolean breakout=a5!=null&&priorHigh>0&&q.mid()>priorHigh*1.001&&m5>0;
        return new Metrics(m5,m15,m60,vol,1-q.mid()/hi,hi/lo-1,breakout);
    }
    static String percent(double d){return Double.isFinite(d)?String.format(Locale.US,"%+.2f%%",100*d):"opbouw";}
    static final class Candidate {
        final Engine.Quote quote;final Metrics metrics;final double momentum,distance,score;final String strategy;
        Candidate(Engine.Quote q,Metrics m,double momentum,double distance,double score,String strategy){quote=q;metrics=m;this.momentum=momentum;this.distance=distance;this.score=score;this.strategy=strategy;}
    }
    static final class Shadow {
        private Candidate baseline,adaptive;private Engine.Quote btc;private long opened;
        int completed,btcCount;double baseSum,adaptiveSum,btcSum;
        // Observation only: one matched 15m pair at a time; no actual or paper account orders.
        void sample(Map<String,Engine.Quote> fresh,List<Candidate> ranked,long now){
            if(baseline!=null&&now-opened>=15*MIN){
                Engine.Quote a=fresh.get(baseline.quote.market),b=fresh.get(adaptive.quote.market);
                if(now-opened<=16*MIN&&a!=null&&b!=null){
                    baseSum+=net(baseline.quote,a);adaptiveSum+=net(adaptive.quote,b);completed++;Engine.Quote end=fresh.get("BTC-EUR");if(btc!=null&&end!=null){btcSum+=net(btc,end);btcCount++;}
                }
                baseline=adaptive=null;btc=null;
            }
            if(baseline==null&&!ranked.isEmpty()){
                baseline=Collections.max(ranked,Comparator.comparingDouble(c->c.momentum));adaptive=ranked.get(0);btc=fresh.get("BTC-EUR");opened=now;
            }
        }
        private double net(Engine.Quote entry,Engine.Quote end){return (end.bid*(1-Engine.SLIP)*(1-Engine.FEE))/(entry.ask*(1+Engine.SLIP)*(1+Engine.FEE))-1;}
        String summary(){return completed==0?"Vergelijking: wacht op 15 min observaties":"Shadow paper • "+completed+" paren • momentum "+percent(baseSum/completed)+" · adaptief "+percent(adaptiveSum/completed)+" gemiddeld"+(btcCount==0?"":" · BTC "+percent(btcSum/btcCount)+" ("+btcCount+" paren)");}
    }
}
