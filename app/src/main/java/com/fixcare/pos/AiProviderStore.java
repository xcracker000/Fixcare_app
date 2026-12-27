package com.fixcare.pos;

import android.content.Context;
import android.os.Build;
import android.security.KeyPairGeneratorSpec;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.security.auth.x500.X500Principal;

final class AiProviderStore {
    private static final String KEY_ALIAS = "fixcare_ai_provider_key";
    private final Context context;
    private final File providersFile;
    private final File masterKeyFile;

    AiProviderStore(Context context) {
        this.context = context.getApplicationContext();
        File directory = this.context.getNoBackupFilesDir();
        providersFile = new File(directory, "ai-providers.json");
        masterKeyFile = new File(directory, "ai-master-key");
    }

    List<AiProvider> getProviders() throws Exception {
        JSONArray json = readProviders();
        List<AiProvider> providers = new ArrayList<>();
        for (int i = 0; i < json.length(); i++) {
            JSONObject item = json.getJSONObject(i);
            providers.add(new AiProvider(
                    item.getString("id"),
                    item.getString("name"),
                    item.getString("baseUrl"),
                    item.getString("model"),
                    decrypt(item.optString("apiKey", ""))));
        }
        return providers;
    }

    void save(AiProvider provider) throws Exception {
        JSONArray current = readProviders();
        JSONObject item = new JSONObject();
        item.put("id", provider.id);
        item.put("name", provider.name);
        item.put("baseUrl", provider.baseUrl);
        item.put("model", provider.model);
        item.put("apiKey", encrypt(provider.apiKey));

        JSONArray updated = new JSONArray();
        boolean replaced = false;
        for (int i = 0; i < current.length(); i++) {
            JSONObject existing = current.getJSONObject(i);
            if (provider.id.equals(existing.optString("id"))) {
                updated.put(item);
                replaced = true;
            } else {
                updated.put(existing);
            }
        }
        if (!replaced) updated.put(item);
        writeProviders(updated);
    }

    void delete(String id) throws Exception {
        JSONArray current = readProviders();
        JSONArray updated = new JSONArray();
        for (int i = 0; i < current.length(); i++) {
            JSONObject existing = current.getJSONObject(i);
            if (!id.equals(existing.optString("id"))) updated.put(existing);
        }
        writeProviders(updated);
    }

    private JSONArray readProviders() throws Exception {
        if (!providersFile.exists()) return new JSONArray();
        byte[] bytes = readAll(new FileInputStream(providersFile));
        try {
            return new JSONArray(new String(bytes, StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new Exception("Saved AI provider settings are invalid", e);
        }
    }

    private void writeProviders(JSONArray providers) throws Exception {
        File temporary = new File(providersFile.getPath() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(providers.toString().getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }
        if (!temporary.renameTo(providersFile)) {
            temporary.delete();
            throw new Exception("Could not save AI provider settings");
        }
    }

    private String encrypt(String value) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(getMasterKey(), "AES"), new GCMParameterSpec(128, iv));
        byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        byte[] packed = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
        return Base64.encodeToString(packed, Base64.NO_WRAP);
    }

    private String decrypt(String value) throws Exception {
        if (value.isEmpty()) return "";
        byte[] packed = Base64.decode(value, Base64.NO_WRAP);
        if (packed.length <= 12) throw new Exception("Saved AI provider key is invalid");
        byte[] iv = new byte[12];
        byte[] encrypted = new byte[packed.length - iv.length];
        System.arraycopy(packed, 0, iv, 0, iv.length);
        System.arraycopy(packed, iv.length, encrypted, 0, encrypted.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(getMasterKey(), "AES"), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    }

    private byte[] getMasterKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (!keyStore.containsAlias(KEY_ALIAS)) createKeyPair();

        if (!masterKeyFile.exists() && providersFile.exists()) {
            throw new Exception("Saved API key encryption data is missing; edit the provider and enter its key again");
        }
        if (masterKeyFile.exists()) {
            byte[] wrapped = Base64.decode(readAll(new FileInputStream(masterKeyFile)), Base64.NO_WRAP);
            Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsa.init(Cipher.DECRYPT_MODE, keyStore.getKey(KEY_ALIAS, null));
            return rsa.doFinal(wrapped);
        }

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
                    .setSubject(new X500Principal("CN=FixCare AI provider key"))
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
