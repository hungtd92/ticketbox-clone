package vn.ticketbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.springframework.test.context.DynamicPropertyRegistry;

final class AuthTestKeys {
    private static final Path KEYS = create();

    private AuthTestKeys() {}

    static void configure(DynamicPropertyRegistry registry) {
        registry.add("ticketbox.auth.private-key", () -> KEYS.resolve("private.pem").toString());
        registry.add("ticketbox.auth.public-key", () -> KEYS.resolve("public.pem").toString());
        registry.add(
                "ticketbox.auth.otp-secret",
                () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("ticketbox.qr.signing-key", () -> KEYS.resolve("qr.pem").toString());
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> "1025");
    }

    static java.security.PublicKey qrPublicKey() throws Exception {
        String pem = Files.readString(KEYS.resolve("qr.pem.pub"));
        byte[] der =
                Base64.getDecoder()
                        .decode(
                                pem.replace("-----BEGIN PUBLIC KEY-----", "")
                                        .replace("-----END PUBLIC KEY-----", "")
                                        .replaceAll("\\s", ""));
        return java.security.KeyFactory.getInstance("Ed25519")
                .generatePublic(new java.security.spec.X509EncodedKeySpec(der));
    }

    private static Path create() {
        try {
            var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            Path directory = Files.createTempDirectory("vehub-it-keys");
            directory.toFile().deleteOnExit();
            write(directory.resolve("private.pem"), "PRIVATE KEY", pair.getPrivate().getEncoded());
            write(directory.resolve("public.pem"), "PUBLIC KEY", pair.getPublic().getEncoded());
            var qr = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            write(directory.resolve("qr.pem"), "PRIVATE KEY", qr.getPrivate().getEncoded());
            write(directory.resolve("qr.pem.pub"), "PUBLIC KEY", qr.getPublic().getEncoded());
            return directory;
        } catch (Exception e) {
            throw new IllegalStateException("Cannot generate integration test keys", e);
        }
    }

    private static void write(Path path, String label, byte[] encoded) throws Exception {
        Files.writeString(
                path,
                "-----BEGIN "
                        + label
                        + "-----\n"
                        + Base64.getEncoder().encodeToString(encoded)
                        + "\n-----END "
                        + label
                        + "-----\n");
        path.toFile().deleteOnExit();
    }
}
