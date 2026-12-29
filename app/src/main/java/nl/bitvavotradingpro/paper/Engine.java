package nl.bitvavotradingpro.paper;

import java.time.*;
import java.util.*;

/** Paper-only spot and isolated-margin simulation engine. There is deliberately no order transport or credential handling. */
public final class Engine {
    public static final double START = 1000, FEE = .0025, SLIP = .001, RISK = .01,
            DAY_LIMIT = .05, MAX_TOTAL = .80, MAX_COIN = .10;
    public static final int MAX_POS = 15;
    // Illustrative fixed financing and maintenance margin: not the actual venue's asset-dependent terms.
    public static final double BORROW_HOUR=.0001, MAINTENANCE=.03, LIQ_FEE=.02;
    public static final int[] LEVERAGES={1,2,3,5,10};
    static boolean validLeverage(int x){for(int n:LEVERAGES)if(n==x)return true;return false;}
    public static final long MAX_AGE = 120_000L, COOLDOWN = 300_000L;
    static final ZoneId ZONE = ZoneId.of("Europe/Amsterdam");

    public static final class Quote {
        public final String market; public final double bid, ask, bidSize, askSize, volume, open, minOrder, maxOrder;
        public final long timestamp;
        public Quote(String market,double bid,double ask,double bidSize,double askSize,double volume,
                     double open,double minOrder,double maxOrder,long timestamp) {
            this.market=market; this.bid=bid; this.ask=ask; this.bidSize=bidSize; this.askSize=askSize;
            this.volume=volume; this.open=open; this.minOrder=minOrder; this.maxOrder=maxOrder; this.timestamp=timestamp;
        }
        public double mid(){return (bid+ask)/2;}
        public double spread(){return (ask-bid)/mid();}
        public boolean valid(long now){
            return market != null && market.endsWith("-EUR") && finitePositive(bid) && finitePositive(ask)
                && ask>=bid && finitePositive(bidSize) && finitePositive(askSize) &&
                Double.isFinite(volume) && volume>=0 && finitePositive(open) &&
                finitePositive(minOrder) && finitePositive(maxOrder) && maxOrder>=minOrder &&
                timestamp>0 && timestamp<=now+10_000 && now-timestamp<=MAX_AGE;
        }
    }
    public static final class Position {
        public String market; public double qty, cost, margin, entry, stop, target, high, lastBid; public long opened, quoteAt;
        public int leverage=1; public boolean shortSide=false;
        public String exitReason="", leverageReason="";
        // Entry-time facts and cumulative result; legacy open positions have learningCost=0.
        public double learningCost=0, learningPnl=0, learningMomentum=0;
        public String learningStrategy="";
        public double notional(){return qty*lastBid;}
        public double financing(){
            if(leverage==1)return 0;
            double borrowed=shortSide?qty*entry:Math.max(0,qty*entry-margin);
            return borrowed*BORROW_HOUR*Math.max(0,quoteAt-opened)/3_600_000d;
        }
        public double execution(double quote){return quote*(shortSide?1+SLIP:1-SLIP);}
        public double rawValue(double quote){
            double close=execution(quote);
            return margin+qty*(shortSide?entry-close:close-entry)-qty*close*FEE-financing();
        }
        public double value(){return Math.max(0,rawValue(lastBid)-("Liquidatie".equals(exitReason)?qty*lastBid*LIQ_FEE:0));}
        public double pnl(){return value()-cost;}
        public double liquidationPrice(){
            if(leverage==1)return 0;
            double interest=financing(), x;
            if(shortSide)x=(margin+qty*entry-interest)/(qty*(1+FEE)+qty*MAINTENANCE/(1+SLIP))/(1+SLIP);
            else x=(qty*entry+interest-margin)/(qty*(1-FEE)-qty*MAINTENANCE/(1-SLIP))/(1-SLIP);
            return Math.max(0,x);
        }
        public boolean shouldLiquidate(){return leverage>1&&rawValue(lastBid)<=notional()*MAINTENANCE;}
        public String direction(){return shortSide?"SHORT":"LONG";}
    }
    public static final class Event {
        public final long time; public final String market, side, reason; public final double eur, pnl;
        public Event(long t,String m,String s,String r,double e,double p){time=t;market=m;side=s;reason=r;eur=e;pnl=p;}
    }
    static final class Sample { final long t; final double price; Sample(long t,double p){this.t=t;price=p;} }
    public final Map<String,Position> positions=new LinkedHashMap<>();
    public final Map<String,Long> cooldowns=new HashMap<>();
    public final List<Event> events=new ArrayList<>();
    public final List<Double> curve=new ArrayList<>();
    private final Map<String,Deque<Sample>> history=new HashMap<>();
    public TradingSettings settings=TradingSettings.defaults();
    public TradeLearner learner=new TradeLearner();
    public String learningDecision="Nog geen nieuw gekozen signaal";
    public double cash=START, dayStart=START, realized=0;
    public String day="", status="Gepauzeerd";
    public boolean halted=false;
    public int scanned=0, eligible=0, trades=0, ready=0, signals=0, sampleMax=0, leverage=1;
    public long lastUpdate=0;
    /** Manual selected leverage, or the ceiling for future automatic positions. */
    public boolean autoLeverage=false;
    public static Engine newPaper(){Engine e=new Engine();e.autoLeverage=true;e.leverage=2;return e;}
    private double consistency(Deque<Sample> samples,boolean shortSide){
        int steps=0,good=0;Sample prior=null;
        for(Sample sample:samples){if(prior!=null){steps++;if(shortSide?sample.price<prior.price:sample.price>prior.price)good++;}prior=sample;}
        return steps==0?0:good/(double)steps;
    }

