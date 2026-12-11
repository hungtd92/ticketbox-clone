package vn.ticketbox.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import vn.ticketbox.platform.ratelimit.RequestProtection;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {
    @Bean
    JwtIssuer jwtIssuer(
            ObjectMapper json,
            @Value("${ticketbox.auth.private-key}") Path privatePath,
            @Value("${ticketbox.auth.public-key}") Path publicPath,
            @Value("${ticketbox.auth.issuer}") String issuer,
            @Value("${ticketbox.auth.audience}") String audience,
            Environment environment)
            throws GeneralSecurityException, IOException {
        Duration loadLifetime =
                environment.acceptsProfiles(Profiles.of("loadtest"))
                        ? environment.getRequiredProperty(
                                "ticketbox.auth.load-token-lifetime", Duration.class)
                        : Duration.ZERO;
        return JwtIssuer.fromPem(
                privatePath, publicPath, json, Clock.systemUTC(), issuer, audience, loadLifetime);
    }

    @Bean
    SecurityFilterChain security(
            HttpSecurity http, JwtIssuer issuer, ObjectMapper json, RequestProtection protection)
            throws Exception {
        AuthenticationEntryPoint unauthorized =
                (request, response, exception) -> {
                    var problem = ProblemDetail.forStatus(HttpStatus.UNAUTHORIZED);
                    problem.setProperty("code", "http_401");
                    response.setStatus(401);
                    response.setHeader("WWW-Authenticate", "Bearer");
                    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    json.writeValue(response.getOutputStream(), problem);
                };
        // Cookie-authenticated writes require a custom header, which cross-origin forms cannot
        // send.
        return http.csrf(AbstractHttpConfigurer::disable)
                .addFilterAfter(protection.rateLimit(), BearerTokenAuthenticationFilter.class)
                .addFilterAfter(protection.afterAuthorization(), AuthorizationFilter.class)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        routes ->
                                routes.requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/search",
                                                "/api/v1/events",
                                                "/api/v1/events/*",
                                                "/api/v1/showtimes/*/availability",
                                                "/api/v1/showtimes/*/event")
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.POST, "/api/v1/payments/mock/webhook")
                                        .permitAll()
                                        .requestMatchers(
                                                "/healthz",
                                                "/actuator/health",
                                                "/actuator/prometheus",
                                                "/.well-known/jwks.json",
                                                "/api/v1/auth/otp/request",
                                                "/api/v1/auth/otp/verify",
                                                "/api/v1/auth/refresh",
                                                "/api/v1/auth/logout",
                                                "/error")
                                        .permitAll()
                                        .requestMatchers("/api/v1/admin/**")
                                        .hasRole("admin")
                                        .anyRequest()
                                        .authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized))
                .oauth2ResourceServer(
                        resource ->
                                resource.authenticationEntryPoint(
                                                (request, response, exception) -> {
                                                    if (protection.allow(request, response)) {
                                                        unauthorized.commence(
                                                                request, response, exception);
                                                    }
                                                })
                                        .jwt(
                                                jwt ->
                                                        jwt.decoder(issuer::decode)
                                                                .jwtAuthenticationConverter(
                                                                        token ->
                                                                                new JwtAuthenticationToken(
                                                                                        token,
                                                                                        List.of(
                                                                                                new SimpleGrantedAuthority(
                                                                                                        "ROLE_"
                                                                                                                + token
                                                                                                                        .getClaimAsString(
                                                                                                                                "role")))))))
                .build();
    }
}
