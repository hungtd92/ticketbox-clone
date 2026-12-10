package vn.ticketbox.platform.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class CloudflareTurnstileVerifierTest {
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void rejectsNegativeVerification() throws Exception {
        try (var server = new MockWebServer()) {
            server.enqueue(new MockResponse().setBody("{\"success\":false}"));
            assertThat(verifier(server, Duration.ofSeconds(2)).verify("token&value")).isFalse();
            var request = server.takeRequest(1, TimeUnit.SECONDS);
            assertThat(request).isNotNull();
            assertThat(request.getPath()).isEqualTo("/siteverify");
            assertThat(request.getMethod()).isEqualTo("POST");
            assertThat(request.getBody().readUtf8())
                    .isEqualTo("secret=test-secret&response=token%26value");
            assertThat(metrics.counter("turnstile_unavailable_total").count()).isZero();
        }
    }

    @Test
    void allowsRequestWhenVerificationTimesOut() throws Exception {
        try (var server = new MockWebServer()) {
            server.enqueue(
                    new MockResponse()
                            .setBodyDelay(1, TimeUnit.SECONDS)
                            .setBody("{\"success\":false}"));
            assertThat(verifier(server, Duration.ofMillis(150)).verify("token")).isTrue();
            assertThat(metrics.counter("turnstile_unavailable_total").count()).isEqualTo(1);
        }
    }

    @Test
    void requiresExplicitModeInProd() {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("prod", "dev");
        var config = new RateLimitConfiguration();
        assertThatThrownBy(() -> config.turnstileVerifier(environment, metrics, json))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ticketbox.turnstile.mode");
        environment.setActiveProfiles("test");
        assertThat(config.turnstileVerifier(environment, metrics, json))
                .isInstanceOf(FakeTurnstileVerifier.class);
    }

    private CloudflareTurnstileVerifier verifier(MockWebServer server, Duration timeout) {
        return new CloudflareTurnstileVerifier(
                "test-secret",
                metrics.counter("turnstile_unavailable_total"),
                metrics.counter(
                        vn.ticketbox.platform.observability.MetricNames.TURNSTILE_UNAVAILABLE),
                json,
                server.url("/siteverify").uri(),
                timeout);
    }
}
