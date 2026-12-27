package com.fixcare.pos;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

final class EncryptedBackup {
    private static final byte[] MAGIC = new byte[]{'F', 'C', 'B', 'K', 1};
    private static final int SALT_SIZE = 16;
    private static final int IV_SIZE = 12;

    private EncryptedBackup() { }

    static void encrypt(InputStream input, OutputStream output, char[] password) throws Exception {
        byte[] salt = new byte[SALT_SIZE];
        byte[] iv = new byte[IV_SIZE];
        SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(iv);
        output.write(MAGIC);
        output.write(salt);
        output.write(iv);
        output.flush();
        Cipher cipher = cipher(Cipher.ENCRYPT_MODE, password, salt, iv);
        try (CipherOutputStream encrypted = new CipherOutputStream(output, cipher)) {
            copy(input, encrypted);
        }
    }

    static void decryptOrCopy(InputStream input, OutputStream output, char[] password) throws Exception {
        byte[] header = new byte[MAGIC.length + SALT_SIZE + IV_SIZE];
        int read = 0;
        while (read < header.length) {
            int count = input.read(header, read, header.length - read);
            if (count < 0) break;
            read += count;
        }
        if (read < MAGIC.length || !matchesMagic(header)) {
            output.write(header, 0, read);
            copy(input, output);
            return;
        }
        if (read != header.length) throw new Exception("Encrypted backup header is incomplete");
        byte[] salt = java.util.Arrays.copyOfRange(header, MAGIC.length, MAGIC.length + SALT_SIZE);
        byte[] iv = java.util.Arrays.copyOfRange(header, MAGIC.length + SALT_SIZE, header.length);
        Cipher cipher = cipher(Cipher.DECRYPT_MODE, password, salt, iv);
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            byte[] plaintext = cipher.update(buffer, 0, count);
            if (plaintext != null) output.write(plaintext);
        }
        output.write(cipher.doFinal());
    }

    private static boolean matchesMagic(byte[] header) {
        if (header.length < MAGIC.length) return false;
        for (int i = 0; i < MAGIC.length; i++) if (header[i] != MAGIC[i]) return false;
        return true;
    }

    private static Cipher cipher(int mode, char[] password, byte[] salt, byte[] iv) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, 210_000, 256);
        byte[] key;
        try {
            key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        java.util.Arrays.fill(key, (byte) 0);
        return cipher;
    }

    private static void copy(InputStream input, OutputStream output) throws Exception {
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
    }
}
