package vn.ticketbox.platform.security;

import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.WellKnownApi;
import vn.ticketbox.api.model.Ed25519Jwk;
import vn.ticketbox.api.model.JwkSet;

@RestController
class JwksController implements WellKnownApi {
    private final JwtIssuer issuer;

    JwksController(JwtIssuer issuer) {
        this.issuer = issuer;
    }

    @Override
    public ResponseEntity<JwkSet> getJwks() {
        var key = issuer.publicJwk();
        return ResponseEntity.ok(
                new JwkSet(
                        List.of(
                                new Ed25519Jwk(
                                        key.get("kty"),
                                        key.get("crv"),
                                        key.get("x"),
                                        key.get("kid"),
                                        key.get("alg"),
                                        key.get("use")))));
    }
}
