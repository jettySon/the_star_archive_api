package dev.stararchive.api.application.reading;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class ReadingFingerprint {
    private static final String ALGORITHM = "HmacSHA256";
    private final SecretKeySpec key;

    ReadingFingerprint() {
        byte[] randomKey = new byte[32];
        new SecureRandom().nextBytes(randomKey);
        key = new SecretKeySpec(randomKey, ALGORITHM);
    }

    String hash(Object[]... groups) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            for (var fields : groups) {
                for (var value : fields) {
                    byte[] bytes = value == null ? new byte[0] : value.toString().getBytes(StandardCharsets.UTF_8);
                    mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
                    mac.update(bytes);
                }
            }
            return HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Java requires HMAC-SHA256.", exception);
        }
    }
}
