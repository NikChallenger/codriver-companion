package dev.codriver.companion;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** RFC 9180 single-shot Base receiver with P-256, HKDF-SHA256, and AES-128-GCM. */
final class HpkeP256 {
    private static final int COORDINATE_BYTES = 32;
    private static final byte[] EMPTY = new byte[0];
    private static final byte[] VERSION = ascii("HPKE-v1");
    private static final byte[] KEM_SUITE = join(ascii("KEM"), new byte[] {0, 0x10});
    private static final byte[] SUITE = join(ascii("HPKE"), new byte[] {0, 0x10, 0, 1, 0, 1});

    private HpkeP256() { }

    static byte[] open(KeyAgreement agreement, PrivateKey privateKey, ECPublicKey publicKey,
                       byte[] enc, byte[] info, byte[] aad, byte[] ciphertext) throws GeneralSecurityException {
        agreement.init(privateKey);
        agreement.doPhase(decodePeer(enc, publicKey), true);
        byte[] dh = agreement.generateSecret();
        byte[] kemPrk = null;
        byte[] shared = null;
        byte[] scheduleSecret = null;
        byte[] key = null;
        try {
            if (dh.length != COORDINATE_BYTES) throw new GeneralSecurityException("Unexpected P-256 secret length");
            kemPrk = extract(EMPTY, KEM_SUITE, "eae_prk", dh);
            shared = expand(kemPrk, KEM_SUITE, "shared_secret", join(enc, encodePoint(publicKey.getW())), 32);
            byte[] context = join(new byte[] {0}, extract(EMPTY, SUITE, "psk_id_hash", EMPTY),
                    extract(EMPTY, SUITE, "info_hash", info));
            scheduleSecret = extract(shared, SUITE, "secret", EMPTY);
            key = expand(scheduleSecret, SUITE, "key", context, 16);
            byte[] nonce = expand(scheduleSecret, SUITE, "base_nonce", context, 12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(ciphertext);
        } finally {
            erase(dh);
            erase(kemPrk);
            erase(shared);
            erase(scheduleSecret);
            erase(key);
        }
    }

    private static ECPublicKey decodePeer(byte[] enc, ECPublicKey recipient) throws GeneralSecurityException {
        if (enc.length != 65 || enc[0] != 4) throw new GeneralSecurityException("Invalid HPKE point encoding");
        BigInteger x = new BigInteger(1, enc, 1, COORDINATE_BYTES);
        BigInteger y = new BigInteger(1, enc, 33, COORDINATE_BYTES);
        var params = recipient.getParams();
        var curve = params.getCurve();
        BigInteger p = ((ECFieldFp) curve.getField()).getP();
        if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0 ||
                !y.multiply(y).mod(p).equals(x.pow(3).add(curve.getA().multiply(x)).add(curve.getB()).mod(p))) {
            throw new GeneralSecurityException("HPKE point is outside P-256");
        }
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), params));
    }

    private static byte[] encodePoint(ECPoint point) {
        byte[] result = new byte[65];
        result[0] = 4;
        writeCoordinate(point.getAffineX(), result, 1);
        writeCoordinate(point.getAffineY(), result, 33);
        return result;
    }

    private static void writeCoordinate(BigInteger coordinate, byte[] destination, int offset) {
        byte[] bytes = coordinate.toByteArray();
        int length = Math.min(bytes.length, COORDINATE_BYTES);
        System.arraycopy(bytes, bytes.length - length, destination, offset + COORDINATE_BYTES - length, length);
    }

    private static byte[] extract(byte[] salt, byte[] suite, String label, byte[] ikm) throws GeneralSecurityException {
        Mac mac = hmac(salt.length == 0 ? new byte[32] : salt);
        mac.update(VERSION);
        mac.update(suite);
        mac.update(ascii(label));
        return mac.doFinal(ikm);
    }

    private static byte[] expand(byte[] prk, byte[] suite, String label, byte[] info, int length)
            throws GeneralSecurityException {
        // Every expansion in this fixed suite fits within the first HKDF block.
        Mac mac = hmac(prk);
        mac.update(new byte[] {0, (byte) length});
        mac.update(VERSION);
        mac.update(suite);
        mac.update(ascii(label));
        mac.update(info);
        byte[] block = mac.doFinal(new byte[] {1});
        try {
            return Arrays.copyOf(block, length);
        } finally {
            erase(block);
        }
    }

    private static Mac hmac(byte[] key) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac;
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] join(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) length += part.length;
        ByteBuffer result = ByteBuffer.allocate(length);
        for (byte[] part : parts) result.put(part);
        return result.array();
    }

    private static void erase(byte[] value) {
        if (value != null) Arrays.fill(value, (byte) 0);
    }
}
