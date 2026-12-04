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
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> "1025");
    }

    private static Path create() {
        try {
            var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            Path directory = Files.createTempDirectory("vehub-it-keys");
            directory.toFile().deleteOnExit();
            write(directory.resolve("private.pem"), "PRIVATE KEY", pair.getPrivate().getEncoded());
            write(directory.resolve("public.pem"), "PUBLIC KEY", pair.getPublic().getEncoded());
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
