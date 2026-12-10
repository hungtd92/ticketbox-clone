package vn.ticketbox.platform.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {
    private final ClientIpResolver resolver =
            new ClientIpResolver(List.of("127.0.0.1", "::1", "192.0.2.10"));

    @Test
    void ignoresForwardedHeadersFromUntrustedRemote() {
        assertThat(resolve("203.0.113.7", "198.51.100.4")).isEqualTo("203.0.113.7");
    }

    @Test
    void processesMultipleHeadersAndTrustedHopsFromRightToLeft() {
        assertThat(resolve("127.0.0.1", "198.51.100.4, 203.0.113.7", "192.0.2.10, ::1"))
                .isEqualTo("203.0.113.7");
    }

    @Test
    void normalizesIpv6AndIpv4MappedAddresses() {
        assertThat(resolve("0:0:0:0:0:0:0:1", "2001:db8::7, ::ffff:192.0.2.10"))
                .isEqualTo("2001:db8:0:0:0:0:0:7");
    }

    @Test
    void fallsBackForEmptyOrMalformedHeader() {
        assertThat(resolve("127.0.0.1", "")).isEqualTo("127.0.0.1");
        assertThat(resolve("127.0.0.1", "203.0.113.7, nonsense")).isEqualTo("127.0.0.1");
        assertThat(resolve("127.0.0.1", "203.0.113.7:80")).isEqualTo("127.0.0.1");
    }

    private String resolve(String remote, String... headers) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        for (String header : headers) request.addHeader("X-Forwarded-For", header);
        return resolver.resolve(request);
    }
}
