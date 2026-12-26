package com.liskovsoft.smartyoutubetv2.common.misc;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build.VERSION;
import android.os.Environment;
import android.os.Handler;
import android.util.Xml;

import com.liskovsoft.sharedutils.helpers.AppInfoHelpers;
import com.liskovsoft.sharedutils.helpers.FileHelpers;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.sharedutils.helpers.PermissionHelpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.prefs.GeneralData;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;


public class BackupAndRestoreManager implements MotherActivity.OnPermissions {
    private static final String TAG = BackupAndRestoreManager.class.getSimpleName();
    private static final String BACKUP_DIR_NAME = "Backup";
    private final Context mContext;
    private static final String SHARED_PREFS_SUBDIR = "shared_prefs";
    private static final String FILES_SUBDIR = "files";
    private final File mSharedPrefsDir;
    private final File mFilesDir;
    private final List<File> mBackupDirs;
    private final BackupAndRestoreHelper mHelper;
    private final boolean mForceApi30;
    private Runnable mPendingHandler;

    public interface OnBackupNames {
        void onBackupNames(List<String> backupNames);
    }

    public BackupAndRestoreManager(Context context) {
        this(context, false);
    }

    public BackupAndRestoreManager(Context context, boolean forceApi30) {
        mContext = context;
        mForceApi30 = forceApi30;

        mHelper = new BackupAndRestoreHelper(context);

        mSharedPrefsDir = new File(mContext.getApplicationInfo().dataDir, SHARED_PREFS_SUBDIR);
        mFilesDir = FileHelpers.getFilesDir(context);

        mBackupDirs = new ArrayList<>();
    }

    private void initBackupDirs() {
        if (!mBackupDirs.isEmpty()) {
            return;
        }

        File externalDir = getExternalStorageDirectory();
        // Main backup dir
        mBackupDirs.add(createBackupDir(new File(externalDir, String.format("data/%s", mContext.getPackageName()))));

        File dataDir = new File(externalDir, "data");

        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }

        File[] appDirs = dataDir.listFiles();

        if (appDirs == null) {
            return;
        }

