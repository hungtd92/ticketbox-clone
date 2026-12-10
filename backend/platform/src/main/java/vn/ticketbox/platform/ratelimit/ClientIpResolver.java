package vn.ticketbox.platform.ratelimit;

import io.netty.util.NetUtil;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class ClientIpResolver {
    private final Set<String> trustedProxies;

    public ClientIpResolver(List<String> trustedProxies) {
        this.trustedProxies =
                trustedProxies.stream()
                        .map(
                                address -> {
                                    String ip = canonicalIp(address);
                                    if (ip == null)
                                        throw new IllegalArgumentException(
                                                "Invalid trusted proxy IP");
                                    return ip;
                                })
                        .collect(Collectors.toUnmodifiableSet());
    }

    public String resolve(HttpServletRequest request) {
        String remote = canonicalIp(request.getRemoteAddr());
        if (remote == null) return request.getRemoteAddr();
        if (!trustedProxies.contains(remote)) return remote;
        var headers = Collections.list(request.getHeaders("X-Forwarded-For"));
        for (int header = headers.size() - 1; header >= 0; header--) {
            String[] chain = headers.get(header).split(",", -1);
            for (int index = chain.length - 1; index >= 0; index--) {
                String entry = chain[index].strip();
                if (entry.isEmpty()) continue;
                String ip = canonicalIp(entry);
                // Do not cross an invalid hop into a client-controlled part of the chain.
                if (ip == null) return remote;
                if (!trustedProxies.contains(ip)) return ip;
            }
        }
        return remote;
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
