package com.liskovsoft.bilibili;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.ProviderException;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class BiliAccountStore {
    private static final String ALIAS = "bilibili.accounts.v1";
    private static final String PROVIDER = "AndroidKeyStore";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private final Path file;

    BiliAccountStore(Context context) {
        file = context.getNoBackupFilesDir().toPath().resolve(ALIAS);
    }

    private static SecretKey platformKey(boolean create) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(PROVIDER);
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(ALIAS, null);
        if (key != null) {
            return key;
        }
        if (!create) throw new GeneralSecurityException("Account key unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }

    private SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        Path local = file.resolveSibling(ALIAS + ".local");
        if (!Files.notExists(local)) {
            if (Files.size(local) != 32) throw new GeneralSecurityException("Invalid local key");
            return new SecretKeySpec(Files.readAllBytes(local), "AES");
        }
        try {
            return platformKey(create);
        } catch (ProviderException unavailable) {
            // Broken Keymaster on some TVs. Never replace the key of an existing vault.
            if (!create || !Files.notExists(file)) throw unavailable;
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            SecretKey key = generator.generateKey();
            Path temp = Files.createTempFile(file.getParent(), ALIAS, ".key");
            try {
                Files.write(temp, key.getEncoded());
                Files.move(temp, local, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temp);
            }
            return key;
        }
    }

    BiliAccounts read() throws GeneralSecurityException, IOException, JSONException {
        if (Files.notExists(file)) {
            return new BiliAccounts();
        }
        return decrypt(Files.readAllBytes(file), key(false));
    }

    void write(BiliAccounts accounts) throws GeneralSecurityException, IOException, JSONException {
        byte[] bytes = encrypt(accounts, key(Files.notExists(file)));
        Path temp = file.resolveSibling(ALIAS + ".tmp");
        Files.write(temp, bytes);
        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    static byte[] encrypt(BiliAccounts accounts, SecretKey key) throws GeneralSecurityException, JSONException {
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        if (iv.length != IV_LENGTH) {
            throw new GeneralSecurityException();
        }
        byte[] ciphertext = cipher.doFinal(accounts.serialize().toString().getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.allocate(iv.length + ciphertext.length).put(iv).put(ciphertext).array();
    }

    static BiliAccounts decrypt(byte[] bytes, SecretKey key) throws GeneralSecurityException, JSONException {
        if (bytes.length < IV_LENGTH + 16) {
            throw new GeneralSecurityException();
        }
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, bytes, 0, IV_LENGTH));
        byte[] plaintext = cipher.doFinal(bytes, IV_LENGTH, bytes.length - IV_LENGTH);
        return new BiliAccounts(new JSONObject(new String(plaintext, StandardCharsets.UTF_8)));
    }
}
