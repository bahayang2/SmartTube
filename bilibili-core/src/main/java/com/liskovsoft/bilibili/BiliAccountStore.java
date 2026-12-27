package com.liskovsoft.bilibili;

import com.sun.jna.platform.win32.Crypt32Util;
import com.sun.jna.platform.win32.Win32Exception;
import com.sun.jna.platform.win32.WinCrypt;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Arrays;

final class BiliAccountStore {
    private static final int LIMIT = 4 * 1024 * 1024;
    private final Path file = BiliPlatform.DATA.resolve("accounts.dpapi");

    BiliAccounts read() throws GeneralSecurityException, IOException, JSONException {
        if (Files.notExists(file)) return new BiliAccounts();
        if (Files.size(file) > LIMIT) throw new IOException();
        byte[] clear = null;
        try {
            clear = Crypt32Util.cryptUnprotectData(Files.readAllBytes(file), WinCrypt.CRYPTPROTECT_UI_FORBIDDEN);
            return new BiliAccounts(new JSONObject(new String(clear, StandardCharsets.UTF_8)));
        } catch (Win32Exception failure) {
            throw new GeneralSecurityException("無法解密帳號");
        } finally {
            if (clear != null) Arrays.fill(clear, (byte) 0);
        }
    }

    void write(BiliAccounts accounts) throws GeneralSecurityException, IOException, JSONException {
        byte[] clear = accounts.serialize().toString().getBytes(StandardCharsets.UTF_8);
        try {
            byte[] data = Crypt32Util.cryptProtectData(clear, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN);
            if (data.length > LIMIT) throw new IOException();
            BiliPlatform.save(file, out -> out.write(data));
        } catch (Win32Exception failure) {
            throw new GeneralSecurityException("無法加密帳號");
        } finally {
            Arrays.fill(clear, (byte) 0);
        }
    }
}