        // Fallback dirs: in case multiple app flavors installed
        for (File appDir : appDirs) {
            File backupDir = createBackupDir(appDir);
            if (!mBackupDirs.contains(backupDir)) {
                mBackupDirs.add(backupDir);
            }
        }
    }

    private File createBackupDir(File appDir) {
        return new File(appDir, BACKUP_DIR_NAME);
    }

    private File getExternalStorageDirectory() {
        File result;

        if (hasAccessOnlyToAppFolders()) {
            result = FileHelpers.getExternalMediaDirectory(mContext);
        } else {
            result = Environment.getExternalStorageDirectory();
        }

        return result;
    }

    public void checkPermAndRestore() {
        List<String> backupNames = getBackupNames();

        if (!backupNames.isEmpty()) {
            checkPermAndRestore(backupNames.get(0));
        }
    }

    public void checkPermAndRestore(String backupName) {
        if (backupName == null) {
            return;
        }

        if (FileHelpers.isExternalStorageReadable()) {
            if (hasStoragePermissions(mContext)) {
                restoreData(backupName);
            } else {
                mPendingHandler = () -> restoreData(backupName);
                verifyStoragePermissionsAndReturn();
            }
        }
    }

    public void checkPermAndBackup() {
        if (FileHelpers.isExternalStorageWritable()) {
            if (hasStoragePermissions(mContext)) {
                startBackup();
            } else {
                mPendingHandler = this::startBackup;
                verifyStoragePermissionsAndReturn();
            }
        } else {
            backupFailed();
        }
    }

    private void startBackup() {
        RxHelper.execute(RxHelper.fromCallable(this::backupData), saved -> {
            if (saved) MessageHelpers.showMessage(mContext, R.string.msg_done);
            else backupFailed();
        }, error -> backupFailed());
    }

    private void backupFailed() {
        MessageHelpers.showLongMessage(mContext, "無法備份，請檢查儲存權限及可用空間");
    }

    public boolean backupData() {
        if (!hasStoragePermissions(mContext)) return false;
        synchronized (BackupAndRestoreManager.class) {
            File backup = getBackup();
            if (backup == null || !backupToDir(backup)) return false;
            if (hasAccessOnlyToAppFolders()) {
                return mHelper.exportAppMediaFolder(backup);
            }
            File zip = new File(getExternalStorageDirectory(), "SmartTubeBackup.zip");
            return ZipHelper2.zipDirectory(backup, zip, "data/" + mContext.getPackageName() + "/Backup/");
        }
    }

    public boolean backupToDir(File target) {
        File temp = null;
        try {
            File parent = target.getParentFile();
            Files.createDirectories(parent.toPath());
            recoverSnapshot(target);
            temp = Files.createTempDirectory(parent.toPath(), "export-").toFile();
            copyPreferences(mSharedPrefsDir, mFilesDir, new File(temp, SHARED_PREFS_SUBDIR), new File(temp, FILES_SUBDIR));

            installSnapshot(temp, target);
            return true;
        } catch (IOException | XmlPullParserException | SecurityException error) {
            Log.e(TAG, "Backup failed: " + error.getMessage());
            return false;
        } finally {
            if (temp != null && temp.exists()) removeSnapshot(temp);
        }
    }

    static void recoverSnapshot(File target) throws IOException {
        File old = new File(target.getParentFile(), target.getName() + ".previous");
        if (Files.isSymbolicLink(target.toPath()) || Files.isSymbolicLink(old.toPath())
                || (target.exists() && !target.isDirectory())) throw new IOException("Backup location unavailable");
        if (!target.exists() && old.isDirectory()) {
            Files.move(old.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
        }
    }

    static void installSnapshot(File temp, File target) throws IOException {
        File old = new File(target.getParentFile(), target.getName() + ".previous");
        if (old.exists()) throw new IOException("Previous backup requires recovery");
        boolean replacing = target.exists();
        if (replacing) Files.move(target.toPath(), old.toPath(), StandardCopyOption.ATOMIC_MOVE);
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | SecurityException failed) {
            if (replacing) Files.move(old.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
            throw failed;
        }
        if (replacing) removeSnapshot(old);
    }

    static void removeSnapshot(File file) {
        if (!Files.isSymbolicLink(file.toPath()) && file.isDirectory()) {
            File[] entries = file.listFiles();
            if (entries != null) {
                for (File child : entries) removeSnapshot(child);
            }
        }
        if (!file.delete()) Log.w(TAG, "Could not clean up backup staging file");
    }

    private void restoreData(String backupName) {
        Log.d(TAG, "App just updated. Restoring data...");

        File currentBackup = getBackupCheck(backupName);
        try {
            restorePreferences(currentBackup);
        } catch (IOException | XmlPullParserException | SecurityException error) {
            Log.e(TAG, "Restore failed: " + error.getMessage());
            MessageHelpers.showLongMessage(mContext, "無法還原，請檢查備份檔及可用空間");
            return;
        }

        MessageHelpers.showMessage(mContext, R.string.msg_done);

        // NOTE: Don't restart the app, just kill. The reboot will broke the files.
        // To apply settings we need to kill the app
        new Handler(mContext.getMainLooper()).postDelayed(() -> Runtime.getRuntime().exit(0), 1_000);
    }

    private void restorePreferences(File backup) throws IOException, XmlPullParserException {
        if (backup == null) throw new IOException("Missing backup");
        File preferences = new File(backup, SHARED_PREFS_SUBDIR);
        File files = new File(backup, FILES_SUBDIR);
        if (Files.isSymbolicLink(backup.toPath()) || Files.isSymbolicLink(preferences.toPath())
                || Files.isSymbolicLink(files.toPath())) throw new IOException("Invalid backup directory");
        copyPreferences(preferences, files, mSharedPrefsDir, mFilesDir);
    }

    private void copyPreferences(File preferences, File files, File targetPrefs, File targetFiles)
            throws IOException, XmlPullParserException {
        File[] prefs = preferences.listFiles();
        if (prefs == null) throw new IOException("Missing preferences");

        // Stage every input before replacing anything. Older exports omit device-local settings.
        Map<File, File> staged = new LinkedHashMap<>();
        try {
            for (File source : prefs) {
                String name = source.getName();
                if (name.endsWith("_preferences.xml")) {
                    name = mContext.getPackageName() + "_preferences.xml";
                } else if (!Helpers.equalsAny(name, Utils.BACKUP_PREFS)) {
                    continue;
                }
                File temp = stage(staged, source, new File(targetPrefs, name));
                validatePreferences(temp);
            }
            if (staged.isEmpty()) throw new IOException("No recognized preferences");
            for (String dir : Utils.BACKUP_DIRS) {
                File folder = new File(files, dir);
                if (Files.isSymbolicLink(folder.toPath())) throw new IOException("Invalid settings directory");
                if (!folder.exists()) continue;
                File[] entries = folder.listFiles();
                if (entries == null) throw new IOException("Unreadable settings directory");
                for (File source : entries) {
                    if (source.getName().endsWith(".tmp")) continue;
                    stage(staged, source, new File(new File(targetFiles, dir), source.getName()));
                }
            }
            for (Map.Entry<File, File> entry : staged.entrySet()) {
                Files.move(entry.getValue().toPath(), entry.getKey().toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            for (File temp : staged.values()) Files.deleteIfExists(temp.toPath());
        }
    }

    static void validatePreferences(File file) throws IOException, XmlPullParserException {
        try (FileInputStream in = new FileInputStream(file)) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(in, "UTF-8");
            parser.nextTag();
            parser.require(XmlPullParser.START_TAG, null, "map");
            // A truncated Android pull stream can report END_DOCUMENT with open tags.
            while (parser.next() != XmlPullParser.END_TAG || parser.getDepth() != 1) {
                if (parser.getEventType() == XmlPullParser.END_DOCUMENT) throw new IOException("Incomplete preferences");
            }
            parser.require(XmlPullParser.END_TAG, null, "map");
            if (parser.next() != XmlPullParser.END_DOCUMENT) throw new IOException("Unexpected trailing data");
        }
    }

    private static File stage(Map<File, File> staged, File source, File target) throws IOException {
        if (!source.isFile() || Files.isSymbolicLink(source.toPath()) || staged.containsKey(target)) {
            throw new IOException("Invalid or duplicate settings file");
        }
        File parent = target.getParentFile();
        if (Files.isSymbolicLink(parent.toPath()) || Files.isSymbolicLink(target.toPath())
                || (target.exists() && !target.isFile())) throw new IOException("Invalid settings destination");
        Files.createDirectories(parent.toPath());
        File temp = File.createTempFile("restore", ".tmp", parent);
        staged.put(target, temp);
        Files.copy(source.toPath(), temp.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return temp;
    }

    private void verifyStoragePermissionsAndReturn() {
        if (mContext instanceof MotherActivity) {
            ((MotherActivity) mContext).addOnPermissions(this);

            PermissionHelpers.verifyStoragePermissions(mContext);
        }
    }

    private File getBackup() {
        File currentBackup = null;

        for (File backupDir : getBackupDirs()) {
            currentBackup = backupDir;
            break;
        }

        return currentBackup;
    }

    private File getBackupCheck(String backupName) {
        File currentBackup = null;

        for (File backupDir : getBackupDirs()) {
            File parentFile = backupDir.getParentFile(); // backupDir: /data/<app_id>/Backup

            if (parentFile == null) {
                continue;
            }

            if (backupDir.exists() && Helpers.equals(parentFile.getName(), backupName)) {
                currentBackup = backupDir;
                break;
            }
        }

        return currentBackup;
    }

    private File getBackupCheck() {
        for (File backupDir : getBackupDirs()) {
            if (backupDir.exists()) {
                return backupDir.getParentFile();
            }
        }

        return null;
    }

    @Override
    public void onPermissions(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == PermissionHelpers.REQUEST_EXTERNAL_STORAGE) {
            if (grantResults.length >= 1 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "REQUEST_EXTERNAL_STORAGE permission has been granted");

                if (mPendingHandler != null) {
                    mPendingHandler.run();
                    mPendingHandler = null;
                }
            }
        }
    }

    public String getBackupRootPath() {
        // NOTE: Android 11+ only backup through the file manager (no shared dir)
        if (hasAccessOnlyToAppFolders() && VERSION.SDK_INT > 29) {
            String backupZipName = GeneralData.instance(mContext).getBackupZipName();
            backupZipName = backupZipName != null ? "/" + backupZipName : "";
            return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).getAbsolutePath()
                    + "/" + BackupAndRestoreHelper.BACKUP_FOLDER_NAME + backupZipName;
        }

        return getRestoreRootPath();
    }

    public String getRestoreRootPath() {
        // NOTE: Android 11+ only restore through the file manager (no shared dir)
        if (hasAccessOnlyToAppFolders()) {
            return getExternalStorageDirectory().toString();
        }

        return String.format("%s/data", getExternalStorageDirectory());
    }

    public void getBackupNames(OnBackupNames callback) {
        if (FileHelpers.isExternalStorageReadable()) {
            if (hasStoragePermissions(mContext)) {
                if (hasAccessOnlyToAppFolders()) {
                    // Try to restore externally copied backup zip (if any)
                    unpackBackupZip();
                }
                callback.onBackupNames(getBackupNames());
            } else {
                mPendingHandler = () -> callback.onBackupNames(getBackupNames());
                verifyStoragePermissionsAndReturn();
            }
        }
    }

    private List<String> getBackupNames() {
        List<String> names = new ArrayList<>();

        for (File backupDir : getBackupDirs()) {
            File parentFile = backupDir.getParentFile();

            if (parentFile == null) {
                continue;
            }

            if (backupDir.exists()) {
                names.add(parentFile.getName());
            }
        }

        return names;
    }

    private List<File> getBackupDirs() {
        initBackupDirs();

        return mBackupDirs;
    }

    private boolean hasStoragePermissions(Context context) {
        return hasAccessOnlyToAppFolders() || PermissionHelpers.hasStoragePermissions(context);
    }

    public boolean hasBackup() {
        return getBackupCheck() != null;
    }

    // Android 11+: only backup through the file manager (no shared dir)
    private boolean hasAccessOnlyToAppFolders() {
        //return AppInfoHelpers.getRealSdkVersion(mContext) > 29 || mForceApi30;
        return mForceApi30;
    }

    private void unpackBackupZip() {
        File[] files = FileHelpers.getExternalMediaDirectory(mContext).listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getName().endsWith(".zip")) {
                    mHelper.unpackTempZip(file);
                    // More than one zip file
                    //break;
                }
            }
        }
    }
}
