package nl.bitvavotradingpro.paper;

import java.util.*;

/** Deterministic OHLCV heuristics, not predictions. Only completed, continuous 5m bars. */
final class TrendAnalysis {
    static final long BAR=300_000L;
    static final class Bar {
        final long time; final double open,high,low,close,volume;
        Bar(long time,double open,double high,double low,double close,double volume){
            this.time=time;this.open=open;this.high=high;this.low=low;this.close=close;this.volume=volume;
        }
    }
    static final class Signal {
        final boolean ready,bullish; final String pattern,reason;
        final double m5,m15,m60,m240,rsi,fib,macd,atr;
        Signal(boolean ready,boolean bullish,String pattern,String reason,double m5,double m15,double m60,double m240,double rsi,double fib,double macd,double atr){
            this.ready=ready;this.bullish=bullish;this.pattern=pattern;this.reason=reason;this.m5=m5;this.m15=m15;this.m60=m60;this.m240=m240;this.rsi=rsi;this.fib=fib;this.macd=macd;this.atr=atr;
        }
        String summary(){return pattern+" · 5m "+AdaptiveScanner.percent(m5)+" · 15m "+AdaptiveScanner.percent(m15)+" · 1u "+AdaptiveScanner.percent(m60)+" · 4u "+AdaptiveScanner.percent(m240)+" · "+(ready?String.format(Locale.US,"RSI %.0f · Fib %.2f · MACD %s · ATR %.2f%%",rsi,fib,macd>0?"+":"−",100*atr):"geen betrouwbare candles")+" · "+reason;}
    }
    static Signal unavailable(){return unavailable("Geen complete verse candles");}
    static Signal unavailable(String reason){return new Signal(false,false,"Trend onbekend",reason,Double.NaN,Double.NaN,Double.NaN,Double.NaN,0,0,0,0);}
    static double ema(List<Bar> b,int period){double x=b.get(0).close,a=2d/(period+1);for(Bar v:b)x+=a*(v.close-x);return x;}
    static double change(List<Bar> b,int n){return b.get(b.size()-1).close/b.get(b.size()-1-n).close-1;}
    static double high(List<Bar> b,int start,int end){double v=0;for(int i=start;i<end;i++)v=Math.max(v,b.get(i).high);return v;}
    static double low(List<Bar> b,int start,int end){double v=Double.MAX_VALUE;for(int i=start;i<end;i++)v=Math.min(v,b.get(i).low);return v;}
    static double volume(List<Bar> b,int start,int end){double v=0;for(int i=start;i<end;i++)v+=b.get(i).volume;return v/(end-start);}
    static Signal analyze(List<Bar> raw,long now){
        List<Bar>b=new ArrayList<>();for(Bar v:raw)if(v.time<=now-BAR)b.add(v);
        b.sort(Comparator.comparingLong(v->v.time));int n=b.size();
        if(n<50)return unavailable(n+"/50 gesloten 5m-candles");
        if(now-b.get(n-1).time>=2*BAR)return unavailable("laatste gesloten 5m-candle verouderd");
        for(int i=0;i<n;i++){Bar v=b.get(i);if(v.time<=0||!Double.isFinite(v.open)||!Double.isFinite(v.high)||!Double.isFinite(v.low)||!Double.isFinite(v.close)||!Double.isFinite(v.volume)||v.low<=0||v.open<v.low||v.close<v.low||v.open>v.high||v.close>v.high||v.volume<0)return unavailable("ongeldige 5m-candle");
            if(i>0&&v.time-b.get(i-1).time!=BAR)return unavailable("onderbreking in 5m-candles");}
        double c=b.get(n-1).close,m5=change(b,1),m15=change(b,3),m60=change(b,12),m240=change(b,48),gain=0,loss=0,tr=0;
        for(int i=n-14;i<n;i++){Bar v=b.get(i);double prev=b.get(i-1).close,d=v.close-prev;gain+=Math.max(d,0);loss+=Math.max(-d,0);tr+=Math.max(v.high-v.low,Math.max(Math.abs(v.high-prev),Math.abs(v.low-prev)));}
        double rsi=loss==0?(gain==0?50:100):100-100/(1+gain/loss),macd=ema(b,12)-ema(b,26),atr=tr/14/c;
        double h=high(b,n-25,n-1),l=low(b,n-25,n-1),fib=h==l?0:(h-c)/(h-l);
        double pole=b.get(n-6).close/b.get(n-12).close-1;
        double flagHigh=high(b,n-6,n-1),flagLow=low(b,n-6,n-1);
        boolean bullflag=pole>.018&&flagLow>b.get(n-12).close&&flagHigh/flagLow-1<Math.abs(pole)*.85&&c>flagHigh;
        boolean bearflag=pole<-.018&&flagHigh<b.get(n-12).close&&flagHigh/flagLow-1<Math.abs(pole)*.85&&c<flagLow;
        double left=high(b,n-25,n-17),head=high(b,n-17,n-9),right=high(b,n-9,n-2),neck=Math.min(low(b,n-20,n-13),low(b,n-13,n-5));
        boolean hs=head>Math.max(left,right)*1.01&&Math.abs(left/right-1)<.025&&c<neck;
        double base=low(b,n-25,n-3),range=high(b,n-25,n-3);
        boolean spring=range/base-1<.10&&b.get(n-2).low<base*.998&&c>base&&m5>0&&volume(b,n-2,n)>volume(b,n-25,n-3)*1.2;
        boolean upthrust=range/base-1<.10&&b.get(n-2).high>range*1.002&&c<range&&m5<0&&volume(b,n-2,n)>volume(b,n-25,n-3)*1.2;
        String pat=hs?"H&S neerwaarts":bearflag?"Bearflag":upthrust?"Wyckoff upthrust":bullflag?"Bullflag":spring?"Wyckoff spring":fib>=.382&&fib<=.618?"Fibonacci retracement":"Trend";
        boolean stretched=rsi>78||m5>Math.max(.025,3*atr)||m15>Math.max(.06,5*atr);
        boolean trend=m15>0&&m60>0&&m240>0&&c>ema(b,20)&&macd>0;
        boolean ok=!hs&&!bearflag&&!upthrust&&!stretched&&(trend||(spring&&m60>0&&m240>0));
        String reason=hs||bearflag||upthrust?"Bearish patroon":stretched?"Anti-FOMO: oververhit":ok?"Opwaartse bevestiging":"Geen bevestiging op meerdere termijnen";
        return new Signal(true,ok,pat,reason,m5,m15,m60,m240,rsi,fib,macd,atr);
    }
}
