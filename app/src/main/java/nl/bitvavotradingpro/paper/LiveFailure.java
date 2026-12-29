package nl.bitvavotradingpro.paper;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/** Only fixed labels and numeric HTTP/API codes escape the transport layer. Never log response bodies or secrets. */
final class LiveFailure extends IOException {
    final int http,api;
    LiveFailure(int http,int api){super("Bitvavo HTTP "+http+(api>0?" / foutcode "+api:""));this.http=http;this.api=api;}
    static final class MarketData extends IOException{
        MarketData(String market,String field){super("Markt "+market+" • ongeldige marktregels: "+field);}
    }
    static final class BalanceData extends IOException{
        BalanceData(String field){super("Ongeldige saldodata: "+field);}
    }
    static String describe(Exception e){
        if(e instanceof LiveFailure||e instanceof MarketData||e instanceof BalanceData)return e.getMessage();
        if(e instanceof SocketTimeoutException)return "Netwerktime-out";
        if(e instanceof UnknownHostException)return "DNS/verbinding niet beschikbaar";
        if(e instanceof IOException)return "Netwerk- of I/O-fout";
        if(e instanceof IllegalStateException)return "Ongeldige status of opslagfout";
        return "Ongeldige gegevens ("+e.getClass().getSimpleName()+")";
    }
    static boolean throttled(Exception e){return e instanceof LiveFailure&&((LiveFailure)e).http==429;}
}
