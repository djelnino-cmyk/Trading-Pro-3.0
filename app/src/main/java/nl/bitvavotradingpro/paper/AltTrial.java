package nl.bitvavotradingpro.paper;

import java.util.Map;
import java.util.Locale;

/** One session-only observation at a time. No broker, balances or trading authority. */
final class AltTrial {
    private String market="";
    private long opened;
    private double entry;
    int count,wins,missed;
    double sum;
    boolean open(Engine.Quote q,long now){
        if(!market.isEmpty()||!q.valid(now))return false;
        market=q.market;opened=now;
        entry=q.ask*(1+ProfitPolicy.SLIP)*(1+ProfitPolicy.FEE);
        return true;
    }
    void update(Map<String,Engine.Quote> quotes,long now){
        if(market.isEmpty())return;
        if(now<opened||now-opened>990000L){missed++;market="";return;}
        Engine.Quote q=quotes.get(market);
        if(now-opened<900000L||q==null||!q.valid(now)||q.timestamp<opened+900000L)return;
        double result=q.bid*(1-ProfitPolicy.SLIP)*(1-ProfitPolicy.FEE)/entry-1;
        if(!Double.isFinite(result)){missed++;market="";return;}
        count++;sum+=result;if(result>0)wins++;market="";
    }
    String summary(){
        return "Altcoinproef bij zwakke BTC • deze sessie\n"+
            (market.isEmpty()?"Geen lopende proef":market+" • meting na 15 minuten")+
            "\nAfgerond "+count+" · positief "+wins+" · gemist "+missed+
            (count==0?"":String.format(Locale.ROOT,"\nGemiddeld na geschatte kosten %+.2f%%",100*sum/count))+
            "\nGeen orders. Vaste meetduur, zonder stops of koersdoelen.";
    }
}
