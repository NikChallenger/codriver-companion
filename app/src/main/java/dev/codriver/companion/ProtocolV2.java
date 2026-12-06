package dev.codriver.companion;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class ProtocolV2 {
    static final long ATTEMPT_MS = 120_000;
    static final String RETURN_ACTION = "obsidian://codriver-companion-return-v2";
    private static final String DOMAIN = "codriver-v2";
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]");

    private ProtocolV2() { }

    record Attempt(String id, String state, String vault, SecretKeySpec key, long expiresAtSeconds) { }

    static boolean validId(String id) {
        return TOKEN.matcher(id).matches();
    }

    static byte[] launchAad(String id, String vault) throws GeneralSecurityException {
        return (DOMAIN + "\nlaunch\n" + id + "\n" + vaultDigest(vault) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    static Attempt parseLaunch(String id, String vault, byte[] plaintext, long nowSeconds) throws GeneralSecurityException {
        if (!validId(id) || vault.isEmpty() || vault.length() > 200 ||
                vault.chars().anyMatch(Character::isISOControl)) return null;
        String[] fields = new String(plaintext, StandardCharsets.US_ASCII).split("\n", -1);
        if (fields.length != 5 || !same(id, fields[0]) || !fields[4].matches("[0-9]{10}") ||
                !TOKEN.matcher(fields[1]).matches() || !TOKEN.matcher(fields[2]).matches()) return null;
        long issuedAt = Long.parseLong(fields[4]);
        long age = nowSeconds - issuedAt;
        if (age < -5 || age >= ATTEMPT_MS / 1000) return null;
        if (!same(vaultDigest(vault), fields[3])) return null;
        byte[] secret = decode(fields[2]);
        try {
            return new Attempt(id, fields[1], vault, new SecretKeySpec(secret, "HmacSHA256"),
                    issuedAt + ATTEMPT_MS / 1000);
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    static String envelope(Attempt attempt, int port, String payload) throws GeneralSecurityException {
        return payload + "." + mac(attempt, "result", port, payload);
    }

    static String mac(Attempt attempt, String phase, int port, String payload) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(attempt.key());
        String message = DOMAIN + "\n" + phase + "\n" + attempt.id() + "\n" + port + "\n" + payload;
        return encode(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
    }

    static boolean same(String expected, String actual) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static byte[] decode(String value) {
        byte[] bytes = Base64.getUrlDecoder().decode(value);
        if (!encode(bytes).equals(value)) throw new IllegalArgumentException("Non-canonical Base64url");
        return bytes;
    }

    private static String vaultDigest(String vault) throws GeneralSecurityException {
        return encode(MessageDigest.getInstance("SHA-256").digest(vault.getBytes(StandardCharsets.UTF_8)));
    }
}
