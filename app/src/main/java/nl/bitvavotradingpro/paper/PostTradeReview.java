package nl.bitvavotradingpro.paper;

import java.util.*;

/** Observational review on actual final fill price, no order authority. */
final class PostTradeReview {
    static final long[] WINDOWS={900_000L,1_800_000L,3_600_000L};
    static final class Entry {
        final String market;final long closed;final double exit;
        final double[] returns={Double.NaN,Double.NaN,Double.NaN};
        final boolean[] done=new boolean[3];
        Entry(String m,long t,double p){market=m;closed=t;exit=p;}
    }
    final List<Entry> entries=new ArrayList<>();
    void add(String market,long now,double price){if(now>0&&Double.isFinite(price)&&price>0){entries.add(new Entry(market,now,price));while(entries.size()>200)entries.remove(0);}}
    void update(Map<String,Engine.Quote> fresh,long now){
        for(Entry e:entries)for(int i=0;i<WINDOWS.length;i++)if(!e.done[i]&&now>=e.closed+WINDOWS[i]){
            Engine.Quote q=fresh.get(e.market);
            if(now<=e.closed+WINDOWS[i]+90_000&&q!=null&&q.timestamp>=e.closed+WINDOWS[i]&&q.valid(now)){e.returns[i]=q.bid/e.exit-1;e.done[i]=true;}
            else if(now>e.closed+WINDOWS[i]+90_000)e.done[i]=true;
        }
    }
    String summary(){
        StringBuilder b=new StringBuilder("Koers na definitieve verkoop (observatie):");
        for(int i=0;i<WINDOWS.length;i++){double sum=0;int n=0;for(Entry e:entries)if(Double.isFinite(e.returns[i])){sum+=e.returns[i];n++;}
            b.append("\n").append(WINDOWS[i]/60000).append("m: ").append(n==0?"nog geen meting":AdaptiveScanner.percent(sum/n)+" gemiddeld ("+n+")");}
        return b.toString();
    }
}
