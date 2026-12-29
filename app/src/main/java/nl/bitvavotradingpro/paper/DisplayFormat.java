package nl.bitvavotradingpro.paper;

import java.math.*;
import java.util.regex.*;

/** Display only; never used for order sizes, journal values, or stops. */
final class DisplayFormat {
    static String number(BigDecimal v){
        int scale=Math.max(0,Math.min(18,6-v.precision()+v.scale()));
        BigDecimal rounded=v.setScale(scale,RoundingMode.HALF_UP).stripTrailingZeros();
        if(v.signum()!=0&&rounded.signum()==0)return v.round(new MathContext(3)).toString().replace('.',',');
        return rounded.toPlainString().replace('.',',');
    }
    static String event(String s){
        Matcher m=Pattern.compile("(-?\\d+(?:\\.\\d+)?)(?= EUR)|(?<=resultaat )(-?\\d+(?:\\.\\d+)?)").matcher(s);
        StringBuffer b=new StringBuffer();
        while(m.find())m.appendReplacement(b,Matcher.quoteReplacement(new BigDecimal(m.group()).setScale(2,RoundingMode.HALF_UP).toPlainString().replace('.',',')));
        return m.appendTail(b).toString();
    }
}
