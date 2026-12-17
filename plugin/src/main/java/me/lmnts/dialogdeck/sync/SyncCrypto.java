package me.lmnts.dialogdeck.sync;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM payload encryption for editor sync sessions.
 * Wire format: base64url(iv || ciphertext || tag), matching the editor's
 * WebCrypto implementation in editor/src/sync.ts.
 */
public final class SyncCrypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64URL_DECODER = Base64.getUrlDecoder();

    private SyncCrypto() {
    }

    public static String randomToken(int bytes) {
        byte[] data = new byte[bytes];
        RANDOM.nextBytes(data);
        return B64URL.encodeToString(data);
    }

    public static String encrypt(String keyB64url, String plaintext) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        return encryptWithIv(keyB64url, iv, plaintext);
    }

    static String encryptWithIv(String keyB64url, byte[] iv, String plaintext)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(keyB64url), new GCMParameterSpec(128, iv));
        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        byte[] combined = new byte[iv.length + ciphertext.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
        return B64URL.encodeToString(combined);
    }

    public static String decrypt(String keyB64url, String ciphertextB64url)
            throws GeneralSecurityException {
        byte[] combined = B64URL_DECODER.decode(ciphertextB64url);
        if (combined.length <= 12) {
            throw new GeneralSecurityException("ciphertext too short");
        }
        byte[] iv = new byte[12];
        System.arraycopy(combined, 0, iv, 0, 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(keyB64url), new GCMParameterSpec(128, iv));
        byte[] plaintext = cipher.doFinal(combined, 12, combined.length - 12);
        return new String(plaintext, StandardCharsets.UTF_8);
    }

    private static SecretKeySpec key(String keyB64url) {
        byte[] keyBytes = B64URL_DECODER.decode(keyB64url);
        if (keyBytes.length != 32) {
            throw new IllegalArgumentException("key must be 32 bytes");
        }
        return new SecretKeySpec(keyBytes, "AES");
    }
}