    static boolean finitePositive(double v){return Double.isFinite(v)&&v>0;}
    public double invested(){double x=0; for(Position p:positions.values())x+=p.value(); return x;}
    public double equity(){return cash+invested();}
    public double committed(){double v=0;for(Position p:positions.values())v+=p.cost;return v;}
    public double gross(){double v=0;for(Position p:positions.values())v+=p.notional();return v;}
    public double financing(){double v=0;for(Position p:positions.values())v+=p.financing();return v;}
    public double dayPnl(){return dayStart>0?equity()/dayStart-1:0;}
    public boolean anyStale(long now){for(Position p:positions.values())if(now-p.quoteAt>MAX_AGE || p.quoteAt>now+10_000)return true;return false;}
    static String date(long now){return Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate().toString();}
    private void event(long now,String m,String side,String reason,double amount,double pnl){
        events.add(0,new Event(now,m,side,reason,amount,pnl));
        if(events.size()>100)events.remove(events.size()-1);
    }
    public void step(Collection<Quote> quotes,long now){
        Map<String,Quote> fresh=new HashMap<>();
        for(Quote q:quotes)if(q.valid(now))fresh.put(q.market,q);
        scanned=fresh.size(); eligible=0;ready=0;signals=0;sampleMax=0;
        if(fresh.isEmpty()){status="Geen actuele koersen • geen orders"; return;}
        // Mark every held position before evaluating account-level limits.
        for(Position p:positions.values()){
            Quote q=fresh.get(p.market);
            if(q!=null){
                p.lastBid=p.shortSide?q.ask:q.bid;p.quoteAt=q.timestamp;
                p.high=p.shortSide?Math.min(p.high,p.lastBid):Math.max(p.high,p.lastBid);
                if(p.shouldLiquidate())p.exitReason="Liquidatie";
            }
        }
        boolean allPriced=true;
        for(Position p:positions.values())if(!fresh.containsKey(p.market))allPriced=false;
        String today=date(now);
        if(halted) for(Position p:positions.values())if(!"Liquidatie".equals(p.exitReason))p.exitReason="Dagverliesgrens";
        if(!today.equals(day) && allPriced){
            // Carry forward a pending liquidation even across midnight.
            day=today; dayStart=equity(); halted=false;
        }
        lastUpdate=now;
        if(allPriced && equity()<=dayStart*(1-settings.dayLoss()) && !halted){
            halted=true; event(now,"PORTFOLIO","STOP","Dagverliesgrens bereikt",equity(),equity()-dayStart);
        }

        // Exits precede new entries. The exit intent persists if displayed bid depth is insufficient.
        for(Position p:new ArrayList<>(positions.values())){
            if(halted&&!"Liquidatie".equals(p.exitReason))p.exitReason="Dagverliesgrens";
            Quote q=fresh.get(p.market); if(q==null)continue;
            if(p.exitReason.isEmpty()){
                if(p.shortSide?p.lastBid>=p.stop:p.lastBid<=p.stop)p.exitReason=(p.shortSide?p.stop<p.entry:p.stop>p.entry)?"Trailing stop":"Stop-loss";
                else if(p.shortSide?p.lastBid<=p.target:p.lastBid>=p.target)p.exitReason="Take profit";
            }
            if(p.exitReason.isEmpty() && (p.shortSide?p.high<=p.entry*.975:p.high>=p.entry*1.025)){
                p.stop=p.shortSide?Math.min(p.stop,p.high*1.015):Math.max(p.stop,p.high*.985);
                if(p.shortSide?p.lastBid>=p.stop:p.lastBid<=p.stop)p.exitReason="Trailing stop";
            }
            if(!p.exitReason.isEmpty())sell(p,q,now);
        }
        if(allPriced && equity()<=dayStart*(1-settings.dayLoss()) && !halted){
            halted=true; event(now,"PORTFOLIO","STOP","Dagverliesgrens bereikt",equity(),equity()-dayStart);
        }

        List<Quote> candidates=new ArrayList<>();
        Map<String,Double> scores=new HashMap<>();
        Map<String,Double> stops=new HashMap<>();
        Map<String,Double> momentums=new HashMap<>();
        Map<String,Double> consistencies=new HashMap<>();
        String strategy=TradeLearner.strategy(settings);
        Set<String> shortSignals=new HashSet<>();
        for(Quote q:fresh.values()){
            Deque<Sample> samples=history.computeIfAbsent(q.market,k->new ArrayDeque<>());
            if(!samples.isEmpty() && (q.timestamp<samples.peekLast().t || q.timestamp-samples.peekLast().t>90_000))samples.clear();
            if(samples.isEmpty() || q.timestamp-samples.peekLast().t>=20_000)
                samples.addLast(new Sample(q.timestamp,q.mid()));
            while(samples.size()>0 && (q.timestamp-samples.peekFirst().t>300_000 || samples.size()>12))samples.removeFirst();
            sampleMax=Math.max(sampleMax,samples.size());
            boolean longDay=q.mid()>q.open, shortDay=leverage>1&&q.mid()<q.open;
            if(q.volume<settings.minimumVolume || q.spread()>settings.spread() || (!longDay&&!shortDay))continue;
            eligible++;
            if(samples.size()<6 || samples.peekLast().t-samples.peekFirst().t<145_000)continue;
            ready++;
            double momentum=q.mid()/samples.peekFirst().price-1;
            double low=q.mid(),high=q.mid();for(Sample v:samples){low=Math.min(low,v.price);high=Math.max(high,v.price);}
            boolean longSignal=longDay&&momentum>=settings.momentum()&&q.mid()>=high*.998;
            boolean shortSignal=shortDay&&momentum<=-settings.momentum()&&q.mid()<=low*1.002;
            if(!longSignal&&!shortSignal)continue;
            double distance=Math.max(.02,Math.min(.05,1.5*(high/low-1)));
            double strength=Math.abs(momentum);
            double trend=consistency(samples,shortSignal);
            AutoLeverage.Choice choice=AutoLeverage.choose(this,q,shortSignal,strength,distance,trend,strategy);
            if(choice.leverage==0)continue;
            candidates.add(q);momentums.put(q.market,strength);consistencies.put(q.market,trend);
            scores.put(q.market,strength*learner.multiplier(q.market,strength,shortSignal,choice.leverage,strategy));stops.put(q.market,distance);
            if(shortSignal)shortSignals.add(q.market);
        }
        signals=candidates.size();
        history.keySet().retainAll(fresh.keySet());
        cooldowns.entrySet().removeIf(x->x.getValue()<=now);
        boolean pending=false;for(Position p:positions.values())if(!p.exitReason.isEmpty())pending=true;
        if(!halted && allPriced && !pending && today.equals(day)){
            candidates.sort((a,b)->{int cmp=Double.compare(scores.get(b.market),scores.get(a.market));return cmp!=0?cmp:a.market.compareTo(b.market);});
            for(Quote q:candidates){
                if(positions.size()>=settings.maxPositions)break;
                if(positions.containsKey(q.market)||cooldowns.containsKey(q.market))continue;
                boolean shortSide=shortSignals.contains(q.market);
                AutoLeverage.Choice choice=AutoLeverage.choose(this,q,shortSide,momentums.get(q.market),stops.get(q.market),consistencies.get(q.market),strategy);
                if(choice.leverage==0)continue;
                buy(q,stops.get(q.market),shortSide,now,momentums.get(q.market),strategy,choice);
                if(equity()<=dayStart*(1-settings.dayLoss())){halted=true; for(Position p:positions.values())if(!"Liquidatie".equals(p.exitReason))p.exitReason="Dagverliesgrens"; event(now,"PORTFOLIO","STOP","Dagverliesgrens bereikt",equity(),equity()-dayStart);break;}
            }
        }
        if(halted)status="Dagstop actief • geen nieuwe aankopen";
        else if(!allPriced)status="Koers ontbreekt • aankopen geblokkeerd";
        else if(pending)status="Uitstap wacht op beschikbare bieddiepte";
        else if(sampleMax<6)status="Markt opwarmen • "+sampleMax+"/6 koerspunten";
        else if(signals==0)status="Markt actief • wacht op koopsignaal";
        else status="Markt actief • "+signals+" signa(a)l(en) • paper";
        curve.add(equity()); if(curve.size()>240)curve.remove(0);
    }
    private void buy(Quote q,double stopDistance,boolean shortSide,long now,double momentum,String strategy,AutoLeverage.Choice choice){
        int leverage=choice.leverage;
        if(!validLeverage(leverage)||leverage>this.leverage||shortSide&&leverage==1)return;
        double eq=equity();if(!finitePositive(eq))return;
        double entry=shortSide?q.bid*(1-SLIP):q.ask*(1+SLIP);
        double stop=entry*(shortSide?1+stopDistance:1-stopDistance);
        double stopExec=stop*(shortSide?1+SLIP:1-SLIP);
        double costUnit=entry/leverage+entry*FEE;
        double borrowed=leverage==1?0:(shortSide?entry:entry*(1-1d/leverage));
        // Reserve one simulated hour's borrowing cost in planned initial stop risk.
        double expectedLoss=entry*FEE+Math.abs(entry-stopExec)+stopExec*FEE+borrowed*BORROW_HOUR;
        double mark=shortSide?q.ask:q.bid;
        double markExec=mark*(shortSide?1+SLIP:1-SLIP);
        double markUnit=Math.max(0,entry/leverage+(shortSide?entry-markExec:markExec-entry)-markExec*FEE);
        double friction=costUnit-markUnit;
        if(!finitePositive(expectedLoss)||!finitePositive(costUnit)||friction<0)return;
        double qty=Math.min(eq*settings.risk()/expectedLoss,cash/costUnit);
        qty=Math.min(qty,(settings.coin()*eq)/(costUnit+settings.coin()*friction));
        qty=Math.min(qty,(settings.total()*eq-committed())/(costUnit+settings.total()*friction));
        qty=Math.min(qty,(settings.total()*eq-invested())/(markUnit+settings.total()*friction));
        qty=Math.min(qty,Math.min(shortSide?q.bidSize:q.askSize,q.maxOrder/entry))*.999999;
        double notional=qty*entry,cost=qty*costUnit;
        if(!finitePositive(qty)||notional<q.minOrder||cost>cash)return;
        Position p=new Position();p.market=q.market;p.qty=qty;p.cost=cost;p.margin=notional/leverage;
        p.leverage=leverage;p.leverageReason=choice.reason;p.shortSide=shortSide;p.entry=entry;p.stop=stop;
        p.target=entry*(shortSide?1-2*stopDistance:1+2*stopDistance);
        p.high=mark;p.lastBid=mark;p.opened=now;p.quoteAt=q.timestamp;
        // Don't open if the simulated liquidation threshold is closer than the intended stop.
        if(p.leverage>1&&(p.shouldLiquidate()||(shortSide?p.liquidationPrice()<=p.stop:p.liquidationPrice()>=p.stop)))return;
        p.learningCost=p.cost;p.learningMomentum=momentum;p.learningStrategy=strategy;
        double factor=learner.multiplier(q.market,momentum,shortSide,leverage,strategy);
        learningDecision=q.market+" "+p.direction()+" "+leverage+"× · rangscore "+String.format(Locale.US,"%.0f%%",factor*100)+" · "+choice.reason;
        cash-=p.cost;positions.put(p.market,p);trades++;
        event(now,p.market,shortSide?"SHORT":"KOOP","Momentum • "+leverage+"× "+p.direction()+" • "+choice.reason,p.cost,0);
    }
    private void sell(Position p,Quote q,long now){
        boolean liquidation="Liquidatie".equals(p.exitReason);
        // Model forced liquidation as complete at the current quote; ordinary exits respect displayed depth.
        double qty=liquidation?p.qty:Math.min(p.qty,p.shortSide?q.askSize:q.bidSize);
        if(!finitePositive(qty))return;
        double share=qty/p.qty;
        double returned=Math.max(0,(p.rawValue(p.lastBid)-(liquidation?p.notional()*LIQ_FEE:0))*share);
        double cost=p.cost*share,pnl=returned-cost;
        cash+=returned;realized+=pnl;p.qty-=qty;p.cost-=cost;p.margin*=1-share;trades++;
        if(p.learningCost>0)p.learningPnl+=pnl;
        event(now,p.market,liquidation?"LIQUIDATIE":p.shortSide?"DEK SHORT":"VERKOOP",p.exitReason+" • "+p.leverage+"×",returned,pnl);
        if(p.qty<=1e-12){
            if(p.learningCost>0&&!p.learningStrategy.isEmpty())learner.add(new TradeLearner.Outcome(now,p.market,p.learningStrategy,p.exitReason,p.shortSide,p.leverage,p.learningMomentum,p.learningCost,p.learningPnl));
            positions.remove(p.market);cooldowns.put(p.market,now+settings.cooldownMillis());
        }
    }
}
