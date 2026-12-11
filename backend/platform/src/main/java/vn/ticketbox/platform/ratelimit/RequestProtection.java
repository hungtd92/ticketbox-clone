package vn.ticketbox.platform.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.util.UrlPathHelper;
import vn.ticketbox.platform.observability.MetricNames;
import vn.ticketbox.platform.ratelimit.RateLimitProperties.Rule;
import vn.ticketbox.platform.ratelimit.RedisRateLimiter.Bucket;

public final class RequestProtection {
    private static final String OTP_REQUEST = "/api/v1/auth/otp/request";
    private static final String OTP_VERIFY = "/api/v1/auth/otp/verify";
    private static final String WEBHOOK = "/api/v1/payments/mock/webhook";
    private static final Pattern QUEUE_JOIN = Pattern.compile("/api/v1/showtimes/[^/]+/queue/join");
    private static final Pattern QUEUE_STATUS = Pattern.compile("/api/v1/queue/[^/]+");
    private static final Pattern HOLDS = Pattern.compile("/api/v1/holds(?:/[^/]+)?");
    private static final Pattern ORDERS = Pattern.compile("/api/v1/orders(?:/[^/]+)?");

    private final Rule otpRequest;
    private final Rule otpVerify;
    private final Rule joinIp;
    private final Rule joinUser;
    private final Rule statusIp;
    private final Rule statusUser;
    private final Rule holds;
    private final Rule orders;
    private final Rule defaultIp;
    private final ClientIpResolver ips;
    private final RedisRateLimiter limiter;
    private final TurnstileVerifier turnstile;
    private final ObjectMapper json;
    private final MeterRegistry metrics;

    RequestProtection(
            RateLimitProperties properties,
            RedisRateLimiter limiter,
            TurnstileVerifier turnstile,
            ObjectMapper json,
            MeterRegistry metrics) {
        Duration minute = Duration.ofMinutes(1);
        Duration tenMinutes = Duration.ofMinutes(10);
        otpRequest = new Rule("otp-request:ip", properties.otpRequestIp(), tenMinutes);
        otpVerify = new Rule("otp-verify:ip", properties.otpVerifyIp(), tenMinutes);
        joinIp = new Rule("queue-join:ip", properties.queueJoinIp(), minute);
        joinUser = new Rule("queue-join:user", properties.queueJoinUser(), minute);
        statusIp = new Rule("queue-status:ip", properties.queueStatusIp(), minute);
        statusUser = new Rule("queue-status:user", properties.queueStatusUser(), minute);
        holds = new Rule("holds:user", properties.holdsUser(), minute);
        orders = new Rule("orders:user", properties.ordersUser(), minute);
        defaultIp = new Rule("default:ip", properties.defaultIp(), minute);
        ips = new ClientIpResolver(properties.trustedProxies());
        this.limiter = limiter;
        this.turnstile = turnstile;
        this.json = json;
        this.metrics = metrics;
    }

    public Filter rateLimit() {
        return (request, response, chain) -> {
            if (allow((HttpServletRequest) request, (HttpServletResponse) response)) {
                chain.doFilter(request, response);
            }
        };
    }

    public boolean allow(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String method = request.getMethod();
        String path = path(request);
        Rule ip = ipRule(method, path);
        Rule user = userRule(method, path);
        var buckets = new ArrayList<Bucket>(2);
        if (ip != null) buckets.add(new Bucket(ip, ips.resolve(request)));
        if (user != null
                && SecurityContextHolder.getContext().getAuthentication()
                        instanceof JwtAuthenticationToken jwt) {
            buckets.add(new Bucket(user, jwt.getToken().getSubject()));
        }
        if (buckets.isEmpty()) return true;
        var rejection = limiter.consume(buckets);
        if (rejection == null) return true;
        metrics.counter(MetricNames.RATE_LIMIT, "rule", rejection.rule().name()).increment();
        write(
                response,
                HttpStatus.TOO_MANY_REQUESTS,
                "rate_limited",
                rejection.retryAfterSeconds());
        return false;
    }

    public Filter afterAuthorization() {
        return (request, response, chain) -> {
            var http = (HttpServletRequest) request;
            var reply = (HttpServletResponse) response;
            String path = path(http);
            if (http.getMethod().equals("POST")
                    && (path.equals(OTP_REQUEST) || QUEUE_JOIN.matcher(path).matches())
                    && !turnstile.verify(http.getHeader("X-Turnstile-Token"))) {
                write(reply, HttpStatus.FORBIDDEN, "captcha_failed", 0);
                return;
            }
            chain.doFilter(request, response);
        };
    }

    private Rule ipRule(String method, String path) {
        if (!path.startsWith("/api/") || (method.equals("POST") && path.equals(WEBHOOK)))
            return null;
        if (method.equals("POST")) {
            if (path.equals(OTP_REQUEST)) return otpRequest;
            if (path.equals(OTP_VERIFY)) return otpVerify;
            if (QUEUE_JOIN.matcher(path).matches()) return joinIp;
        }
        if (isQueueStatus(method, path)) return statusIp;
        return defaultIp;
    }

    private Rule userRule(String method, String path) {
        if (method.equals("POST") && QUEUE_JOIN.matcher(path).matches()) return joinUser;
        if (isQueueStatus(method, path)) return statusUser;
        if (HOLDS.matcher(path).matches()) return holds;
        if (ORDERS.matcher(path).matches()) return orders;
        return null;
    }

    private static boolean isQueueStatus(String method, String path) {
        return (method.equals("GET") || method.equals("HEAD"))
                && QUEUE_STATUS.matcher(path).matches();
    }

    private static String path(HttpServletRequest request) {
        return UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    }

    private void write(HttpServletResponse response, HttpStatus status, String code, long seconds)
            throws IOException {
        var problem = ProblemDetail.forStatus(status);
        problem.setProperty("code", code);
        if (seconds > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
            problem.setProperty("retryAfterSeconds", seconds);
        }
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem);
    }
}
