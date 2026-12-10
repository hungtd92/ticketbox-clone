package vn.ticketbox.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
            @Value("${ticketbox.auth.audience}") String audience)
            throws GeneralSecurityException, IOException {
        var factory = KeyFactory.getInstance("Ed25519");
        return new JwtIssuer(
                factory.generatePrivate(
                        new PKCS8EncodedKeySpec(readPem(privatePath, "PRIVATE KEY"))),
                factory.generatePublic(new X509EncodedKeySpec(readPem(publicPath, "PUBLIC KEY"))),
                json,
                Clock.systemUTC(),
                issuer,
                audience);
    }

    private static byte[] readPem(Path path, String label) throws IOException {
        String pem = Files.readString(path).strip();
        String start = "-----BEGIN " + label + "-----";
        String end = "-----END " + label + "-----";
        if (!pem.startsWith(start) || !pem.endsWith(end)) {
            throw new IOException("Invalid JWT key PEM");
        }
        return Base64.getDecoder()
                .decode(
                        pem.substring(start.length(), pem.length() - end.length())
                                .replaceAll("\\s", ""));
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
                .addFilterBefore(
                        protection.beforeAuthentication(), BearerTokenAuthenticationFilter.class)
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
                                resource.authenticationEntryPoint(unauthorized)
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
