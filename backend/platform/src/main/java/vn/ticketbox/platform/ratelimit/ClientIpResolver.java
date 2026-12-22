package vn.ticketbox.platform.ratelimit;

import io.netty.util.NetUtil;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.List;
import org.springframework.security.web.util.matcher.IpAddressMatcher;

public final class ClientIpResolver {
    private final List<IpAddressMatcher> trustedProxies;

    public ClientIpResolver(List<String> trustedProxies) {
        this.trustedProxies =
                trustedProxies.stream()
                        .map(
                                address -> {
                                    String[] parts = address.split("/", -1);
                                    String ip = canonicalIp(parts[0]);
                                    if (ip == null || parts.length > 2)
                                        throw new IllegalArgumentException(
                                                "Invalid trusted proxy IP");
                                    if (parts.length == 1) return new IpAddressMatcher(ip);
                                    int bits = Integer.parseInt(parts[1]);
                                    if (bits < 0 || bits > (ip.contains(":") ? 128 : 32))
                                        throw new IllegalArgumentException("Invalid prefix");
                                    return new IpAddressMatcher(ip + "/" + bits);
                                })
                        .toList();
    }

    public String resolve(HttpServletRequest request) {
        String remote = canonicalIp(request.getRemoteAddr());
        if (remote == null) return request.getRemoteAddr();
        if (!trusted(remote)) return remote;
        var headers = Collections.list(request.getHeaders("X-Forwarded-For"));
        for (int header = headers.size() - 1; header >= 0; header--) {
            String[] chain = headers.get(header).split(",", -1);
            for (int index = chain.length - 1; index >= 0; index--) {
                String entry = chain[index].strip();
                if (entry.isEmpty()) continue;
                String ip = canonicalIp(entry);
                // Do not cross an invalid hop into a client-controlled part of the chain.
                if (ip == null) return remote;
                if (!trusted(ip)) return ip;
            }
        }
        return remote;
    }

    private boolean trusted(String ip) {
        return trustedProxies.stream().anyMatch(proxy -> proxy.matches(ip));
    }

    private static String canonicalIp(String address) {
        String input = address.strip();
        if (input.indexOf('%') >= 0 || input.startsWith("[")) return null;
        byte[] bytes = NetUtil.createByteArrayFromIpAddressString(input);
        if (bytes == null) return null;
        try {
            return InetAddress.getByAddress(bytes).getHostAddress();
        } catch (UnknownHostException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
