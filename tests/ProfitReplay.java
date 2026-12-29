package nl.bitvavotradingpro.paper;

import java.math.BigDecimal;
import java.util.*;

/** Offline spot-paper replay of actual LiveCore, never uses LiveApi or credentials.
 * Fixed constructed market paths are behavior tests, not historical validation. */
public class ProfitReplay {
    static int checks;
    static BigDecimal d(double n){return BigDecimal.valueOf(n);}
    static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);checks++;System.out.println("PASS "+s);}
    static TrendAnalysis.Signal trend(String market,boolean bull){
        double dir=bull?1:-1;
        return new TrendAnalysis.Signal(true,bull,"fixture","fixture",dir*.003,dir*.008,dir*("BTC-EUR".equals(market)?.01:.025),dir*.05,60,.5,dir,.006);
    }
    static final class PaperBroker implements LiveCore.Broker {
        final LiveCore.State state;
        int buys,sells;BigDecimal fees=BigDecimal.ZERO;
        PaperBroker(LiveCore.State state){this.state=state;}
        public Map<String,LiveCore.Balance> balances(){
            Map<String,LiveCore.Balance> m=new HashMap<>();
            m.put("EUR",new LiveCore.Balance(state.cash.max(BigDecimal.ZERO),BigDecimal.ZERO));
            for(LiveCore.Position p:state.positions.values())m.put(p.market.replace("-EUR",""),new LiveCore.Balance(p.qty,BigDecimal.ZERO));
            return m;
        }
        public LiveCore.Rule rule(String market){return LiveStrategyTest.RULE;}
        public void submit(LiveCore.Order o){
            if(state.pending!=o)throw new AssertionError("intent must precede simulation");
            if(o.buy)buys++;else sells++;
        }
        public LiveCore.Execution lookup(LiveCore.Order o){
            BigDecimal quote=o.qty.multiply(o.price),fee=quote.multiply(d(.0025));fees=fees.add(fee);
            return new LiveCore.Execution(o.id,o.market,o.buy,true,true,o.qty,quote,fee,"EUR");
        }
    }
    static final class Result {
        final LiveCore.State state;final PaperBroker b;
        Result(LiveCore.State s,PaperBroker b){state=s;this.b=b;}
        void print(String name){
            System.out.printf(Locale.US,"PAPER %s buys=%d sells=%d realized=%+.2f equity=%.2f fees=%.2f open=%d%n",name,b.buys,b.sells,state.realized,state.equity(),b.fees,state.positions.size());
        }
    }
    static Result replay(boolean bull,boolean missingBTC,boolean reversal)throws Exception{
        LiveCore.State s=new LiveCore.State("offline",d(800),d(150));PaperBroker b=new PaperBroker(s);
        LiveCore c=new LiveCore(s,b,x->{},TradingSettings.livePreset(2),(market,now)->trend(market,!market.equals("BTC-EUR")||bull));
        long t=EngineTest.T;
        for(int i=0;i<25;i++){
            long n=t+30000L*i;
            double price=i<12?10+i*.025:reversal?9.5:i<20?11.5:10.9;
            List<Engine.Quote> q=new ArrayList<>();q.add(AdaptiveTest.q("BBB-EUR",price,n,1e6));
            if(!missingBTC)q.add(AdaptiveTest.q("BTC-EUR",100,n,0));
            c.step(q,n,()->true,()->true);
        }
        return new Result(s,b);
    }
    public static void main(String[] args)throws Exception{
        replay(false,false,true).print("bearish BTC + alt reversal");
        replay(true,true,true).print("missing BTC");
        replay(true,false,true).print("confirmed trend then reversal");
        replay(true,false,false).print("confirmed trend then rally");
    }
}
