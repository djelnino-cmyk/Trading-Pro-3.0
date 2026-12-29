package nl.bitvavotradingpro.paper;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.math.BigDecimal;

/** Separate instrumentation APK, for a clean, offline emulator only. Never starts a bot. */
public final class UpgradeProbe extends Instrumentation {
    private String expected;
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        expected = args.getString("expected");
        start();
    }
    private static BigDecimal value(int i) { return BigDecimal.valueOf(i); }
    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    private static void readText(View view, StringBuilder out) {
        if (view.getVisibility()!=View.VISIBLE) return;
        if (view instanceof TextView) out.append(((TextView)view).getText()).append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for (int i=0;i<group.getChildCount();i++) readText(group.getChildAt(i),out);
        }
    }
    private void screen(Class<?> activity, String... labels) {
        Activity a=startActivitySync(new Intent(getTargetContext(),activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();
        StringBuilder text=new StringBuilder();
        runOnMainSync(()->readText(a.getWindow().getDecorView(),text));
        for (String label: labels) require(text.indexOf(label)>=0,"Missing UI: "+label);
        runOnMainSync(a::finish);
        waitForIdleSync();
    }
    private void test() throws Exception {
        Context c=getTargetContext();
        require(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish"),"Requires emulator");
        String v=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;
        boolean base="0.17".equals(expected);
        require((base ? "0.17-net-profit-candidate" : "0.18").equals(v),"Wrong app version");
        require(!LiveService.running&&!BotService.running,"Unexpected active service");
        if (base) {
            require(LiveStore.load(c)==null && Store.prefs(c).getAll().isEmpty(),"Requires clean install");
            LiveCore.State seed=new LiveCore.State("offline-emulator",value(500),value(50));
            seed.cash=value(457);
            seed.halted=true;
            seed.positions.put("EXAMPLE-EUR",new LiveCore.Position("EXAMPLE-EUR",value(4),value(40),value(10),value(9),value(11),value(10),value(10)));
            LiveCore.Position dust=new LiveCore.Position("TINY-EUR",value(1),value(3),value(3),value(2),value(4),value(3),value(1));
            dust.dust=true;
            dust.exit="Stop-loss";
            seed.positions.put(dust.market,dust);
            seed.event("Offline upgrade fixture");
            LiveStore.save(c,seed);
            require(Store.saveLiveDraft(c,TradingSettings.livePreset(0)),"Settings write");
        } else {
            require("0.18".equals(expected),"Unexpected version");
        }
        LiveCore.State s=LiveStore.load(c);
        require(s!=null&&"offline-emulator".equals(s.account)&&s.halted&&s.pending==null,"Journal safety");
        require(s.cash.equals(value(457))&&s.budget.equals(value(500))&&s.maxOrder.equals(value(50)),"Budget or limits");
        require(s.positions.size()==2&&s.positions.get("TINY-EUR").dust,"Rest position");
        LiveCore.Position p=s.positions.get("EXAMPLE-EUR");
        require(p.qty.equals(value(4))&&p.stop.equals(value(9))&&p.target.equals(value(11)),"Position or stop changed");
        require(Store.loadLiveDraft(c).sameValues(TradingSettings.livePreset(0)),"Risk settings");
        screen(MainActivity.class,"PAPER TRADING","Open LIVE Trading");
        screen(LiveActivity.class,"Open botposities (2)","Restposities onder marktminimum","Offline upgrade fixture","Nieuwe aankopen: uit");
        require(!LiveService.running&&!BotService.running,"No automatic start permitted");
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            test();
            result.putString("result","UPGRADE_OK_"+expected);
            finish(Activity.RESULT_OK,result);
        } catch (Throwable ex) {
            result.putString("error",android.util.Log.getStackTraceString(ex));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
