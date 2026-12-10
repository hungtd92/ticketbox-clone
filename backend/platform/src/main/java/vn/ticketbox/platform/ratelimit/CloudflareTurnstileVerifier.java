package vn.ticketbox.platform.ratelimit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class CloudflareTurnstileVerifier implements TurnstileVerifier {
    private static final Logger LOG = LoggerFactory.getLogger(CloudflareTurnstileVerifier.class);

    private final String secret;
    private final Counter unavailable;
    private final Counter ticketboxUnavailable;
    private final ObjectMapper json;
    private final URI endpoint;
    private final Duration timeout;
    private final HttpClient http;

    CloudflareTurnstileVerifier(
            String secret,
            Counter unavailable,
            Counter ticketboxUnavailable,
            ObjectMapper json,
            URI endpoint,
            Duration timeout) {
        this.secret = secret;
        this.unavailable = unavailable;
        this.ticketboxUnavailable = ticketboxUnavailable;
        this.json = json;
        this.endpoint = endpoint;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public boolean verify(String token) {
        if (token == null || token.isBlank() || token.length() > 2048) return false;
        var request =
                HttpRequest.newBuilder(endpoint)
                        .timeout(timeout)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(
                                HttpRequest.BodyPublishers.ofString(
                                        "secret="
                                                + URLEncoder.encode(secret, StandardCharsets.UTF_8)
                                                + "&response="
                                                + URLEncoder.encode(token, StandardCharsets.UTF_8)))
                        .build();
        HttpResponse<String> response;
        var pending = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        try {
            response = pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            pending.cancel(true);
            return unavailable();
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof IOException) return unavailable();
            throw new IllegalStateException("Turnstile request failed", exception);
        } catch (InterruptedException exception) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            return false;
        }
        if (response.statusCode() >= 500 || response.statusCode() == 429) return unavailable();
        if (response.statusCode() != 200) return false;
        try {
            var success = json.readTree(response.body()).path("success");
            return success.isBoolean() && success.booleanValue();
        } catch (JsonProcessingException exception) {
            return false;
        }
    }

    private boolean unavailable() {
        unavailable.increment();
        ticketboxUnavailable.increment();
        LOG.warn("Turnstile siteverify unavailable");
        return true;
    }
}
