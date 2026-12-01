package ai.omiro.openpocket;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.spec.MGF1ParameterSpec;
import java.util.Arrays;
import java.util.Date;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

final class HermesPairing {
    private static final String ALIAS="openpocket-hermes-setup";
    record Route(String url,String secret) {}

    static String request() throws Exception {
        KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
        generator.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(3072).setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setKeyValidityEnd(new Date(System.currentTimeMillis()+30*60_000)).build());
        String key=Base64.encodeToString(generator.generateKeyPair().getPublic().getEncoded(),Base64.NO_WRAP);
        return "Connect this phone to my usual note-taking workflow with your Open Pocket skill. "
            +"Use its pair_phone.py helper with your phone-reachable HTTPS webhook base and this public device key. "
            +"Reply with the encrypted OP1 setup code only. My device key is "+key;
    }

    static Route open(String reply) throws Exception {
        String[] parts=reply.trim().split("\\.",-1);
        if(reply.length()>8192 || parts.length!=3 || !parts[0].equals("OP1")) throw new IllegalArgumentException();
        byte[] address=Base64.decode(parts[1],Base64.URL_SAFE);
        String url=AgentApi.validUrl(new String(address,StandardCharsets.UTF_8));
        if(!url.startsWith("https://")) throw new IllegalArgumentException();
        KeyStore keys=KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        Cipher cipher=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        cipher.init(Cipher.DECRYPT_MODE,keys.getKey(ALIAS,null),new OAEPParameterSpec(
            "SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT));
        byte[] plain=cipher.doFinal(Base64.decode(parts[2],Base64.URL_SAFE));
        if(plain.length<=32 || !MessageDigest.isEqual(Arrays.copyOf(plain,32),
                MessageDigest.getInstance("SHA-256").digest(address))) throw new IllegalArgumentException();
        return new Route(url,new String(plain,32,plain.length-32,StandardCharsets.UTF_8));
    }
}
