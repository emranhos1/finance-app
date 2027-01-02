package com.finance.util;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * A copy of the security answer that only the account's own password can open; the database alone is not enough to
 * read it. Each account has an RSA key pair: the public key seals an answer (so the Admin Panel can set one without the
 * password) and the private key, itself encrypted with the password (AES-GCM, PBKDF2), opens it.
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

    private static final String SEALED = "rsa:";
    private static final String RSA = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    private static final int WRAPPED_KEY = 256; // bytes, for a 2048 bit RSA key

    /** @return { public key, private key encrypted with the password } */
    public static String[] newKeyPair(String password) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            return new String[] {
                    Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()),
                    encrypt(Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()), password) };
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not create the security key", e);
        }
    }

    /** True when the stored copy was made by {@link #seal}. */
    public static boolean isSealed(String stored) {
        return stored != null && stored.startsWith(SEALED);
    }

    /** Needs no password. A one-off AES key encrypts the answer and the public key encrypts that AES key. */
    public static String seal(String answer, String publicKey) {
        try {
            byte[] key = new byte[32];
            byte[] iv = new byte[IV];
            SecureRandom random = new SecureRandom();
            random.nextBytes(key);
            random.nextBytes(iv);
            Cipher rsa = Cipher.getInstance(RSA);
            rsa.init(Cipher.ENCRYPT_MODE, KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey))));
            byte[] wrapped = rsa.doFinal(key);
            Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
            aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            byte[] sealed = aes.doFinal(answer.getBytes(StandardCharsets.UTF_8));
            return SEALED + Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(wrapped.length + IV + sealed.length).put(wrapped).put(iv).put(sealed).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt the security answer", e);
        }
    }

    /** @return the sealed answer, or null when this password or key does not open it */
    public static String open(String stored, String encryptedPrivateKey, String password) {
        String privateKey = decrypt(encryptedPrivateKey, password);
        if (privateKey == null || !isSealed(stored)) return null;
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(SEALED.length()));
            Cipher rsa = Cipher.getInstance(RSA);
            rsa.init(Cipher.DECRYPT_MODE, KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKey))));
            byte[] key = rsa.doFinal(all, 0, WRAPPED_KEY);
            Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
            aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, all, WRAPPED_KEY, IV));
            return new String(aes.doFinal(all, WRAPPED_KEY + IV, all.length - WRAPPED_KEY - IV), StandardCharsets.UTF_8);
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
