package nl.bitvavotradingpro.paper;

import java.util.Arrays;

public final class DepthTest extends ProfitReplay {
    static Result thin(boolean reversal)throws Exception{
        LiveCore.State s=new LiveCore.State("offline",d(800),d(150));
        PaperBroker b=new PaperBroker(s);
        LiveCore c=new LiveCore(s,b,x->{},TradingSettings.livePreset(2),(m,n)->trend(m,true));
        for(int i=0;i<25;i++){
            long n=EngineTest.T+30000L*i;
            double price=i<12?10+i*.025:reversal?9.5:i<20?11.5:10.9;
            Engine.Quote alt=new Engine.Quote("BBB-EUR",price*.999,price*1.001,i<12?1:10000,10000,1e6,9,5,100000,n);
            c.step(Arrays.asList(alt,AdaptiveTest.q("BTC-EUR",100,n,0)),n,()->true,()->true);
        }
        return new Result(s,b);
    }
    public static void main(String[] args)throws Exception{
        Result up=thin(false),down=thin(true);
        up.print("thin bid then rally");down.print("thin bid then reversal");
        if(args.length>0)return;
        check(up.b.buys==0&&up.state.cash.compareTo(d(800))==0,"thin bid skips rally");
        check(down.b.buys==0&&down.state.cash.compareTo(d(800))==0,"thin bid skips reversal");
        System.out.println("ALL "+checks+" DEPTH CHECKS PASSED");
    }
}
