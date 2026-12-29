package nl.bitvavotradingpro.paper;

import java.math.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Separate, opt-in spot execution pilot. Never sends a short, leveraged or withdrawal request. */
final class LiveCore {
    static final String TRIM="Gedeeltelijke winstname";
    static final BigDecimal ZERO=BigDecimal.ZERO, FEE_BUFFER=new BigDecimal("0.01"), PRICE_BUFFER=new BigDecimal("0.001");
    static final MathContext MC=MathContext.DECIMAL128;
    static BigDecimal d(double v){if(!Double.isFinite(v))throw new IllegalArgumentException("Invalid decimal");return BigDecimal.valueOf(v);}
    static BigDecimal min(BigDecimal a,BigDecimal b){return a.min(b);}
    static boolean pos(BigDecimal a){return a!=null&&a.signum()>0;}
    static BigDecimal floor(BigDecimal x,int decimals){return x.setScale(decimals,RoundingMode.DOWN);}
    static final class Balance {
        final BigDecimal available,locked;
        Balance(BigDecimal available,BigDecimal locked){if(available.signum()<0||locked.signum()<0)throw new IllegalArgumentException();this.available=available;this.locked=locked;}
    }
    /** Entry limits are the original conservative cost-based allocation, not market value.
     * Exchange-locked EUR is diagnostic only: available already excludes it.
     * A pending intent is never available to a second entry, even before exchange confirmation. */
    static final class Capital {
        final BigDecimal invested, marked, ceiling, headroom, cash, free, reserved, pendingBuy, spendable;
        Capital(State s, TradingSettings settings, Balance eur){
            invested=s.committed(); marked=s.equity().subtract(s.cash);
            // Explicit full-budget mode allows the cash reserve to be deployed, but never
            // exceeds the fixed user allocation. All lower settings retain the marked-equity cap.
            ceiling=(settings.totalPct==100?s.budget:s.equity().min(s.budget).multiply(d(settings.total()))).max(ZERO);
            headroom=ceiling.subtract(invested).max(ZERO);
            cash=s.cash; free=eur==null?null:eur.available; reserved=eur==null?null:eur.locked;
            pendingBuy=s.pending!=null&&s.pending.buy?s.pending.qty.multiply(s.pending.price).multiply(BigDecimal.ONE.add(FEE_BUFFER)):ZERO;
            spendable=eur==null||s.pending!=null||s.blocked||s.halted||eur.available.compareTo(cash)<0?ZERO:cash.max(ZERO).min(eur.available).min(headroom);
        }
        BigDecimal allowed(State s, TradingSettings settings, Engine.Quote q,double momentum,double distance){
            return spendable.min(s.maxOrder).min(s.equity().min(s.budget).multiply(d(allocation(settings,q,momentum,distance)))).max(ZERO);
        }
    }
    static final class Rule {
        final BigDecimal minBase,maxBase,minQuote,maxQuote,tick;
        final int quantityDecimals;
        Rule(BigDecimal minBase,BigDecimal maxBase,BigDecimal minQuote,BigDecimal maxQuote,BigDecimal tick,int decimals){
            if(!pos(minBase)||!pos(maxBase)||!pos(minQuote)||!pos(maxQuote)||!pos(tick)||maxBase.compareTo(minBase)<0||maxQuote.compareTo(minQuote)<0||decimals<0||decimals>18)throw new IllegalArgumentException("Invalid market rule");
            this.minBase=minBase;this.maxBase=maxBase;this.minQuote=minQuote;this.maxQuote=maxQuote;this.tick=tick;this.quantityDecimals=decimals;
        }
        BigDecimal price(BigDecimal raw,boolean buy){
            return raw.divide(tick,0,buy?RoundingMode.DOWN:RoundingMode.UP).multiply(tick).stripTrailingZeros();
        }
        BigDecimal quantity(BigDecimal raw){return floor(raw.min(maxBase),quantityDecimals);}
        boolean valid(BigDecimal qty,BigDecimal price){
            BigDecimal quote=qty.multiply(price);
            return pos(qty)&&pos(price)&&qty.compareTo(minBase)>=0&&qty.compareTo(maxBase)<=0&&quote.compareTo(minQuote)>=0&&quote.compareTo(maxQuote)<=0;
        }
    }
    static final class Order {
        final String id,market,reason;final boolean buy;final BigDecimal qty,price;final double distance;final boolean dynamic;
        double learningMomentum; String learningStrategy="", originVersion="";
        final long created;
        Order(String id,String market,boolean buy,BigDecimal qty,BigDecimal price,double distance,String reason,long created){
            this(id,market,buy,qty,price,distance,reason,created,false);
        }
        Order(String id,String market,boolean buy,BigDecimal qty,BigDecimal price,double distance,String reason,long created,boolean dynamic){
            UUID.fromString(id);if(market==null||!market.matches("[A-Z0-9]+-EUR")||!pos(qty)||!pos(price)||!Double.isFinite(distance)||distance<0||distance>.05||created<=0)throw new IllegalArgumentException("Invalid order");
            this.id=id;this.market=market;this.buy=buy;this.qty=qty;this.price=price;this.distance=distance;this.reason=reason;this.created=created;this.dynamic=dynamic;
        }
        String base(){return market.substring(0,market.length()-4);}
    }
    static final class Execution {
        final String id,market;final boolean buy,terminal,settled;final BigDecimal qty,quote,fee;final String feeCurrency;
        Execution(String id,String market,boolean buy,boolean terminal,boolean settled,BigDecimal qty,BigDecimal quote,BigDecimal fee,String feeCurrency){
            this.id=id;this.market=market;this.buy=buy;this.terminal=terminal;this.settled=settled;this.qty=qty;this.quote=quote;this.fee=fee;this.feeCurrency=feeCurrency;
        }
    }
    interface Broker {
        Map<String,Balance> balances()throws Exception;
        Rule rule(String market)throws Exception;
        void submit(Order order)throws Exception;
        Execution lookup(Order order)throws Exception;
    }
    interface Journal {void save(State state)throws Exception;}
    static final class Position {
        final String market;BigDecimal qty,cost,entry,stop,target,high,last;String exit="";double trailDistance;boolean dust,trimmed;
        String learningStrategy=""; double learningMomentum; BigDecimal learningCost=ZERO, learningPnl=ZERO;
        long confirmedAt;
        String originVersion="", entryReason="";
        BigDecimal feesEur=ZERO,feesBase=ZERO,netConfirmed=ZERO;
        void addFee(Execution x){
            if("EUR".equals(x.feeCurrency))feesEur=feesEur.add(x.fee);
            else feesBase=feesBase.add(x.fee);
        }
        String entryInfo(){
            return "Instap "+stamp(confirmedAt)+" · versie "+known(originVersion)+" · "+known(entryReason);
        }
        String totalFees(){
            if(confirmedAt==0)return "onbekend";
            return "€"+exact(feesEur)+" + "+market.substring(0,market.length()-4)+" "+exact(feesBase);
        }
        Position(String market,BigDecimal qty,BigDecimal cost,BigDecimal entry,BigDecimal stop,BigDecimal target,BigDecimal high,BigDecimal last){
            this.market=market;this.qty=qty;this.cost=cost;this.entry=entry;this.stop=stop;this.target=target;this.high=high;this.last=last;
        }
    }
    static final class State {
        final String account; final BigDecimal budget,maxOrder;BigDecimal cash,dayStart,realized=ZERO;
        String day="",status="Live gepauzeerd";boolean halted=false,blocked=false;
        long lastUpdate;
        final TradeLearner learner=new TradeLearner();
        final PostTradeReview review=new PostTradeReview();
        Order pending;final Map<String,Position> positions=new LinkedHashMap<>();
        final Map<String,Long> cooldowns=new HashMap<>();
        final List<String> events=new ArrayList<>();
        State(String account,BigDecimal budget,BigDecimal maxOrder){
            if(account==null||account.isEmpty()||!pos(budget)||!pos(maxOrder)||maxOrder.compareTo(budget)>0)throw new IllegalArgumentException("Invalid live limits");
            this.account=account;this.budget=budget;this.maxOrder=maxOrder;cash=budget;dayStart=budget;
        }
        /** A user-authorized allocation change, not trading P&L or an exchange transfer. */
        State adjustedBudget(BigDecimal newBudget,BigDecimal newMaximum,BigDecimal availableEUR){
            if(blocked||pending!=null||!positions.isEmpty())throw new IllegalStateException("Live orders or blockage");
            if(!pos(newBudget)||!pos(newMaximum)||newBudget.scale()<0||newBudget.scale()>2||newMaximum.scale()<0||newMaximum.scale()>2||newBudget.precision()>12||newMaximum.precision()>12||newMaximum.compareTo(newBudget)>0)throw new IllegalArgumentException("Invalid budget limits");
            BigDecimal delta=newBudget.subtract(budget),newCash=cash.add(delta),newDayStart=dayStart.add(delta);
            if(newCash.signum()<0||newDayStart.signum()<=0||availableEUR==null||availableEUR.compareTo(cash.max(newCash))<0)throw new IllegalArgumentException("Insufficient available EUR or invalid allocation");
            State next=new State(account,newBudget,newMaximum);
            next.cash=newCash;next.dayStart=newDayStart;next.realized=realized;next.day=day;next.halted=halted;next.blocked=blocked;next.lastUpdate=lastUpdate;
            next.cooldowns.putAll(cooldowns);next.events.addAll(events);next.learner.outcomes.addAll(learner.outcomes);next.review.entries.addAll(review.entries);
            next.status="Budget gewijzigd • service uit";
            next.event("BUDGETWIJZIGING (geen trade) • "+budget.toPlainString()+" → "+newBudget.toPlainString()+" EUR • max. order "+newMaximum.toPlainString()+" EUR");
            return next;
        }
        BigDecimal committed(){BigDecimal c=ZERO;for(Position p:positions.values())c=c.add(p.cost);return c;}
        BigDecimal equity(){BigDecimal x=cash;for(Position p:positions.values())x=x.add(p.qty.multiply(p.last));return x;}
        void event(String s){events.add(0,s);while(events.size()>100)events.remove(events.size()-1);}
    }
    private final State state;private final Broker broker;private final Journal journal;private final TradingSettings settings;
    private final Map<String,Deque<Engine.Quote>> history=new HashMap<>();
    private boolean failed=false;
    // Audit only. A pending order retains the submitting build across app updates.
    String appVersion="";
    private static String known(String value){return value==null||value.isEmpty()?"onbekend":value;}
    private static String stamp(long time){
        if(time<=0)return "onbekend";
        return java.time.Instant.ofEpochMilli(time).atZone(Engine.ZONE)
            .format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss XXX",Locale.ROOT));
    }
    private static String exact(BigDecimal n){return n.stripTrailingZeros().toPlainString().replace('.',',');}
    private static String confirmation(Execution x,long now){
        return "Bevestigd "+stamp(now)+" · kosten "+x.feeCurrency+" "+exact(x.fee);
    }
    interface TrendSource { TrendAnalysis.Signal fetch(String market,long now)throws Exception; }
    private final TrendSource trendSource;
    private static final class CachedTrend {final TrendAnalysis.Signal signal;final long at;CachedTrend(TrendAnalysis.Signal signal,long at){this.signal=signal;this.at=at;}}
    private final Map<String,CachedTrend> trends=new HashMap<>();
    private long nextTrendRead;
    final AltTrial trial=new AltTrial();
    private final AdaptiveScanner scanner=new AdaptiveScanner();
    private final AdaptiveScanner.Shadow shadow=new AdaptiveScanner.Shadow();
    Map<String,String> scanDetails=Collections.emptyMap();
    String shadowSummary="Vergelijking: wacht op koershistorie",rotation="Geen rotatievoorstel";
    private static String detail(AdaptiveScanner.Metrics m,String reason){
        return "5m "+AdaptiveScanner.percent(m.m5)+" · 15m "+AdaptiveScanner.percent(m.m15)+" · 60m "+AdaptiveScanner.percent(m.m60)
            +" · 24u-omzet Δ5m "+AdaptiveScanner.percent(m.volume5)+(m.breakout?" · UITBRAAK":"")+"\n"+reason;
    }
    // In-memory diagnostics, never used as an alternative to fresh balance or order validation.
    static final class BalanceSnapshot {
        final Balance eur; final long at;
        BalanceSnapshot(Balance eur,long at){this.eur=eur;this.at=at;}
    }
    BalanceSnapshot balanceSnapshot;
    String ruleSample=""; long ruleCheckedAt;
    int freshCount,warmingCount,signalCount;
    boolean resumeReady; String stage="Start"; Exception lastFailure;
    Map<String,Balance> readBalances()throws Exception{
        stage="Saldo";balanceSnapshot=null;
        Map<String,Balance> bs=broker.balances();
        balanceSnapshot=new BalanceSnapshot(bal(bs,"EUR"),System.currentTimeMillis());return bs;
    }
    LiveCore(State state,Broker broker,Journal journal,TradingSettings settings){this(state,broker,journal,settings,null);}
    LiveCore(State state,Broker broker,Journal journal,TradingSettings settings,TrendSource trendSource){this.state=state;this.broker=broker;this.journal=journal;this.settings=settings;this.trendSource=trendSource;}
    /** Read-only market-rule probe, used before arming on an empty bot portfolio. */
    String probeRule(Collection<Engine.Quote> quotes,long now)throws Exception{
        stage="Marktregels controle";
        String chosen=null;
        for(Engine.Quote q:quotes){
            if(q.valid(now)&&q.market.matches("[A-Z0-9]+-EUR")){
                if("BTC-EUR".equals(q.market)){chosen=q.market;break;}
                if(chosen==null||q.market.compareTo(chosen)<0)chosen=q.market;
            }
        }
        if(chosen==null)return null;
        return checkedRule(chosen)!=null?chosen:null;
    }
    private Rule checkedRule(String market)throws Exception{
        Rule r=broker.rule(market);
        if(r!=null){ruleSample=market;ruleCheckedAt=System.currentTimeMillis();}
        return r;
    }
    private void save()throws Exception{
        if(failed)throw new IllegalStateException("Live journal fault");
        stage="Orderjournaal";try{journal.save(state);}catch(Exception e){failed=true;throw e;}
    }
    private void note(String status)throws Exception{state.status=status;save();}
    private Balance bal(Map<String,Balance> bs,String asset){return bs.getOrDefault(asset,new Balance(ZERO,ZERO));}
    private void submit(Order o,BooleanSupplier stillAllowed)throws Exception{
        if(!stillAllowed.getAsBoolean())return;
        if(state.pending!=null)throw new IllegalStateException("Pending order");
        o.originVersion=appVersion;state.pending=o;state.status="Order voorbereid: "+o.market;
        save(); // Durable intent BEFORE any network submission. Never re-send this ID.
        if(!stillAllowed.getAsBoolean()){
            state.pending=null;note("Order niet verstuurd; noodstop actief");return;
        }
        balanceSnapshot=null; // Account balance can change as soon as the order is sent.
        stage="Order verzenden";try{broker.submit(o);}catch(Exception e){lastFailure=e;state.blocked=true;note("Orderstatus onbekend; GEEN nieuwe orders • "+LiveFailure.describe(e));return;}
        note("Order ingestuurd; wacht op bevestigde afwikkeling");
    }
    private void reconcile(long now)throws Exception{
        Order o=state.pending;
        final Execution x;
        stage="Ordercontrole";try{x=broker.lookup(o);}catch(Exception e){lastFailure=e;state.blocked=true;note("Order niet bevestigd; bot geblokkeerd • "+LiveFailure.describe(e));return;}
        if(!o.id.equals(x.id)||!o.market.equals(x.market)||o.buy!=x.buy){state.blocked=true;note("Order-ID afwijking; bot geblokkeerd");return;}
        if(!x.terminal||!x.settled){note("Wacht op definitieve order en afwikkeling");return;}
        if(x.fee.signum()<0||x.qty.signum()<0||x.quote.signum()<0||x.qty.compareTo(o.qty)>0||x.qty.signum()==0&&x.quote.signum()!=0||x.qty.signum()>0&&x.quote.signum()==0){
            state.blocked=true;note("Onverwachte uitvoeringsgegevens");return;
        }
        if(x.qty.signum()==0){state.pending=null;state.cooldowns.put(o.market,now+settings.cooldownMillis());state.event(o.market+" • geen uitvoering · "+stamp(now)+" · "+o.reason);note("Order zonder uitvoering; niet herhaald");return;}
        boolean eur="EUR".equals(x.feeCurrency),base=o.base().equals(x.feeCurrency);
        if(!eur&&!base){state.blocked=true;note("Onbekende fee-munt; controleer order");return;}
        // Validate IOC limit price using actual aggregate fills; exchange rounds quote.
        BigDecimal tolerance=new BigDecimal("0.00000001");
        if(o.buy&&x.quote.compareTo(o.price.multiply(x.qty).add(tolerance))>0||!o.buy&&x.quote.add(tolerance).compareTo(o.price.multiply(x.qty))<0){
            state.blocked=true;note("Uitvoering buiten limiet; controleer Bitvavo");return;
        }
        if(o.buy){
            BigDecimal qty=x.qty.subtract(base?x.fee:ZERO), cost=x.quote.add(eur?x.fee:ZERO);
            if(!pos(qty)||!pos(cost)||state.positions.containsKey(o.market)){state.blocked=true;note("Onverwachte koopafwikkeling");return;}
            BigDecimal entry=cost.divide(qty,MC);
            state.cash=state.cash.subtract(cost);
            state.positions.put(o.market,new Position(o.market,qty,cost,entry,entry.multiply(d(1-o.distance)),
                entry.multiply(d(1+(o.dynamic?Math.max(.05,2.5*o.distance):2*o.distance))),entry,entry));
            Position bought=state.positions.get(o.market);
            bought.confirmedAt=now;bought.originVersion=o.originVersion;bought.entryReason=o.reason;
            bought.addFee(x);
            if(o.dynamic)bought.trailDistance=Math.max(.02,Math.min(.04,o.distance));
            if(!o.learningStrategy.isEmpty()){bought.learningStrategy=o.learningStrategy;bought.learningMomentum=o.learningMomentum;bought.learningCost=cost;}
            if(state.cash.signum()<0||cost.compareTo(state.maxOrder)>0)state.blocked=true;
            state.event("KOOP "+o.market+" • "+cost.toPlainString()+" EUR\n"+confirmation(x,now)
                +" · versie "+known(o.originVersion)+" · "+o.reason);
        }else{
            Position p=state.positions.get(o.market);
            BigDecimal qty=x.qty.add(base?x.fee:ZERO), returned=x.quote.subtract(eur?x.fee:ZERO);
            if(p==null||!pos(qty)||qty.compareTo(p.qty)>0||returned.signum()<0){state.blocked=true;note("Verkoopafwikkeling wijkt af; controleer Bitvavo");return;}
            BigDecimal cost=p.cost.multiply(qty).divide(p.qty,MC);
            state.cash=state.cash.add(returned);state.realized=state.realized.add(returned.subtract(cost));
            p.qty=p.qty.subtract(qty);p.cost=p.cost.subtract(cost);
            p.addFee(x);p.netConfirmed=p.netConfirmed.add(returned.subtract(cost));
            if(!p.learningStrategy.isEmpty())p.learningPnl=p.learningPnl.add(returned.subtract(cost));
            if(p.qty.signum()==0){
                if(!p.learningStrategy.isEmpty()&&pos(p.learningCost)){
                    // Only confirmed, fully closed bot-owned positions; partial exits are aggregated.
                    state.learner.add(new TradeLearner.Outcome(now,p.market,p.learningStrategy,o.reason,false,1,p.learningMomentum,p.learningCost.doubleValue(),p.learningPnl.doubleValue()));
                }
                state.positions.remove(o.market);
                long cd=settings.cooldownMillis();
                if(trendSource!=null&&state.learner.recentLosses(o.market,now)>=2)cd=Math.max(cd,30*60_000L);
                state.cooldowns.put(o.market,now+cd);
                state.review.add(o.market,now,x.quote.divide(x.qty,MC).doubleValue());
            }
            else {
                if(TRIM.equals(o.reason)){p.trimmed=true;}else{p.exit=o.reason;}
                p.dust=false;
            }
            BigDecimal cumulative=p.confirmedAt>0?p.netConfirmed:
                !p.learningStrategy.isEmpty()&&pos(p.learningCost)?p.learningPnl:null;
            String total=cumulative==null?"onbekend":"€"+exact(cumulative.setScale(2,RoundingMode.HALF_UP));
            String summary=p.qty.signum()==0?"Gesloten · netto hele positie "+total+" · kosten totaal "+p.totalFees()
                :"Deelverkoop · netto tot nu toe "+total+" · restant "+exact(p.qty);
            state.event("VERKOOP "+o.market+" • "+returned.toPlainString()+" EUR • resultaat "
                +returned.subtract(cost).setScale(2,RoundingMode.HALF_UP)+"\n"+confirmation(x,now)
                +" · "+o.reason+"\n"+p.entryInfo()+"\n"+summary);
        }
        state.pending=null;
        note(state.blocked?"Order verwerkt; controle vereist, nieuwe orders geblokkeerd":"Order bevestigd en volledig verwerkt");
    }
    private boolean validHolding(Position p,Map<String,Balance> bs){
        Balance b=bal(bs,p.market.substring(0,p.market.length()-4));
        return b.available.compareTo(p.qty)>=0&&b.locked.signum()==0;
    }
    static boolean belowMinimum(BigDecimal total,BigDecimal price,Rule r){
        BigDecimal quantized=floor(total,r.quantityDecimals);
        return quantized.compareTo(r.minBase)<0||quantized.multiply(price).compareTo(r.minQuote)<0;
    }
    /** Additional confirmation only: no allocation or risk adjustment.
     * With fresh comparable BTC history, an altcoin must outperform BTC over one hour
     * by at least 0.20 percentage point. BTC itself is exempt from this comparison;
     * its broader market trend is still mandatory in the candidate policy. */
    static boolean relativeStrengthAllows(String market,double candidateHour,double btcHour){
        if("BTC-EUR".equals(market))return true;
        return Double.isFinite(btcHour)&&Double.isFinite(candidateHour)&&candidateHour>=btcHour+.002;
    }
    static double allocation(TradingSettings s,Engine.Quote q,double momentum,double distance){
        double strength=Math.max(0,Math.min(1,(momentum/s.momentum()-1)/2));
        double quality=Math.max(0,1-q.spread()/s.spread());
        double depth=Math.max(0,Math.min(1,q.ask*q.askSize/Math.max(1,q.volume*.001)));
        double stability=Math.max(0,Math.min(1,(.05-distance)/.03));
        return s.coin()*(.40+.60*(.50*strength+.20*quality+.15*depth+.15*stability));
    }
    static boolean strongMomentum(Deque<Engine.Quote> h,Engine.Quote q,TradingSettings s){
        if(h==null||h.size()<3||q.spread()>s.spread()||q.volume<s.minimumVolume)return false;
        Iterator<Engine.Quote> it=h.descendingIterator();Engine.Quote newest=it.next(),prev=it.next(),old=it.next();
        return newest.timestamp==q.timestamp&&newest.timestamp-old.timestamp>=40_000
            &&newest.timestamp-old.timestamp<=90_000&&newest.mid()>prev.mid()&&prev.mid()>old.mid()
            &&newest.mid()/old.mid()-1>=s.momentum()/2;
    }
    static void dynamicExit(Position p,boolean strong){
        // Never relax an existing stop, and always honor an exit already latched.
        if(!p.exit.isEmpty())return;
        double trigger=ProfitPolicy.newPosition(p)?Math.max(.035,p.trailDistance+.015):.05;
        if(p.high.compareTo(p.entry.multiply(d(1+trigger)))>=0){
            p.stop=p.stop.max(p.high.multiply(d(1-p.trailDistance))).max(p.entry.multiply(d(1.01)));
        }
        if(p.last.compareTo(p.stop)<=0){p.exit=p.stop.compareTo(p.entry)>0?"Trailing stop":"Stop-loss";return;}
        if(p.last.compareTo(p.target)>=0){
            BigDecimal cap=p.entry.multiply(d(1.20));
            if(strong&&p.last.compareTo(cap)<0&&p.target.compareTo(cap)<0){
                p.target=p.target.max(p.last).add(p.entry.multiply(d(.04))).min(cap);
            }else p.exit="Take profit";
        }
    }
    static BigDecimal trimQuantity(Position p,Rule r,BigDecimal price,BigDecimal bidSize){
        if(p.trimmed||!p.exit.isEmpty()||!pos(price)||p.trailDistance<=0)return ZERO;
        BigDecimal qty=r.quantity(p.qty.multiply(d(.40)).min(bidSize).min(r.maxQuote.divide(price,MC)));
        // Avoid intentionally leaving an unsellable remainder, including a conservative fee allowance.
        BigDecimal remainder=p.qty.subtract(qty.multiply(BigDecimal.ONE.add(FEE_BUFFER)));
        return r.valid(qty,price)&&!belowMinimum(remainder,price,r)?qty:ZERO;
    }
    void step(Collection<Engine.Quote> quotes,long now,BooleanSupplier entries,BooleanSupplier active)throws Exception{
        long started=System.nanoTime();
        resumeReady=false;freshCount=0;warmingCount=0;signalCount=0;lastFailure=null;stage="Veiligheidscontrole";scanDetails=Collections.emptyMap();rotation="Geen rotatievoorstel";
        if(failed)throw new IllegalStateException("Live journal fault");
        if(state.pending!=null){balanceSnapshot=null;reconcile(now);return;} // At most one outstanding request; never replay POST.
        if(state.blocked){readBalances();note("Live geblokkeerd • controle en handmatige afstemming nodig");return;}
        if(!active.getAsBoolean())return;
        Map<String,Engine.Quote> fresh=new HashMap<>();for(Engine.Quote q:quotes)if(q.valid(now)&&q.market.matches("[A-Z0-9]+-EUR"))fresh.put(q.market,q);
        trial.update(fresh,now);freshCount=fresh.size();scanner.update(fresh.values());state.review.update(fresh,now);trends.entrySet().removeIf(x->now-x.getValue().at>10*60_000L);
        Map<String,Balance> balances=readBalances();boolean all=true;
        if(fresh.isEmpty()){note("Geen verse markten • geen orders");return;}
        Balance eur=bal(balances,"EUR");
        if(eur.available.compareTo(state.cash)<0){state.blocked=true;
            note(eur.locked.signum()>0?"Vrij EUR lager dan botkas • EUR gereserveerd bij Bitvavo; controle nodig":"Vrij EUR lager dan botkas • saldoafwijking; controle nodig");return;}
        for(Position p:state.positions.values()){
            if(!validHolding(p,balances)){state.blocked=true;note("Extern gewijzigde positie; stop");return;}
            Engine.Quote q=fresh.get(p.market);if(q==null){all=false;continue;}
            p.last=d(q.bid);p.high=p.high.max(p.last);
        }
        String day=Engine.date(now);
        if(!day.equals(state.day)&&all){state.day=day;state.dayStart=state.equity();state.halted=false;}
        if(all&&state.equity().compareTo(state.dayStart.multiply(d(1-settings.dayLoss())))<=0)state.halted=true;
        state.lastUpdate=now;
        if(state.halted)for(Position p:state.positions.values())if(p.exit.isEmpty())p.exit="Dagverliesgrens";
        // Update real quote history even when scanning exits. Never extend targets on stale samples.
        for(Engine.Quote q:fresh.values()){
            Deque<Engine.Quote> h=history.computeIfAbsent(q.market,k->new ArrayDeque<>());
            if(!h.isEmpty()&&(q.timestamp<h.peekLast().timestamp||q.timestamp-h.peekLast().timestamp>90_000))h.clear();
            if(h.isEmpty()||q.timestamp-h.peekLast().timestamp>=20_000)h.add(q);
            while(!h.isEmpty()&&(q.timestamp-h.peekFirst().timestamp>300_000||h.size()>12))h.removeFirst();
        }
        history.keySet().retainAll(fresh.keySet());
        boolean exitWaiting=false;
        // Exit before entries, with persistent exit intent, including partial executions.
        for(Position p:state.positions.values()){
            Engine.Quote q=fresh.get(p.market);if(q==null)continue;
            if(p.exit.isEmpty()&&p.trailDistance>0){
                AdaptiveScanner.Metrics movement=scanner.metrics(q);
                boolean sustained=strongMomentum(history.get(p.market),q,settings);
                if(trendSource!=null)sustained=(sustained||Double.isFinite(movement.m15)&&movement.m15>0&&movement.m5>0)&&(!Double.isFinite(movement.m60)||movement.m60>=0);
                dynamicExit(p,sustained);
            }else if(p.exit.isEmpty()){
                if(p.last.compareTo(p.stop)<=0)p.exit="Stop-loss";
                else if(p.last.compareTo(p.target)>=0)p.exit="Take profit";
                else if(p.high.compareTo(p.entry.multiply(d(1.025)))>=0){
                    p.stop=p.stop.max(p.high.multiply(d(.985)));if(p.last.compareTo(p.stop)<=0)p.exit="Trailing stop";
                }
            }
            if(p.exit.isEmpty())continue;
            stage="Marktregels uitstap";Rule r=checkedRule(p.market);if(r==null){p.dust=false;exitWaiting=true;continue;}
            BigDecimal price=r.price(d(q.bid).multiply(BigDecimal.ONE.subtract(PRICE_BUFFER)),false);
            if(!pos(price)){p.dust=false;exitWaiting=true;continue;}
            p.dust=belowMinimum(p.qty,price,r);
            if(p.dust)continue;
            BigDecimal qty=r.quantity(p.qty.min(d(q.bidSize)).min(r.maxQuote.divide(price,MC)));
            if(!r.valid(qty,price)){exitWaiting=true;continue;}
            submit(new Order(UUID.randomUUID().toString(),p.market,false,qty,price,0,p.exit,now),active);return;
        }
        // Keep independently sampled live signal history, never import paper positions or fake P&L.
        resumeReady=all&&!state.halted&&!exitWaiting;
        if(exitWaiting){note("Uitstap wacht op markt/diepte • geen nieuwe aankopen");return;}
        // Legacy compatibility for offline regression fixtures. Production candidate avoids
        // discretionary trims altogether; mandatory exits still precede entries.
        if(trendSource==null&&all&&!state.halted&&entries.getAsBoolean()){
            for(Position p:state.positions.values()){
                Engine.Quote q=fresh.get(p.market);
                if(p.trimmed||!p.exit.isEmpty()||p.trailDistance<=0||p.last.compareTo(p.entry.multiply(d(1.08)))<0
                    ||!strongMomentum(history.get(p.market),q,settings))continue;
                stage="Marktregels winstname";Rule r=checkedRule(p.market);if(r==null)continue;
                BigDecimal price=r.price(d(q.bid).multiply(BigDecimal.ONE.subtract(PRICE_BUFFER)),false);
                BigDecimal qty=trimQuantity(p,r,price,d(q.bidSize));
                if(pos(qty)){submit(new Order(UUID.randomUUID().toString(),p.market,false,qty,price,0,TRIM,now),()->active.getAsBoolean()&&entries.getAsBoolean());return;}
            }
        }
        List<AdaptiveScanner.Candidate> ranked=new ArrayList<>();
        Map<String,String> details=new LinkedHashMap<>();scanDetails=details;
        String strategy=(trendSource==null?"live-v13":ProfitPolicy.VERSION)+"|"+TradeLearner.strategy(settings);
        for(Engine.Quote q:fresh.values()){
            Deque<Engine.Quote> h=history.get(q.market);
            AdaptiveScanner.Metrics metrics=scanner.metrics(q);
            String reason=null;
            if(state.positions.containsKey(q.market))reason="Al in botportefeuille";
            else if(state.cooldowns.getOrDefault(q.market,0L)>now)reason="Cooldown";
            Balance asset=bal(balances,q.market.substring(0,q.market.length()-4));
            if(reason==null&&(asset.available.signum()!=0||asset.locked.signum()!=0))reason="Bestaand extern bezit";
            if(reason==null&&q.mid()<=q.open)reason="Onder 24u-open";
            if(reason==null&&q.volume<settings.minimumVolume)reason="Volume onder minimum";
            if(reason==null&&q.spread()>settings.spread())reason="Spread boven maximum";
            if(reason==null&&(h.size()<6||h.peekLast().timestamp-h.peekFirst().timestamp<145_000)){warmingCount++;reason="Warm-up";}
            if(reason!=null){details.put(q.market,detail(metrics,reason));continue;}
            double m=q.mid()/h.peekFirst().mid()-1, lo=q.mid(),hi=q.mid();
            for(Engine.Quote v:h){lo=Math.min(lo,v.mid());hi=Math.max(hi,v.mid());}
            if(m<settings.momentum()||q.mid()<hi*.998){details.put(q.market,detail(metrics,"Kort momentum onvoldoende of terugval"));continue;}
            if(trendSource!=null&&!ProfitPolicy.steady(h,q)){details.put(q.market,detail(metrics,"Wacht op gelijkmatige koersontwikkeling"));continue;}
            if(trendSource!=null&&state.learner.lossPause(q.market,strategy,metrics.regime(),now)){details.put(q.market,detail(metrics,"Tijdelijke pauze na negatieve netto resultaten"));continue;}
            signalCount++;
            double distance=Math.max(.02,Math.min(.05,1.5*(hi/lo-1)));
            double score=m*metrics.rankFactor()*state.learner.adaptiveMultiplier(q.market,m,strategy,metrics.regime(),now);
            ranked.add(new AdaptiveScanner.Candidate(q,metrics,m,distance,score,strategy+"|regime="+metrics.regime()));
            details.put(q.market,detail(metrics,"Geldig signaal · wacht op ordercontrole"));
        }
        ranked.sort(Comparator.comparingDouble((AdaptiveScanner.Candidate c)->c.score).reversed().thenComparing(c->c.quote.market));
        // Present eligible signals first, then the biggest observed 15/5-minute movers.
        Map<String,String> ordered=new LinkedHashMap<>();
        for(AdaptiveScanner.Candidate c:ranked)ordered.put(c.quote.market,details.get(c.quote.market));
        List<Engine.Quote> movers=new ArrayList<>(fresh.values());
        Map<String,Double> moverScores=new HashMap<>();
        for(Engine.Quote q:movers){AdaptiveScanner.Metrics m=scanner.metrics(q);moverScores.put(q.market,Double.isFinite(m.m15)?m.m15:Double.isFinite(m.m5)?m.m5:-Double.MAX_VALUE);}
        movers.sort(Comparator.comparingDouble((Engine.Quote q)->moverScores.get(q.market)).reversed().thenComparing(q->q.market));
        for(Engine.Quote q:movers)ordered.putIfAbsent(q.market,details.get(q.market));
        details.clear();details.putAll(ordered);
        shadow.sample(fresh,ranked,now);shadowSummary=shadow.summary();
        if(!ranked.isEmpty()){
            LiveCore.Position weakest=null;
            for(Position p:state.positions.values())if(!p.dust&&p.exit.isEmpty()&&fresh.containsKey(p.market)
                &&(weakest==null||p.last.divide(p.entry,MC).compareTo(weakest.last.divide(weakest.entry,MC))<0))weakest=p;
            if(weakest!=null&&weakest.last.compareTo(weakest.entry)<0)
                rotation="Observatie: "+weakest.market+" onder instap · kandidaat "+ranked.get(0).quote.market+" · geen automatische rotatie";
        }
        history.keySet().retainAll(fresh.keySet());state.cooldowns.entrySet().removeIf(x->x.getValue()<=now);
        boolean observeOnly=!entries.getAsBoolean();
        if((observeOnly&&trendSource==null)||state.halted||!all||state.positions.size()>=settings.maxPositions||ranked.isEmpty()){note(state.halted?"Dagstop actief":!entries.getAsBoolean()?"Geen nieuwe aankopen; exitbewaking actief":!all?"Niet alle botposities hebben verse koersen":state.positions.size()>=settings.maxPositions?"Maximum aantal posities bereikt":warmingCount>0?"Wacht op momentum / voldoende meetgeschiedenis":"Wacht op geldig signaal • momentum, spread, volume of bestaand bezit");return;}
        // Preserve the allocation cap and all risk limits; classify the reason before fetching rules.
        Capital capital=new Capital(state,settings,eur);
        BigDecimal equity=state.equity().min(state.budget);
        if(capital.cash.signum()<=0){note("Botkas leeg • wacht op verkoop");return;}
        if(capital.headroom.signum()<=0){note("Totale allocatielimiet bereikt • wacht op verkoop of herstel van botwaarde");return;}
        // Real exchange validation is bounded: at most three candidate rule reads per scan.
        // An API/JSON failure propagates and stops entries; only ordinary invalid size/status falls through.
        int queries=0;
        TrendAnalysis.Signal btcTrend=null;
        boolean selective=false;
        if(trendSource!=null){
            Engine.Quote benchmark=fresh.get("BTC-EUR");
            if(benchmark==null){note("Marktfilter: BTC-koers ontbreekt, is ongeldig of verouderd");return;}
            CachedTrend btc=trends.get("BTC-EUR");
            if(btc==null||now/TrendAnalysis.BAR!=btc.at/TrendAnalysis.BAR){
                if(now<nextTrendRead){note("Marktfilter: wacht op BTC candles");return;}
                nextTrendRead=now+30_000L;stage="BTC trendcontrole";
                btc=new CachedTrend(trendSource.fetch("BTC-EUR",now),now);trends.put("BTC-EUR",btc);
            }
            btcTrend=btc.signal;
            switch(ProfitPolicy.market(btcTrend)){
                case UNKNOWN:note("BTC-data ontbreken · "+(btcTrend==null?"geen signaal":btcTrend.ready?"ongeldige trendwaarde":btcTrend.reason));return;
                case STRESS:note(ProfitPolicy.btcStatus(btcTrend));return;
                case SELECTIVE:selective=true;break;
                default:break;
            }
        }
        if(observeOnly&&!selective){note("Koopstop • exitbewaking actief");return;}
        for(AdaptiveScanner.Candidate candidate:ranked){
            if(queries>=3||!active.getAsBoolean()||(!selective&&!entries.getAsBoolean()))break;
            Engine.Quote best=candidate.quote;double bestMomentum=candidate.momentum,bestDistance=candidate.distance;
            BigDecimal allowed=capital.allowed(state,settings,best,bestMomentum,bestDistance);
            if(allowed.signum()<=0||allowed.compareTo(d(best.minOrder).multiply(BigDecimal.ONE.add(FEE_BUFFER)))<0){
                details.put(best.market,detail(candidate.metrics,"Cash/allocatie onder minimum"));continue;
            }
            if(selective&&("BTC-EUR".equals(best.market)||best.spread()>.0025)){
                details.put(best.market,detail(candidate.metrics,"Selectief: alleen altcoins met spread tot 0,25%"));continue;
            }
            if(trendSource!=null){
                CachedTrend cached=trends.get(best.market);
                if(cached==null||now/TrendAnalysis.BAR!=cached.at/TrendAnalysis.BAR){
                    if(now<nextTrendRead){details.put(best.market,detail(candidate.metrics,"Wacht op candlecontrole"));continue;}
                    nextTrendRead=now+30_000L;stage="Trendcontrole aankoop";
                    TrendAnalysis.Signal signal=trendSource.fetch(best.market,now);cached=new CachedTrend(signal,now);trends.put(best.market,cached);
                }
                details.put(best.market,detail(candidate.metrics,cached.signal.summary()));
                if(!cached.signal.ready||!cached.signal.bullish)continue;
                if(!ProfitPolicy.relativeAllows(best.market,cached.signal,btcTrend)){
                    details.put(best.market,detail(candidate.metrics,ProfitPolicy.rejection(best.market,cached.signal,btcTrend)));continue;
                }
                if(bestMomentum>Math.max(.025,3*cached.signal.atr)){details.put(best.market,detail(candidate.metrics,"Anti-FOMO: actuele koerssprong"));continue;}
                bestDistance=ProfitPolicy.distance(bestDistance,cached.signal);
                if(!ProfitPolicy.worthwhile(best,bestDistance)){details.put(best.market,detail(candidate.metrics,"Volatiliteit of netto risico-rendement onvoldoende"));continue;}
                allowed=capital.allowed(state,settings,best,bestMomentum,bestDistance);
            }
            stage="Marktregels aankoop";queries++;Rule r=checkedRule(best.market);
            if(r==null){details.put(best.market,detail(candidate.metrics,"Markt niet verhandelbaar"));continue;}
            BigDecimal price=r.price(d(best.ask).multiply(BigDecimal.ONE.add(PRICE_BUFFER)),true);
            if(!pos(price)){details.put(best.market,detail(candidate.metrics,"Ongeldige koopprijs"));continue;}
            BigDecimal quote=allowed.divide(BigDecimal.ONE.add(FEE_BUFFER),MC).min(r.maxQuote);
            BigDecimal riskQty=equity.multiply(d(settings.risk())).divide(price.multiply(d(bestDistance+.022)),MC);
            BigDecimal planned=quote.divide(price,MC).min(riskQty).min(d(best.askSize));
            // Reduce the final size after all existing constraints, including risk and depth.
            BigDecimal qty=r.quantity(selective?planned.min(r.maxBase).multiply(d(.5)):planned);
            if(trendSource!=null&&qty.compareTo(d(best.bidSize))>0){details.put(best.market,detail(candidate.metrics,"Te weinig volume op beste bod voor geplande positie"));continue;}
            if(!r.valid(qty,price)){details.put(best.market,detail(candidate.metrics,"Orderminimum, diepte of risicolimiet"));continue;}
            if(trendSource!=null&&!ProfitPolicy.sellableAtStop(r,qty,price,bestDistance)){details.put(best.market,detail(candidate.metrics,"Verkoopminimum bij stop niet haalbaar"));continue;}
            long decisionTime=now+(System.nanoTime()-started)/1_000_000L;
            if(trendSource!=null&&(!fresh.get("BTC-EUR").valid(decisionTime)||decisionTime/TrendAnalysis.BAR!=now/TrendAnalysis.BAR)){
                note("Wacht op verse BTC-koers en candlecontrole");return;
            }
            if(!best.valid(decisionTime)){details.put(best.market,detail(candidate.metrics,"Koers verouderd"));break;}
            if(selective){
                boolean startedTrial=trial.open(best,now);
                String message=startedTrial?"Proef gestart • "+best.market:"Altcoinproef loopt";
                details.put(best.market,detail(candidate.metrics,message+" • geen kooporder"));
                note(ProfitPolicy.btcStatus(btcTrend)+" • "+message+" • geen kooporder");
                return;
            }
            if(observeOnly||!entries.getAsBoolean()){note("Koopstop • exitbewaking actief");return;}
            details.put(best.market,detail(candidate.metrics,"Order voorbereid"));
            Order order=new Order(UUID.randomUUID().toString(),best.market,true,qty,price,bestDistance,"Momentum",now,true);
            order.learningMomentum=bestMomentum;order.learningStrategy=candidate.strategy;
            submit(order,()->active.getAsBoolean()&&entries.getAsBoolean());return;
        }
        note((btcTrend==null?"":ProfitPolicy.btcStatus(btcTrend)+" • ")+"Geen aankoop • zie Scanner");
    }
}
