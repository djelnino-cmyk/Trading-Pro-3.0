package nl.bitvavotradingpro.paper;

/** Session-scoped entry permission. A fault or manual stop cancels every outstanding resume request.
 * Only explicit user confirmation followed by a NEW successful preflight may re-arm entries. */
final class EntryGate {
    private boolean armed, requested;
    private long generation, lastFaultAt;
    private String reason="Live niet gestart", lastFault="";
    synchronized void start(boolean allow,String why){generation++;requested=false;armed=allow;reason=why;}
    synchronized boolean allowed(){return armed;}
    synchronized boolean waiting(){return requested;}
    synchronized String reason(){return reason;}
    synchronized String lastFault(){return lastFault;}
    synchronized long lastFaultAt(){return lastFaultAt;}
    synchronized void restoreFault(String why,long at){if(why!=null&&at>lastFaultAt){lastFault=why;lastFaultAt=at;}}
    synchronized void pause(String why){generation++;armed=false;requested=false;reason=why;}
    synchronized void fault(String why){lastFault=why;lastFaultAt=System.currentTimeMillis();pause(why);}
    synchronized boolean request(){
        if(armed||requested)return false;
        generation++;requested=true;reason="Hervatting aangevraagd • wacht op verse veiligheidscontrole";return true;
    }
    synchronized long token(){return requested?generation:-1;}
    synchronized boolean complete(long token,boolean safe,String why){
        if(!requested||token<0||token!=generation)return false;
        requested=false;armed=safe;reason=safe?"Veiligheidscontrole geslaagd • aankopen toegestaan vanaf volgende scan":why;
        return armed;
    }
}
