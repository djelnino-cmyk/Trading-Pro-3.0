package nl.bitvavotradingpro.paper;

/** Immutable strategy configuration, shared by independent paper and live-spot services. */
public final class TradingSettings {
    public static final String[] PROFILES={"Conservative","Balanced","Aggressive","Ultra Aggressive","Custom"};
    public final String profile;
    public final int maxPositions, cooldownMinutes;
    public final double riskPct, dayLossPct, totalPct, coinPct, momentumPct, minimumVolume, spreadPct;
    public TradingSettings(String profile,int maxPositions,double riskPct,double dayLossPct,double totalPct,double coinPct,
            double momentumPct,double minimumVolume,double spreadPct,int cooldownMinutes){
        this(profile,maxPositions,riskPct,dayLossPct,totalPct,coinPct,momentumPct,minimumVolume,spreadPct,cooldownMinutes,false);
    }
    TradingSettings(String profile,int maxPositions,double riskPct,double dayLossPct,double totalPct,double coinPct,
            double momentumPct,double minimumVolume,double spreadPct,int cooldownMinutes,boolean live){
        boolean known=false;for(String p:PROFILES)if(p.equals(profile))known=true;
        if(!known||maxPositions<1||maxPositions>15||!range(riskPct,.1,1)||!range(dayLossPct,.5,5)
            ||!range(totalPct,1,live?100:80)||!range(coinPct,1,live?40:10)||coinPct>totalPct||!range(momentumPct,.2,3)
            ||!range(minimumVolume,100000,1000000000)||!range(spreadPct,.05,.5)||cooldownMinutes<1||cooldownMinutes>60)
            throw new IllegalArgumentException("Controleer de toegestane grenzen");
        this.profile=profile;this.maxPositions=maxPositions;this.riskPct=riskPct;this.dayLossPct=dayLossPct;
        this.totalPct=totalPct;this.coinPct=coinPct;this.momentumPct=momentumPct;this.minimumVolume=minimumVolume;
        this.spreadPct=spreadPct;this.cooldownMinutes=cooldownMinutes;
    }
    private static boolean range(double n,double lo,double hi){return Double.isFinite(n)&&n>=lo&&n<=hi;}
    public static TradingSettings preset(int index){
        switch(index){
            case 0:return new TradingSettings(PROFILES[0],4,.25,1,30,7.5,1.2,1000000,.2,15);
            case 1:return new TradingSettings(PROFILES[1],8,.5,2,50,8,.9,250000,.35,10);
            case 2:return new TradingSettings(PROFILES[2],15,1,5,80,10,.6,100000,.5,5);
            case 3:return new TradingSettings(PROFILES[3],15,1,5,80,10,.4,100000,.5,2);
            default:throw new IllegalArgumentException("Kies een geldig profiel");
        }
    }
    static TradingSettings livePreset(int index){
        TradingSettings s=preset(index);
        return index<2?s:new TradingSettings(s.profile,s.maxPositions,s.riskPct,s.dayLossPct,s.totalPct,25,
            s.momentumPct,s.minimumVolume,s.spreadPct,s.cooldownMinutes,true);
    }
    public static TradingSettings defaults(){return preset(2);}
    public double risk(){return riskPct/100;} public double dayLoss(){return dayLossPct/100;}
    public double total(){return totalPct/100;} public double coin(){return coinPct/100;}
    public double momentum(){return momentumPct/100;} public double spread(){return spreadPct/100;}
    public long cooldownMillis(){return cooldownMinutes*60_000L;}
    public boolean sameValues(TradingSettings s){
        return maxPositions==s.maxPositions&&riskPct==s.riskPct&&dayLossPct==s.dayLossPct&&totalPct==s.totalPct
            &&coinPct==s.coinPct&&momentumPct==s.momentumPct&&minimumVolume==s.minimumVolume&&spreadPct==s.spreadPct&&cooldownMinutes==s.cooldownMinutes;
    }
}
