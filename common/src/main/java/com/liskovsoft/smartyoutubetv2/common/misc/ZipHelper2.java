package com.liskovsoft.smartyoutubetv2.common.misc;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;

import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class ZipHelper2 {
    static final long MAX_BACKUP_BYTES = 64L * 1024 * 1024;
    private static final int MAX_ENTRIES = 4096;

    public static boolean zipDirectory(File sourceDir, File zipFile) {
        return zipDirectory(sourceDir, zipFile, sourceDir.getName() + "/");
    }

    static boolean zipDirectory(File sourceDir, File zipFile, String prefix) {
        File temp = null;
        try {
            if (!sourceDir.isDirectory()) return false;
            temp = File.createTempFile("export", ".tmp", zipFile.getParentFile());
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(temp))) {
                if (!zipFileRecursive(zos, sourceDir, prefix)) return false;
            }
            if (temp.length() > MAX_BACKUP_BYTES) return false;
            try (ZipFile zip = new ZipFile(temp)) {
                checkSize(zip);
            }
            Files.move(temp.toPath(), zipFile.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | SecurityException e) {
            e.printStackTrace();
            return false;
        } finally {
            if (temp != null && temp.exists()) temp.delete();
        }
    }

    private static boolean zipFileRecursive(ZipOutputStream zos, File file, String base) throws IOException {
        if (Files.isSymbolicLink(file.toPath())) throw new IOException("Unexpected link in backup");
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("Cannot read backup directory");
            boolean written = false;
            for (File child : children) {
                written |= zipFileRecursive(zos, child, base + child.getName() + "/");
            }
            return written;
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            zos.putNextEntry(new ZipEntry(base.substring(0, base.length() -1))); // strip "/" at the end to mark as file
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) zos.write(buf, 0, len);
            zos.closeEntry();
            return true;
        }
    }

    private static void checkSize(ZipFile zip) throws IOException {
        if (zip.size() > MAX_ENTRIES) throw new IOException("Too many backup entries");
        long remaining = MAX_BACKUP_BYTES;
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            long size = entries.nextElement().getSize();
            if (size < 0 || size > remaining) throw new IOException("Backup data too large");
            remaining -= size;
        }
    }

    static void readBackup(File archive, File staging) throws IOException, XmlPullParserException {
        if (archive.length() > MAX_BACKUP_BYTES) throw new IOException("Backup too large");
        String root = staging.getCanonicalPath() + File.separator;
        Set<String> packages = new HashSet<>();
        Set<String> preferences = new HashSet<>();
        Set<String> defaultProfiles = new HashSet<>();
        long remaining = MAX_BACKUP_BYTES;
        byte[] buffer = new byte[8192];
        // ZipFile requires the central directory; a partial stream can end like a valid ZIP.
        try (ZipFile zip = new ZipFile(archive)) {
            checkSize(zip);
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String path = entry.getName();
                if (path.startsWith("data/")) path = path.substring(5);
                String[] parts = path.split("/", -1);
                if (parts.length < 4 || !"Backup".equals(parts[1])) continue;
                String name = parts[parts.length - 1];
                boolean xml = parts.length == 4 && "shared_prefs".equals(parts[2])
                        && (name.endsWith("_preferences.xml") || Helpers.equalsAny(name, Utils.BACKUP_PREFS));
                boolean data = parts.length == 5 && "files".equals(parts[2])
                        && Helpers.equalsAny(parts[3], Utils.BACKUP_DIRS) && !name.endsWith(".tmp");
                if (!xml && !data) continue;
                if (xml && name.endsWith("_preferences.xml") && !defaultProfiles.add(parts[0])) {
                    throw new IOException("Conflicting preference files");
                }
                File out = new File(staging, path);
                if (!parts[0].matches("[a-zA-Z0-9_][a-zA-Z0-9_.]*") || name.isEmpty()
                        || name.equals(".") || name.equals("..") || !out.getCanonicalPath().startsWith(root)
                        || out.exists()) throw new IOException("Invalid backup entry");
                Files.createDirectories(out.getParentFile().toPath());
                CRC32 crc = new CRC32();
                try (InputStream in = zip.getInputStream(entry); FileOutputStream dest = new FileOutputStream(out)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        remaining -= n;
                        if (remaining < 0) throw new IOException("Backup data too large");
                        crc.update(buffer, 0, n);
                        dest.write(buffer, 0, n);
                    }
                }
                if (crc.getValue() != entry.getCrc() || out.length() != entry.getSize()) throw new IOException("Incomplete backup");
                packages.add(parts[0]);
                if (xml) {
                    BackupAndRestoreManager.validatePreferences(out);
                    preferences.add(parts[0]);
                }
            }
        }
        if (packages.isEmpty() || !preferences.equals(packages)) throw new IOException("Missing backup preferences");
    }
}
