package com.liskovsoft.smartyoutubetv2.common.misc;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class ZipHelper2 {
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

    public static void unzip(File zipFile, File targetRoot) {
        try {
            ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile));
            String canonicalRoot = targetRoot.getCanonicalPath() + File.separator;
            ZipEntry entry;
            byte[] buffer = new byte[8192];

            while ((entry = zis.getNextEntry()) != null) {
                File out = new File(targetRoot, entry.getName());

                String canonicalOut = out.getCanonicalPath();

                // Zip Slip protection
                if (!canonicalOut.startsWith(canonicalRoot)) {
                    throw new IOException("Blocked Zip Slip entry: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    out.mkdirs();
                } else {
                    out.getParentFile().mkdirs();
                    FileOutputStream fos = new FileOutputStream(out);
                    int len;
                    while ((len = zis.read(buffer)) > 0) fos.write(buffer, 0, len);
                    fos.close();
                }
                zis.closeEntry();
            }
            zis.close();
        } catch (Exception e) { e.printStackTrace(); }
    }

    public static boolean hasRootDir(File zipFile, String rootDir) {
        boolean result = false;

        try {
            ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile));
            ZipEntry entry;

            String prefix = rootDir + "/";

            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().startsWith(prefix)) {
                    zis.closeEntry();
                    result = true;
                    break;
                }
                zis.closeEntry();
            }
            zis.close();
        } catch (Exception e) { e.printStackTrace(); }

        return result;
    }
}
