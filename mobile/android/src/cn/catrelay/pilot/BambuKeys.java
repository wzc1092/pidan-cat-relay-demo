package cn.catrelay.pilot;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Published deterministic Bambu Research Group key derivation (NFC Card Lab reference).
 * HKDF-SHA256 over the 4-byte UID; no key search, no brute force, no private NFC commands.
 * Keys live in RAM only and are cleared after each operation.
 */
final class BambuKeys {
    private static final byte[] SALT = {
        (byte) 0x9a, (byte) 0x75, (byte) 0x9c, (byte) 0xf2,
        (byte) 0xc4, (byte) 0xf7, (byte) 0xca, (byte) 0xff,
        0x22, 0x2c, (byte) 0xb9, 0x76, (byte) 0x9b, 0x41, (byte) 0xbc, (byte) 0x96
    };

    private BambuKeys() {}

    /** HMAC-SHA256, returning a fresh array each call. */
    static byte[] hmac(byte[] key, byte[] message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(message);
        } catch (java.security.NoSuchAlgorithmException | java.security.InvalidKeyException e) {
            throw new AssertionError(e);
        }
    }

    /** 16 six-byte keys for one key kind (A or B), ordered by sector. */
    static byte[][] derive(byte[] uid, boolean kindA) {
        if (uid == null || uid.length != 4) return null;
        byte[] info = ("RFID-" + (kindA ? "A" : "B") + "\0").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        // HKDF-SHA256 exactly as the reference: PRK = HMAC(salt, uid), then expand with info.
        byte[] prk = hmac(SALT, uid);
        byte[] output = new byte[96];
        byte[] previous = new byte[0];
        int offset = 0;
        byte counter = 1;
        try {
            while (offset < output.length) {
                byte[] block = new byte[previous.length + info.length + 1];
                System.arraycopy(previous, 0, block, 0, previous.length);
                System.arraycopy(info, 0, block, previous.length, info.length);
                block[block.length - 1] = counter;
                byte[] next = hmac(prk, block);
                int size = Math.min(next.length, output.length - offset);
                System.arraycopy(next, 0, output, offset, size);
                offset += size;
                previous = next;
                counter++;
            }
        } finally {
            java.util.Arrays.fill(prk, (byte) 0);
            java.util.Arrays.fill(previous, (byte) 0);
        }
        byte[][] keys = new byte[16][];
        for (int i = 0; i < 16; i++) keys[i] = java.util.Arrays.copyOfRange(output, i * 6, i * 6 + 6);
        java.util.Arrays.fill(output, (byte) 0);
        return keys;
    }

}
