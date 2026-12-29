package nl.bitvavotradingpro.paper;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** API credentials are encrypted locally with an Android Keystore AES key. */
final class LiveVault {
    private static final String ALIAS="TradingProLiveVault";
    static final class Credentials {
        final String key,secret;final long operator;
        Credentials(String key,String secret,long operator){if(key==null||key.length()!=64||secret==null||secret.isEmpty()||operator<=0)throw new IllegalArgumentException("Invalid credentials");this.key=key;this.secret=secret;this.operator=operator;}
        String fingerprint()throws Exception{
            byte[] data=MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder s=new StringBuilder();for(byte b:data)s.append(String.format(java.util.Locale.US,"%02x",b&255));return s.toString();
        }
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("live_vault",Context.MODE_PRIVATE);}
    private static SecretKey aes(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return ((KeyStore.SecretKeyEntry)ks.getEntry(ALIAS,null)).getSecretKey();
        if(!create)throw new GeneralSecurityException("Key unavailable");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }
    static void save(Context c,Credentials v)throws Exception{
        String raw=new JSONObject().put("key",v.key).put("secret",v.secret).put("operator",v.operator).toString();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,aes(true));
        byte[] ct=cipher.doFinal(raw.getBytes(StandardCharsets.UTF_8));
        if(!prefs(c).edit().putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
            .putString("ct",Base64.encodeToString(ct,Base64.NO_WRAP)).commit())throw new IllegalStateException("Vault save failed");
    }
    static Credentials load(Context c)throws Exception{
        String iv=prefs(c).getString("iv",null),ct=prefs(c).getString("ct",null);if(iv==null||ct==null)return null;
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,aes(false),new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));
        JSONObject a=new JSONObject(new String(cipher.doFinal(Base64.decode(ct,Base64.NO_WRAP)),StandardCharsets.UTF_8));
        return new Credentials(a.getString("key"),a.getString("secret"),a.getLong("operator"));
    }
}
