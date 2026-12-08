package vn.ticketbox.platform.crypto;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class KeyProvider {
    private final KeyPair keys;

    KeyProvider(@Value("${ticketbox.qr.signing-key}") Path privatePath)
            throws IOException, GeneralSecurityException {
        var factory = KeyFactory.getInstance("Ed25519");
        var privateKey =
                factory.generatePrivate(new PKCS8EncodedKeySpec(pem(privatePath, "PRIVATE KEY")));
        var publicKey =
                factory.generatePublic(
                        new X509EncodedKeySpec(
                                pem(
                                        privatePath.resolveSibling(
                                                privatePath.getFileName() + ".pub"),
                                        "PUBLIC KEY")));
        keys = new KeyPair(publicKey, privateKey);
    }

    KeyPair keys() {
        return keys;
    }

    private static byte[] pem(Path path, String label) throws IOException {
        String text = Files.readString(path).strip();
        String start = "-----BEGIN " + label + "-----";
        String end = "-----END " + label + "-----";
        if (!text.startsWith(start) || !text.endsWith(end)) {
            throw new IOException("Invalid QR key PEM");
        }
        try {
            return Base64.getDecoder()
                    .decode(
                            text.substring(start.length(), text.length() - end.length())
                                    .replaceAll("\\s", ""));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid QR key encoding");
        }
    }
}
