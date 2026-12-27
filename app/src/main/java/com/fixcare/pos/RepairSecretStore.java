package com.fixcare.pos;

import android.content.Context;
import android.os.Build;
import android.security.KeyPairGeneratorSpec;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Calendar;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.security.auth.x500.X500Principal;

final class RepairSecretStore {
    private static final String KEY_ALIAS = "fixcare_repair_secret_key";
    private final Context context;
    private final File directory;
    private final File masterKeyFile;

    RepairSecretStore(Context context) {
        this.context = context.getApplicationContext();
        directory = new File(this.context.getNoBackupFilesDir(), "repair-secrets");
        masterKeyFile = new File(directory, "master-key");
    }

    JSONObject load(String id) throws Exception {
        File file = secretFile(id);
        if (!file.exists()) return null;
        byte[] packed = readAll(new FileInputStream(file));
        if (packed.length <= 12) throw new Exception("Saved repair access details are invalid");
        byte[] iv = new byte[12];
        byte[] encrypted = new byte[packed.length - iv.length];
        System.arraycopy(packed, 0, iv, 0, iv.length);
        System.arraycopy(packed, iv.length, encrypted, 0, encrypted.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(getMasterKey(), "AES"), new GCMParameterSpec(128, iv));
        return new JSONObject(new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8));
    }

    void save(String id, JSONObject secrets) throws Exception {
        if (!directory.exists() && !directory.mkdirs()) throw new Exception("Cannot create secure repair storage");
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(getMasterKey(), "AES"), new GCMParameterSpec(128, iv));
        byte[] encrypted = cipher.doFinal(secrets.toString().getBytes(StandardCharsets.UTF_8));
        byte[] packed = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);

        File target = secretFile(id);
        File temporary = new File(target.getPath() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(packed);
            output.getFD().sync();
        }
        if (!temporary.renameTo(target)) {
            temporary.delete();
            throw new Exception("Could not save secure repair details");
        }
    }

    void delete(String id) throws Exception {
        File file = secretFile(id);
        File temporary = new File(file.getPath() + ".tmp");
        if (temporary.exists() && !temporary.delete()) throw new Exception("Could not clear temporary repair details");
        if (file.exists() && !file.delete()) throw new Exception("Could not erase repair access details");
    }

    void clearAll() throws Exception {
        if (!directory.exists()) return;
        File[] files = directory.listFiles();
        if (files == null) throw new Exception("Could not list secure repair details");
        for (File file : files) {
            if (file.isFile() && !file.delete()) throw new Exception("Could not erase a saved repair access detail");
        }
    }

    private File secretFile(String id) throws Exception {
        try {
            if (id == null || !UUID.fromString(id).toString().equals(id)) {
                throw new IllegalArgumentException("Invalid repair reference");
            }
        } catch (IllegalArgumentException e) {
            throw new Exception("Invalid repair reference", e);
        }
        if (!directory.exists() && !directory.mkdirs()) throw new Exception("Cannot create secure repair storage");
        return new File(directory, id + ".enc");
    }

    private byte[] getMasterKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (!keyStore.containsAlias(KEY_ALIAS)) createKeyPair();
        if (!masterKeyFile.exists()) {
            byte[] master = new byte[32];
            new SecureRandom().nextBytes(master);
            Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsa.init(Cipher.ENCRYPT_MODE, keyStore.getCertificate(KEY_ALIAS).getPublicKey());
            byte[] wrapped = rsa.doFinal(master);
            try (FileOutputStream output = new FileOutputStream(masterKeyFile)) {
                output.write(Base64.encode(wrapped, Base64.NO_WRAP));
                output.getFD().sync();
            }
            return master;
        }
        byte[] wrapped = Base64.decode(readAll(new FileInputStream(masterKeyFile)), Base64.NO_WRAP);
        Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        rsa.init(Cipher.DECRYPT_MODE, keyStore.getKey(KEY_ALIAS, null));
        return rsa.doFinal(wrapped);
    }

    private void createKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            generator.initialize(new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                    .build());
        } else {
            Calendar start = Calendar.getInstance();
            Calendar end = Calendar.getInstance();
            end.add(Calendar.YEAR, 30);
            generator.initialize(new KeyPairGeneratorSpec.Builder(context)
                    .setAlias(KEY_ALIAS)
                    .setSubject(new X500Principal("CN=FixCare repair secret key"))
                    .setSerialNumber(BigInteger.ONE)
                    .setStartDate(start.getTime())
                    .setEndDate(end.getTime())
                    .setKeySize(2048)
                    .build());
        }
        generator.generateKeyPair();
    }

    private static byte[] readAll(FileInputStream input) throws Exception {
        try (FileInputStream in = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }
}
