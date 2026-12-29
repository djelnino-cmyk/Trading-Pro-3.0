package nl.bitvavotradingpro.paper;

/** Experimental automatic PAPER leverage. Never changes an open position or its risk budget. */
final class AutoLeverage {
    static final int AUTO_MAX=3;
    static final class Choice {
        final int leverage; final String reason;
        Choice(int leverage,String reason){this.leverage=leverage;this.reason=reason;}
    }
    private static Choice fallback(boolean shortSide,String reason){return new Choice(shortSide?0:1,reason);}
    private static boolean poor(TradeLearner.Stats s){return s.ready()&&s.shrunk()<0;}
    private static boolean enough(TradeLearner.Stats s){
        return s.ready()&&s.wins>=.55*s.count&&s.shrunk()>.005;
    }
    static Choice choose(Engine e,Engine.Quote q,boolean shortSide,double momentum,double distance,double consistency,String strategy){
        if(!Engine.validLeverage(e.leverage))return new Choice(0,"Ongeldige limiet");
        if(!e.autoLeverage)return new Choice(e.leverage==1&&shortSide?0:e.leverage,"Handmatig");
        if(e.leverage==1)return fallback(shortSide,"Maximaal 1×");
        if(e.dayPnl()<=-e.settings.dayLoss()/2)return fallback(shortSide,"Marge geblokkeerd door dagverlies");
        // Heuristic pilot gates. Strong spikes and noisy/wide markets do not justify more leverage.
        if(distance>.027||q.spread()>e.settings.spread()*.65||consistency<.75||momentum>.035)
            return fallback(shortSide,"Onrustige markt / spread");
        if(momentum<e.settings.momentum()*1.25)return fallback(shortSide,"Momentum te zwak voor marge");
        TradeLearner.Stats signal2=e.learner.signal(momentum,shortSide,2,strategy);
        TradeLearner.Stats coin2=e.learner.coin(q.market,shortSide,2,strategy);
        if(e.learner.adaptive&&(poor(signal2)||poor(coin2)))return fallback(shortSide,"Negatieve eerdere resultaten op 2×");
        // Controlled paper exploration at 2×; no loss-recovery multiplier.
        if(e.leverage>=3&&e.learner.adaptive&&distance<=.022&&q.spread()<=e.settings.spread()*.5&&consistency>=.85&&
            enough(signal2)&&!poor(e.learner.signal(momentum,shortSide,3,strategy))&&!poor(e.learner.coin(q.market,shortSide,3,strategy)))
            return new Choice(3,"Rustige trend + positieve vergelijkbare 2× trades");
        return new Choice(2,"Rustig momentum · max 2× zonder voldoende leerbewijs");
    }
}
