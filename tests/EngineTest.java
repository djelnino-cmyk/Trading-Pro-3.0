package nl.bitvavotradingpro.paper;

import java.util.*;
import java.time.*;

public class EngineTest {
    static int checks=0;
    static final long T=Instant.parse("2026-12-28T10:00:00Z").toEpochMilli();
    static void check(boolean yes,String description){if(!yes)throw new AssertionError(description);checks++;System.out.println("PASS "+description);}
    static Engine.Quote q(String s,double price,double volume,double bidSize,double askSize,long t){
        return new Engine.Quote(s,price*.999,price*1.001,bidSize,askSize,volume,price*.97,5,100000,t);
    }
    static List<Engine.Quote> quotes(int count,double price,long t){
        List<Engine.Quote> qs=new ArrayList<>();for(int i=0;i<count;i++)qs.add(q("COIN"+i+"-EUR",price,1_000_000,1000,1000,t));return qs;
    }
    static void warm(Engine e,int n){for(int i=0;i<7;i++)e.step(quotes(n,10*(1+.002*i),T+i*30_000),T+i*30_000);}
    public static void main(String[] args)throws Exception{
        Engine e=new Engine();
        check(e.cash==1000 && e.equity()==1000,"starts with €1000 cash");
        e.step(quotes(5,10,T-600_000),T);
        check(e.positions.isEmpty()&&e.lastUpdate==0,"rejects stale market prices");
        warm(e,30);
        check(!e.positions.isEmpty(),"momentum triggers simulated buys after warm-up");
        check(e.positions.size()<=15,"position-count cap");
        check(e.invested()<=e.equity()*.80+0.001,"80% invested cap after entry");
        check(e.cash>=0,"never borrows cash");
        boolean limits=true;for(Engine.Position p:e.positions.values()){
            double loss=p.cost-p.qty*p.stop*(1-Engine.SLIP)*(1-Engine.FEE);
            limits &= p.cost<=100.001 && loss<=10.001;
        }
        check(limits,"planned risk and per-coin cost caps");
        double initial=e.equity(); e.step(quotes(30,8,T+210_000),T+210_000);
        check(e.halted,"5% marked day-loss latch");
        check(e.positions.isEmpty(),"daily stop closes positions when bid depth allows");
        check(e.equity()<initial,"realized loss is reflected");
        for(int i=0;i<10;i++)e.step(quotes(30,9+i*.1,T+240_000+i*30_000),T+240_000+i*30_000);
        check(e.positions.isEmpty(),"daily stop prevents reopening");
        Engine a=new Engine();warm(a,1);Engine.Position p=a.positions.values().iterator().next();
        a.step(Collections.singletonList(q(p.market,p.stop*.98,1_000_000,p.qty/2,1000,T+210_000)),T+210_000);
        check(a.positions.size()==1 && a.positions.values().iterator().next().exitReason.equals("Stop-loss"),"partial exit remains pending with limited bid depth");
        a.step(Collections.singletonList(q(p.market,p.entry,1_000_000,1000,1000,T+240_000)),T+240_000);
        check(a.positions.isEmpty(),"pending exit completes even when price recovers");
        check(a.cooldowns.containsKey(p.market),"cooldown after exit");
        Engine b=new Engine();warm(b,1);int trades=b.trades;double cash=b.cash;
        b.step(quotes(1,1,T-120_001),T+300_000);
        check(b.trades==trades && cash==b.cash,"stale data never executes orders");
        Engine c=new Engine();
        for(int i=0;i<7;i++)c.step(Collections.singletonList(q("MEME-EUR",10+i*.1,100,1000,1000,T+i*30_000)),T+i*30_000);
        check(c.positions.isEmpty(),"low-liquidity filter");
        Engine d=new Engine();
        for(int i=0;i<7;i++)d.step(Collections.singletonList(q("MEME-EUR",10+i*.1,1000000,1000,.01,T+i*30_000)),T+i*30_000);
        check(d.positions.isEmpty(),"rejects fills below exchange minimum quote amount");
        // This test uses the same service-session wrapper as the Android service.
        final int[] loads={0},saves={0};
        ScanSession scan=new ScanSession(new ScanSession.Repository(){
            public Engine load(){loads[0]++;return new Engine();}
            public void save(Engine x){saves[0]++;}
        });
        Engine sessionEngine=null;
        for(int i=0;i<7;i++)sessionEngine=scan.process(quotes(4,10+i*.025,T+i*30_000),T+i*30_000);
        check(loads[0]==1&&saves[0]==7,"service loads once and saves every scan");
        check(sessionEngine.sampleMax>=6&&!sessionEngine.positions.isEmpty(),"regression: seven service scans advance warmup and invest");
        check(sessionEngine.cash<1000&&sessionEngine.signals>0,"cash decreases and signal diagnostics work");
        for(int lev:Engine.LEVERAGES){
            Engine m=new Engine();m.leverage=lev;warm(m,1);
            check(!m.positions.isEmpty(),"long entry works at "+lev+"x");
            Engine.Position lp=m.positions.values().iterator().next();
            check(lp.leverage==lev&&Math.abs(lp.qty*lp.entry/lp.margin-lev)<1e-8,"margin ratio at "+lev+"x");
            check(m.cash>=0&&lp.cost<=100.01,"cash and per-position collateral caps "+lev+"x");
        }
        Engine z=new Engine();z.leverage=5;warm(z,1);
        Engine.Position l=z.positions.values().iterator().next();
        double v=l.value();l.quoteAt=l.opened+3_600_000;
        check(l.financing()>0&&l.value()<v,"leveraged borrowing accrues and lowers position value");
        check(l.liquidationPrice()<l.stop,"long liquidation threshold below stop");
        z.step(Collections.singletonList(q(l.market,l.entry*.60,1_000_000,1000,1000,T+210_000)),T+210_000);
        check(z.positions.isEmpty()&&z.cash>=0,"gap liquidates isolated margin without negative cash");
        check(z.events.stream().anyMatch(x->x.side.equals("LIQUIDATIE")),"liquidation logged");
        Engine sh=new Engine();sh.leverage=3;
        for(int i=0;i<7;i++){
            double mid=10*(1-.002*i);long t=T+i*30_000;
            sh.step(Collections.singletonList(new Engine.Quote("SHORT-EUR",mid*.999,mid*1.001,1000,1000,1e6,10.5,5,100000,t)),t);
        }
        check(!sh.positions.isEmpty()&&sh.positions.values().iterator().next().shortSide,"negative momentum opens short in paper margin mode");
        Engine.Position sp=sh.positions.values().iterator().next();double prev=sp.value();
        long t=T+210_000;double mid=sp.entry*.99;
        sh.step(Collections.singletonList(new Engine.Quote(sp.market,mid*.999,mid*1.001,1000,1000,1e6,10.5,5,100000,t)),t);
        check(sh.positions.get(sp.market)!=null&&sp.value()>prev,"short gains when price falls");
        check(sp.liquidationPrice()>sp.stop,"short liquidation threshold above stop");
        sh.step(Collections.singletonList(q(sp.market,sp.entry*1.5,1e6,1000,1000,T+240_000)),T+240_000);
        check(sh.positions.isEmpty()&&sh.events.stream().anyMatch(x->x.side.equals("LIQUIDATIE")),"short liquidation on adverse gap");
        Engine conservative=new Engine();conservative.settings=TradingSettings.preset(0);
        Engine ultra=new Engine();ultra.settings=TradingSettings.preset(3);
        for(int i=0;i<6;i++){
            long now=T+i*30_000;double price=10*(1+.001*i);
            conservative.step(quotes(20,price,now),now);ultra.step(quotes(20,price,now),now);
        }
        check(conservative.positions.isEmpty()&&!ultra.positions.isEmpty(),"momentum preset changes actual trade decisions");
        Engine custom=new Engine();custom.settings=new TradingSettings("Custom",2,.2,1,20,5,.3,100000,.5,1);
        warm(custom,20);
        check(custom.positions.size()==2,"custom position cap enforced");
        check(custom.committed()<=custom.equity()*.20+.01,"custom allocation cap enforced");
        Engine.Position pos=custom.positions.values().iterator().next();
        check(pos.cost<=custom.equity()*.05+.1,"custom individual allocation cap enforced");
        check(pos.cost-pos.qty*pos.stop*(1-Engine.SLIP)*(1-Engine.FEE)<=2.001,"custom stop risk applied");
        custom.step(quotes(20,4,T+210_000),T+210_000);
        check(custom.halted&&custom.positions.isEmpty(),"custom day loss threshold closes simulated positions");
        check(custom.cooldowns.get(pos.market)==T+270_000,"custom cooldown applied");
        boolean rejected=false;try{new TradingSettings("Custom",16,1,5,80,10,.4,100000,.5,2);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"out-of-bounds settings rejected");
        System.out.println("ALL "+checks+" CHECKS PASSED");
    }
}
