package com.posadvance.platform.finance.internal.util;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

@Component
public class AESEncryptionUtil {

    private static final String ALGORITHM = "AES";
    private static final String TRANSFORMATION = "AES/ECB/PKCS5Padding";

    @Value("${finance.security.aes-secret-key:}")
    private String injectedSecretKey;

    private static String staticSecretKey;

    @PostConstruct
    public void init() {
        if (injectedSecretKey != null && !injectedSecretKey.trim().isEmpty()) {
            staticSecretKey = injectedSecretKey.trim();
        }
    }

    public static void setStaticSecretKey(String testKey) {
        staticSecretKey = testKey;
    }

    private static String getSecretKey() {
        if (staticSecretKey != null && !staticSecretKey.isEmpty()) {
            return staticSecretKey;
        }
        return System.getenv("AES_SECRET_KEY");
    }

    public static String encrypt(String plainText) {
        if (plainText == null || plainText.trim().isEmpty()) {
            return null;
        }
        String key = getSecretKey();
        if (key == null || key.isEmpty()) {
            // If key not configured, return plainText or throw depending on environment
            return plainText;
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            SecretKeySpec keySpec = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec);
            byte[] encryptedBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encryptedBytes);
        } catch (Exception e) {
            throw new RuntimeException("Error while encrypting data", e);
        }
    }

    public static String decrypt(String encryptedText) {
        if (encryptedText == null || encryptedText.trim().isEmpty()) {
            return null;
        }
        String key = getSecretKey();
        if (key == null || key.isEmpty()) {
            return encryptedText;
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            SecretKeySpec keySpec = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, keySpec);
            byte[] decryptedBytes = Base64.getDecoder().decode(encryptedText);
            byte[] originalBytes = cipher.doFinal(decryptedBytes);
            return new String(originalBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            // Fallback: If decryption fails (e.g. data is not Base64 or not encrypted), treat it as plain text
            return encryptedText;
        }
    }
}
