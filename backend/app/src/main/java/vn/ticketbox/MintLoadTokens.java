package vn.ticketbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.Profiles;
import vn.ticketbox.platform.security.JwtIssuer;

final class MintLoadTokens {
    private MintLoadTokens() {}

    public static void main(String[] args) throws Exception {
        try (var context =
                new SpringApplicationBuilder(MintLoadTokens.class)
                        .web(WebApplicationType.NONE)
                        .run(args)) {
            var env = context.getEnvironment();
            if (!env.acceptsProfiles(Profiles.of("loadtest"))) {
                throw new IllegalStateException("mintLoadTokens requires the loadtest profile");
            }
            var json = new ObjectMapper();
            var jwt =
                    JwtIssuer.fromPem(
                            Path.of(env.getRequiredProperty("ticketbox.auth.private-key")),
                            Path.of(env.getRequiredProperty("ticketbox.auth.public-key")),
                            json,
                            Clock.systemUTC(),
                            env.getRequiredProperty("ticketbox.auth.issuer"),
                            env.getRequiredProperty("ticketbox.auth.audience"),
                            env.getRequiredProperty(
                                    "ticketbox.auth.load-token-lifetime", Duration.class));
            var tokens =
                    IntStream.rangeClosed(1, 20_000)
                            .mapToObj(
                                    n ->
                                            UUID.fromString(
                                                    "019b76da-a800-7000-8000-"
                                                            + String.format(
                                                                    Locale.ROOT, "%012d", n)))
                            .map(jwt::issueLoadBuyer)
                            .toList();
            Path output = Path.of(env.getRequiredProperty("loadtest.tokens-output"));
            Files.createDirectories(output.getParent());
            var temporary =
                    Files.createTempFile(
                            output.getParent(),
                            "tokens-",
                            ".json",
                            PosixFilePermissions.asFileAttribute(
                                    PosixFilePermissions.fromString("rw-------")));
            try {
                json.writeValue(temporary.toFile(), tokens);
                Files.move(temporary, output, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }
}
