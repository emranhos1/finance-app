package com.finance.util;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * A copy of the security answer that only the account's own password can open (AES-GCM, key derived from the password
 * with PBKDF2). The database alone is not enough to read it. Stored as base64 of salt, IV and cipher text.
 */
public final class AnswerVault {
    private static final int SALT = 16;
    private static final int IV = 12;
    private static final int ITERATIONS = 200_000;

    private AnswerVault() {}

    public static String encrypt(String answer, String password) {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT];
        byte[] iv = new byte[IV];
        random.nextBytes(salt);
        random.nextBytes(iv);
        try {
            byte[] sealed = cipher(Cipher.ENCRYPT_MODE, password, salt, iv)
                    .doFinal(answer.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(SALT + IV + sealed.length).put(salt).put(iv).put(sealed).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt the security answer", e);
        }
    }

    /** @return the answer, or null when there is no copy or this password does not open it */
    public static String decrypt(String stored, String password) {
        if (stored == null || stored.isEmpty()) return null;
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            byte[] salt = java.util.Arrays.copyOfRange(all, 0, SALT);
            byte[] iv = java.util.Arrays.copyOfRange(all, SALT, SALT + IV);
            byte[] plain = cipher(Cipher.DECRYPT_MODE, password, salt, iv)
                    .doFinal(all, SALT + IV, all.length - SALT - IV);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException | IndexOutOfBoundsException e) {
            return null;
        }
    }

    private static Cipher cipher(int mode, String password, byte[] salt, byte[] iv) throws GeneralSecurityException {
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)).getEncoded();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return cipher;
    }
}
