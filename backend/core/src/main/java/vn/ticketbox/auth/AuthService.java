package vn.ticketbox.auth;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import vn.ticketbox.api.model.AuthSession;
import vn.ticketbox.api.model.AuthUser;
import vn.ticketbox.auth.internal.AuthRepository;
import vn.ticketbox.auth.internal.OtpStore;
import vn.ticketbox.platform.id.UuidV7;
import vn.ticketbox.platform.security.JwtIssuer;

@Service
public class AuthService {
    public record BuyerContact(String name, String email) {
        @Override
        public String toString() {
            return "BuyerContact[redacted]";
        }
    }

    public Map<UUID, BuyerContact> buyerContacts(Set<UUID> ids) {
        return repository.buyerContacts(ids);
    }

    @Transactional(readOnly = true)
    public Optional<String> emailFor(UUID userId) {
        return repository.user(userId).map(AuthUser::getEmail);
    }

    static final Duration REFRESH_TTL = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OtpStore otp;
    private final AuthRepository repository;
    private final ApplicationEventPublisher events;
    private final JwtIssuer jwt;
    private final Validator validator;
    private final TransactionTemplate transactions;

    AuthService(
            OtpStore otp,
            AuthRepository repository,
            ApplicationEventPublisher events,
            JwtIssuer jwt,
            Validator validator,
            PlatformTransactionManager transactionManager) {
        this.otp = otp;
        this.repository = repository;
        this.events = events;
        this.jwt = jwt;
        this.validator = validator;
        transactions = new TransactionTemplate(transactionManager);
    }

    @Transactional
    public void request(String rawEmail) {
        String email = normalize(rawEmail);
        events.publishEvent(new OtpRequested(email, otp.request(email)));
    }

    public Session verify(String rawEmail, String code) {
        String email = normalize(rawEmail);
        otp.verify(email, code);
        return transactions.execute(status -> issue(repository.findOrCreateBuyer(email), null));
    }

    public Session refresh(String raw) {
        if (!validRefresh(raw)) {
            throw AuthException.invalidRefresh();
        }
        Session session =
                transactions.execute(
                        status -> {
                            var token = repository.lockTokenFamily(hash(raw)).orElse(null);
                            if (token == null) {
                                return null;
                            }
                            if (token.revoked()) {
                                repository.revokeFamily(token.family());
                                return null;
                            }
                            if (!Instant.now().isBefore(token.expires())) {
                                return null;
                            }
                            repository.revokeToken(token.id());
                            return issue(user(token.userId()), token.family());
                        });
        // Reject outside the transaction so revocation of a reused token's family commits.
        if (session == null) {
            throw AuthException.invalidRefresh();
        }
        return session;
    }

    @Transactional
    public void logout(String raw) {
        if (validRefresh(raw)) {
            repository
                    .lockTokenFamily(hash(raw))
                    .ifPresent(token -> repository.revokeFamily(token.family()));
        }
    }

    public AuthUser user(UUID id) {
        return repository
                .user(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private Session issue(AuthUser user, UUID family) {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        UUID id = UuidV7.next();
        repository.insertToken(
                id,
                user.getId(),
                family == null ? id : family,
                hash(refresh),
                Instant.now().plus(REFRESH_TTL));
        return new Session(
                new AuthSession(
                        jwt.issue(user.getId(), user.getRole().getValue()),
                        JwtIssuer.EXPIRES_IN,
                        user),
                refresh);
    }

    private static boolean validRefresh(String raw) {
        return raw != null && raw.matches("[A-Za-z0-9_-]{43}");
    }

    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String normalize(String email) {
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || !validator.validate(new EmailAddress(normalized)).isEmpty()) {
            throw AuthException.invalidRequest();
        }
        return normalized;
    }

    private record EmailAddress(@Email String value) {}

    record Session(AuthSession body, String refresh) {
        @Override
        public String toString() {
            return "Session";
        }
    }
}
