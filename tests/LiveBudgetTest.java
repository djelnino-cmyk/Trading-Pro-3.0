package nl.bitvavotradingpro.paper;
import java.math.BigDecimal;
import java.util.UUID;

public final class LiveBudgetTest {
    private static int checks;
    private static BigDecimal d(String x){return new BigDecimal(x);}
    private static void check(boolean b,String name){if(!b)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    private static void rejects(Runnable r,String name){boolean no=false;try{r.run();}catch(IllegalArgumentException|IllegalStateException e){no=true;}check(no,name);}
    private static LiveCore.State original(){LiveCore.State s=new LiveCore.State("account",d("1000"),d("100"));s.cash=d("1025");s.realized=d("25");s.dayStart=d("1010");s.day="2026-12-28";s.lastUpdate=1000;s.events.add("confirmed trade");s.cooldowns.put("BTC-EUR",1500L);return s;}
    public static void main(String[] args){
        LiveCore.State old=original(),up=old.adjustedBudget(d("1500"),d("200"),d("1550"));
        check(up.budget.compareTo(d("1500"))==0&&up.maxOrder.compareTo(d("200"))==0,"increase sets explicit allocation and maximum order");
        check(up.cash.compareTo(d("1525"))==0&&up.equity().subtract(up.budget).compareTo(old.equity().subtract(old.budget))==0,"additional cash is not misclassified as profit");
        check(up.dayStart.compareTo(d("1510"))==0&&up.equity().subtract(up.dayStart).compareTo(old.equity().subtract(old.dayStart))==0,"day-start baseline adjusts exactly with allocation");
        check(up.realized.compareTo(old.realized)==0&&up.events.contains("confirmed trade")&&up.cooldowns.equals(old.cooldowns)&&up.day.equals(old.day)&&up.account.equals(old.account)&&up.lastUpdate==old.lastUpdate,"existing account, realized results, journal and cooldowns retained");
        check(up.events.get(0).contains("geen trade")&&old.budget.compareTo(d("1000"))==0&&old.cash.compareTo(d("1025"))==0,"allocation logged separately; original state not mutated");
        LiveCore.State down=old.adjustedBudget(d("500"),d("50"),d("1025"));check(down.cash.compareTo(d("525"))==0&&down.equity().subtract(down.budget).compareTo(d("25"))==0,"decrease releases budget without rewriting P&L");
        LiveCore.State cap=old.adjustedBudget(d("1000"),d("30"),d("1025"));check(cap.cash.compareTo(old.cash)==0&&cap.dayStart.compareTo(old.dayStart)==0,"maximum-order-only change does not move cash");
        rejects(()->old.adjustedBudget(d("1500"),d("200"),d("1524.99")),"insufficient available EUR rejected");
        rejects(()->old.adjustedBudget(d("500"),d("50"),d("900")),"existing ledger discrepancy cannot be hidden by lowering allocation");
        rejects(()->old.adjustedBudget(d("100"),d("101"),d("1025")),"order cap above budget rejected");
        rejects(()->old.adjustedBudget(d("0"),d("1"),d("1025")),"zero budget rejected");
        rejects(()->old.adjustedBudget(d("1000.001"),d("50"),d("2000")),"sub-cent allocations rejected");
        rejects(()->old.adjustedBudget(d("1E+30"),d("50"),d("2000")),"exponent input rejected");
        LiveCore.State halted=original();halted.halted=true;check(halted.adjustedBudget(d("1200"),d("100"),d("2000")).halted,"daily halt cannot be cleared with a budget change");
        LiveCore.State blocked=original();blocked.blocked=true;rejects(()->blocked.adjustedBudget(d("1200"),d("50"),d("2000")),"blocked journal cannot be changed");
        LiveCore.State pending=original();pending.pending=new LiveCore.Order(UUID.randomUUID().toString(),"BTC-EUR",true,d("1"),d("10"),.03,"test",1000);rejects(()->pending.adjustedBudget(d("1200"),d("50"),d("2000")),"pending order blocks allocation change");
        LiveCore.State open=original();open.positions.put("BTC-EUR",new LiveCore.Position("BTC-EUR",d("1"),d("100"),d("100"),d("95"),d("110"),d("100"),d("100")));rejects(()->open.adjustedBudget(d("1200"),d("50"),d("2000")),"open bot position blocks allocation change");
        LiveCore.State lost=original();lost.cash=d("100");lost.realized=d("-900");rejects(()->lost.adjustedBudget(d("500"),d("50"),d("2000")),"allocation decrease cannot create negative bot cash");
        System.out.println("ALL "+checks+" BUDGET CHECKS PASSED");
    }
}
