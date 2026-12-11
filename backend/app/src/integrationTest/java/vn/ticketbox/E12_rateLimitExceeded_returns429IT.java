package vn.ticketbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import vn.ticketbox.platform.ratelimit.RequestProtection;
import vn.ticketbox.platform.security.JwtIssuer;

@AutoConfigureMockMvc
@SpringBootTest(
        properties = {
            "ticketbox.ratelimit.otp-request-ip=2",
            "ticketbox.ratelimit.queue-join-ip=3",
            "ticketbox.ratelimit.queue-join-user=1",
            "ticketbox.ratelimit.default-ip=1",
            "MOCK_PAYMENT_SECRET=test-payment-secret"
        })
class E12_rateLimitExceeded_returns429IT extends QueueIntegrationFixture {
    private static final String OTP = "/api/v1/auth/otp/request";
    private static final String WEBHOOK = "/api/v1/payments/mock/webhook";

    @Autowired MockMvc mvc;
    @Autowired JwtIssuer tokens;
    @Autowired RequestProtection protection;
    @Autowired MeterRegistry metrics;
    @Autowired ObjectMapper json;
    @MockitoBean JavaMailSender mail;
    @MockitoSpyBean StringRedisTemplate scripts;

    @Test
    void E12_oneIpBucketAllowsExactlyItsBurstAcross200VirtualThreads() throws Exception {
        var start = new CountDownLatch(1);
        var filter = protection.rateLimit();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var responses = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 200; i++) {
                responses.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    var request =
                                            new MockHttpServletRequest(
                                                    "POST",
                                                    "/api/v1/showtimes/"
                                                            + showtime
                                                            + "/queue/join");
                                    request.setRemoteAddr("203.0.113.70");
                                    var reply = new MockHttpServletResponse();
                                    filter.doFilter(
                                            request,
                                            reply,
                                            (ignored, response) -> reply.setStatus(204));
                                    return reply.getStatus();
                                }));
            }
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var response : responses) statuses.add(response.get(10, TimeUnit.SECONDS));
            assertThat(statuses).filteredOn(status -> status == 204).hasSize(3);
            assertThat(statuses).filteredOn(status -> status == 429).hasSize(197);
        }
    }

    @Test
    void E12_rejectedUserDoesNotDebitIpAndJoinChecksBothBucketsInOneScript() throws Exception {
        configure(Instant.now().minusSeconds(60));
        UUID user = UUID.randomUUID();
        join(user, "203.0.113.71", "dev-pass").andExpect(MockMvcResultMatchers.status().isOk());
        for (int i = 0; i < 3; i++) limited(join(user, "203.0.113.72", "dev-pass"));
        org.mockito.Mockito.clearInvocations(scripts);
        UUID next = UUID.randomUUID();
        join(next, "203.0.113.72", "dev-pass").andExpect(MockMvcResultMatchers.status().isOk());
        String ipKey = "ratelimit:v2:queue-join:ip:203.0.113.72";
        String userKey = "ratelimit:v2:queue-join:user:" + next;
        var limiterCalls =
                org.mockito.Mockito.mockingDetails(scripts).getInvocations().stream()
                        .filter(
                                call ->
                                        call.getMethod().getName().equals("execute")
                                                && call.getArgument(0) instanceof RedisScript<?>)
                        .map(call -> (List<?>) call.getArgument(1))
                        .filter(keys -> keys.contains(ipKey) || keys.contains(userKey))
                        .toList();
        assertThat(limiterCalls)
                .singleElement()
                .satisfies(keys -> assertThat(keys).isEqualTo(List.of(ipKey, userKey)));
        for (int i = 0; i < 2; i++) {
            join(UUID.randomUUID(), "203.0.113.72", "dev-pass")
                    .andExpect(MockMvcResultMatchers.status().isOk());
        }
        limited(join(UUID.randomUUID(), "203.0.113.72", "dev-pass"));
    }

    @Test
    void E12_returnsRoundedRetryAfterAndSetsFullRefillTtl() throws Exception {
        var filter = protection.rateLimit();
        var first = new MockHttpServletResponse();
        var second = new MockHttpServletResponse();
        filter.doFilter(
                defaultRequest("203.0.113.73"), first, (request, response) -> first.setStatus(204));
        filter.doFilter(
                defaultRequest("203.0.113.73"),
                second,
                (request, response) -> second.setStatus(204));
        assertThat(first.getStatus()).isEqualTo(204);
        assertThat(second.getStatus()).isEqualTo(429);
        assertThat(second.getHeader("Retry-After")).isEqualTo("60");
        assertThat(redis.getExpire("ratelimit:v2:default:ip:203.0.113.73", TimeUnit.MILLISECONDS))
                .isBetween(59000L, 60000L);
    }

    @Test
    void E12_bucketExpiresAfterItsFullRefillPeriod() throws Exception {
        var script = RedisScript.of(new ClassPathResource("redis/ratelimit.lua"), List.class);
        String key = "ratelimit:v2:test:" + UUID.randomUUID();
        assertThat(redis.execute(script, List.of(key), "1", "500", "1", "1"))
                .containsExactly(1L, 0L, 0L);
        assertThat(redis.getExpire(key, TimeUnit.MILLISECONDS)).isBetween(250L, 500L);
        assertThat(redis.execute(script, List.of(key), "1", "500", "1", "1"))
                .containsExactly(0L, 1L, 1L);
        var until = Instant.now().plusSeconds(2);
        while (Boolean.TRUE.equals(redis.hasKey(key)) && Instant.now().isBefore(until)) {
            Thread.sleep(25);
        }
        assertThat(redis.hasKey(key)).isFalse();
        assertThat(redis.execute(script, List.of(key), "1", "500", "1", "1"))
                .containsExactly(1L, 0L, 0L);
    }

    @Test
    void limitsOtpByIpAndQueueJoinByUser() throws Exception {
        otp("203.0.113.11", "dev-pass").andExpect(MockMvcResultMatchers.status().isAccepted());
        otp("203.0.113.11", "dev-pass").andExpect(MockMvcResultMatchers.status().isAccepted());
        limited(otp("203.0.113.11", "dev-pass"));
        otp("203.0.113.12", "dev-pass").andExpect(MockMvcResultMatchers.status().isAccepted());

        configure(Instant.now().minusSeconds(60));
        UUID user = UUID.randomUUID();
        join(user, "203.0.113.31", "dev-pass").andExpect(MockMvcResultMatchers.status().isOk());
        limited(join(user, "203.0.113.32", "dev-pass"));
        join(UUID.randomUUID(), "203.0.113.32", "dev-pass")
                .andExpect(MockMvcResultMatchers.status().isOk());
    }

    @Test
    void verifiesTurnstileOnOtpAndQueueJoin() throws Exception {
        captchaFailed(otp("203.0.113.21", null));
        captchaFailed(otp("203.0.113.21", "dev-fail"));
        otp("203.0.113.22", "dev-pass").andExpect(MockMvcResultMatchers.status().isAccepted());

        configure(Instant.now().minusSeconds(60));
        captchaFailed(join(UUID.randomUUID(), "203.0.113.33", null));
        captchaFailed(join(UUID.randomUUID(), "203.0.113.33", "dev-fail"));
        join(UUID.randomUUID(), "203.0.113.33", "dev-pass")
                .andExpect(MockMvcResultMatchers.status().isOk());
    }

    @Test
    void trustsForwardedForOnlyFromConfiguredProxies() throws Exception {
        mvc.perform(catalog("203.0.113.41").header("X-Forwarded-For", "198.51.100.1"))
                .andExpect(MockMvcResultMatchers.status().isOk());
        limited(mvc.perform(catalog("203.0.113.41").header("X-Forwarded-For", "198.51.100.2")));

        mvc.perform(catalog("127.0.0.1").header("X-Forwarded-For", "198.51.100.1, ::1"))
                .andExpect(MockMvcResultMatchers.status().isOk());
        mvc.perform(catalog("127.0.0.1").header("X-Forwarded-For", "198.51.100.2, ::1"))
                .andExpect(MockMvcResultMatchers.status().isOk());
        limited(
                mvc.perform(
                        catalog("127.0.0.1")
                                .header("X-Forwarded-For", "198.51.100.3, 198.51.100.1, ::1")));
    }

    @Test
    void limitsUnauthenticatedRequestsAndSharesBucketsAcrossFilterInstances() throws Exception {
        var first = protection.rateLimit();
        var second = protection.rateLimit();
        var firstResponse = new MockHttpServletResponse();
        var secondResponse = new MockHttpServletResponse();
        first.doFilter(
                defaultRequest("203.0.113.51"),
                firstResponse,
                (request, response) -> firstResponse.setStatus(204));
        second.doFilter(
                defaultRequest("203.0.113.51"),
                secondResponse,
                (request, response) -> secondResponse.setStatus(204));
        assertThat(firstResponse.getStatus()).isEqualTo(204);
        assertThat(secondResponse.getStatus()).isEqualTo(429);

        var unauthorized =
                get("/api/v1/me")
                        .with(
                                request -> {
                                    request.setRemoteAddr("203.0.113.52");
                                    return request;
                                });
        mvc.perform(unauthorized).andExpect(MockMvcResultMatchers.status().isUnauthorized());
        limited(mvc.perform(unauthorized));
    }

    @Test
    void requestPassesWhenRedisIsPaused() throws Exception {
        var counter = metrics.counter("ratelimit_failopen_total");
        double before = counter.count();
        var response = new MockHttpServletResponse();
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            protection
                    .rateLimit()
                    .doFilter(
                            defaultRequest("203.0.113.61"),
                            response,
                            (request, reply) -> response.setStatus(204));
            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(counter.count()).isEqualTo(before + 1);
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }

    @Test
    void webhookAndHealthAndJwksAreExempt() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(MockMvcResultMatchers.status().isUnauthorized());
            mvc.perform(get("/healthz")).andExpect(MockMvcResultMatchers.status().isOk());
            var response = new org.springframework.mock.web.MockHttpServletResponse();
            var request =
                    new org.springframework.mock.web.MockHttpServletRequest(
                            "GET", "/actuator/health");
            protection
                    .rateLimit()
                    .doFilter(request, response, (ignored, reply) -> response.setStatus(204));
            assertThat(response.getStatus()).isEqualTo(204);
            mvc.perform(get("/.well-known/jwks.json"))
                    .andExpect(MockMvcResultMatchers.status().isOk());
        }
    }

    private ResultActions otp(String remote, String captcha) throws Exception {
        return mvc.perform(
                command(OTP, remote, captcha)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                json.writeValueAsString(
                                        java.util.Map.of(
                                                "email", UUID.randomUUID() + "@example.com"))));
    }

    private ResultActions join(UUID user, String remote, String captcha) throws Exception {
        return mvc.perform(
                command("/api/v1/showtimes/" + showtime + "/queue/join", remote, captcha)
                        .header("Authorization", "Bearer " + tokens.issue(user, "buyer")));
    }

    private static MockHttpServletRequestBuilder command(
            String path, String remote, String captcha) {
        var builder =
                post(path)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .with(
                                request -> {
                                    request.setRemoteAddr(remote);
                                    return request;
                                });
        if (captcha != null) builder.header("X-Turnstile-Token", captcha);
        return builder;
    }

    private static MockHttpServletRequestBuilder catalog(String remote) {
        return get("/api/v1/events")
                .with(
                        request -> {
                            request.setRemoteAddr(remote);
                            return request;
                        });
    }

    private static MockHttpServletRequest defaultRequest(String remote) {
        var request = new MockHttpServletRequest("GET", "/api/v1/events");
        request.setRemoteAddr(remote);
        return request;
    }

    private void limited(ResultActions result) throws Exception {
        result.andExpect(MockMvcResultMatchers.status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("rate_limited"))
                .andExpect(
                        response -> {
                            var reply = response.getResponse();
                            int seconds = Integer.parseInt(reply.getHeader("Retry-After"));
                            assertThat(seconds).isPositive();
                            assertThat(
                                            json.readTree(reply.getContentAsString())
                                                    .path("retryAfterSeconds")
                                                    .asInt())
                                    .isEqualTo(seconds);
                        });
    }

    private static void captchaFailed(ResultActions result) throws Exception {
        result.andExpect(MockMvcResultMatchers.status().isForbidden())
                .andExpect(jsonPath("$.code").value("captcha_failed"));
    }
}
