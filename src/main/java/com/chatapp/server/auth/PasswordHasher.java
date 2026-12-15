package com.chatapp.server.auth;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * PBKDF2-HMAC-SHA256 password hashing with per-user cryptographic salts.
 */
public final class PasswordHasher {
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 65_536;
    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {
    }

    public record HashedPassword(String hash, String salt) {
    }

    public static HashedPassword hash(String rawPassword) {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        String saltB64 = Base64.getEncoder().encodeToString(salt);
        String hashB64 = derive(rawPassword, salt);
        return new HashedPassword(hashB64, saltB64);
    }

    public static boolean verify(String rawPassword, String expectedHashB64, String saltB64) {
        if (rawPassword == null || expectedHashB64 == null || saltB64 == null) {
            return false;
        }
        byte[] salt = Base64.getDecoder().decode(saltB64);
        byte[] expected = Base64.getDecoder().decode(expectedHashB64);
        byte[] actual = Base64.getDecoder().decode(derive(rawPassword, salt));
        return MessageDigest.isEqual(expected, actual);
    }

    private static String derive(String rawPassword, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(rawPassword.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(ALGORITHM);
            byte[] derived = factory.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(derived);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Password hashing unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }
}
