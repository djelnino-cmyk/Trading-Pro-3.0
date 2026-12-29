package nl.bitvavotradingpro.paper;

import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class LiveSignature {
    static String sign(String secret,long timestamp,String method,String path,String body)throws Exception{
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        byte[] sig=mac.doFinal((timestamp+method+path+body).getBytes(StandardCharsets.UTF_8));
        StringBuilder out=new StringBuilder();for(byte b:sig){int n=b&255;out.append(Character.forDigit(n>>>4,16)).append(Character.forDigit(n&15,16));}
        return out.toString();
    }
}
