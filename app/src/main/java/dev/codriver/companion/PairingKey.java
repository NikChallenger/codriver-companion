package dev.codriver.companion;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Locale;
import javax.crypto.KeyAgreement;

final class PairingKey {
    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "codriver-local-pairing-ecdh-v2";
    private static final byte[] INFO = "codriver-companion/signin/v2".getBytes(StandardCharsets.UTF_8);

    private PairingKey() { }

    private static KeyStore open() throws Exception {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        return store;
    }

    static synchronized byte[] publicKey() throws Exception {
        KeyStore store = open();
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE);
            generator.initialize(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_AGREE_KEY)
                    .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                    .build());
            generator.generateKeyPair();
            store = open();
        }
        return store.getCertificate(ALIAS).getPublicKey().getEncoded();
    }

    static byte[] openAttempt(String id, String vault, String enc, String sealed) throws Exception {
        // A 65-byte point and 186-byte plaintext plus the 16-byte GCM tag.
        if (enc.length() != 87 || sealed.length() != 270) {
            throw new GeneralSecurityException("Invalid HPKE envelope");
        }
        KeyStore store = open();
        PrivateKey key = (PrivateKey) store.getKey(ALIAS, null);
        if (key == null) throw new GeneralSecurityException("Pairing unavailable");
        ECPublicKey publicKey = (ECPublicKey) store.getCertificate(ALIAS).getPublicKey();
        return HpkeP256.open(KeyAgreement.getInstance("ECDH", STORE), key, publicKey, ProtocolV2.decode(enc),
                INFO, ProtocolV2.launchAad(id, vault), ProtocolV2.decode(sealed));
    }

    static String fingerprint(byte[] key) throws GeneralSecurityException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(key);
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < 12; index++) {
            if (index != 0 && index % 2 == 0) text.append(' ');
            text.append(String.format(Locale.ROOT, "%02X", digest[index] & 255));
        }
        return text.toString();
    }
}
