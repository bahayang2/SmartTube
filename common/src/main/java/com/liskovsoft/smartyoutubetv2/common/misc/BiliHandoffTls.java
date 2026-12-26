package com.liskovsoft.smartyoutubetv2.common.misc;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.ECGenParameterSpec;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.security.auth.x500.X500Principal;

/** A fresh, QR-pinned leaf per offer. No AndroidKeyStore entries or files survive a session. */
final class BiliHandoffTls {
    final SSLContext context;
    final String pin;

    BiliHandoffTls() throws GeneralSecurityException, IOException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = generator.generateKeyPair();
        Certificate leaf = certificate(pair);
        pin = BiliHandoffProtocol.encode(MessageDigest.getInstance("SHA-256").digest(leaf.getEncoded()));

        KeyStore keys = KeyStore.getInstance(KeyStore.getDefaultType());
        keys.load(null, null);
        char[] password = new char[0];
        keys.setKeyEntry("tv", pair.getPrivate(), password, new Certificate[]{leaf});
        KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        factory.init(keys, password);
        context = SSLContext.getInstance("TLS");
        context.init(factory.getKeyManagers(), null, null);
    }

    // Android has no public in-memory X.509 builder. Encode only the fixed v1 leaf fields;
    // key generation, signing, certificate parsing and the TLS handshake all use JCA/JSSE.
    private static Certificate certificate(KeyPair pair) throws GeneralSecurityException {
        byte[] name = new X500Principal("CN=BiliTube TV").getEncoded();
        byte[] algorithm = {0x30, 10, 6, 8, 0x2a, (byte) 0x86, 0x48, (byte) 0xce, 0x3d, 4, 3, 2};
        long now = System.currentTimeMillis();
        byte[] validity = der(0x30, time(now - 86_400_000), time(now + 86_400_000));
        byte[] body = der(0x30, new byte[]{2, 1, 1}, algorithm, name, validity, name, pair.getPublic().getEncoded());
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(pair.getPrivate());
        signer.update(body);
        byte[] encoded = der(0x30, body, algorithm, der(3, new byte[]{0}, signer.sign()));
        return CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(encoded));
    }

    private static byte[] time(long millis) {
        SimpleDateFormat format = new SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return der(0x17, format.format(new Date(millis)).getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] der(int tag, byte[]... parts) {
        int size = 0;
        for (byte[] part : parts) size += part.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        if (size >= 256) {
            out.write(0x82);
            out.write(size >> 8);
        } else if (size >= 128) {
            out.write(0x81);
        }
        out.write(size);
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }
}
