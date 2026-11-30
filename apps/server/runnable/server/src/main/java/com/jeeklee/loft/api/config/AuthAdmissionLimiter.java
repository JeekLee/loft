package com.jeeklee.loft.api.config;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Strictly bounded sliding TTL budgets; refused calls do not extend TTL. */
public final class AuthAdmissionLimiter {
    public enum Route {
        GOOGLE_START(10),
        GOOGLE_CALLBACK(20),
        REFRESH(60);
        private final int permits;

        Route(int permits) {
            this.permits = permits;
        }
    }

    private record Key(String scope, String value) {}

    private final Clock clock;
    private final int capacity;
    private final java.util.List<Network> trustedProxies;
    private final Map<String, java.util.LinkedHashMap<Key, ArrayDeque<Long>>> scopes = new HashMap<>();

    public AuthAdmissionLimiter(Clock clock, int capacity, Set<String> trustedProxies) {
        if (capacity < 1) throw new IllegalArgumentException("capacity");
        this.clock = clock;
        this.capacity = capacity;
        this.trustedProxies = trustedProxies.stream().map(Network::parse).toList();
    }

    /** Caller must supply ORIGINAL socket peer, before any forwarding-header wrapper. */
    public int acquireIp(Route route, String peer, String forwardedFor) {
        String ip;
        try {
            ip = clientIp(peer, forwardedFor);
        } catch (IllegalArgumentException ignored) {
            return 60;
        }
        return acquire(new Key(route.name(), subnet(ip)), route.permits);
    }

    /** Only invoke AFTER opaque bearer digest/generation verification; never trust a cookie fid alone. */
    public int acquireVerifiedFamily(UUID family) {
        return acquire(new Key("FAMILY", family.toString()), 10);
    }

    /** Returns Retry-After seconds, zero when admitted. One monitor makes capacity exact. */
    private synchronized int acquire(Key key, int permits) {
        long now = clock.millis();
        var windows = scopes.computeIfAbsent(key.scope(), ignored -> new java.util.LinkedHashMap<>(16, 0.75f, true));
        ArrayDeque<Long> queue = windows.get(key);
        if (queue == null) {
            if (windows.size() >= capacity) {
                var entries = windows.entrySet().iterator();
                var survivors = new java.util.ArrayList<Map.Entry<Key, ArrayDeque<Long>>>();
                for (int scanned = 0; scanned < 64 && entries.hasNext(); scanned++) {
                    var entry = entries.next();
                    trim(entry.getValue(), now);
                    if (!entry.getValue().isEmpty()) survivors.add(Map.entry(entry.getKey(), entry.getValue()));
                    entries.remove();
                }
                // Rotate the bounded scan cursor; a busy first page cannot hide expired later keys forever.
                survivors.forEach(entry -> windows.put(entry.getKey(), entry.getValue()));
            }
            if (windows.size() >= capacity) return 60;
            queue = new ArrayDeque<>();
            windows.put(key, queue);
        }
        trim(queue, now);
        if (queue.size() >= permits) return (int) Math.max(1, (queue.getFirst() + 60000 - now + 999) / 1000);
        queue.addLast(now);
        return 0;
    }

    private static void trim(ArrayDeque<Long> queue, long now) {
        while (!queue.isEmpty() && queue.getFirst() <= now - 60000) queue.removeFirst();
    }

    String clientIp(String peer, String forwardedFor) {
        String current = literal(peer);
        if (!trusted(current) || forwardedFor.isBlank()) return current;
        if (forwardedFor.length() > 2048) throw new IllegalArgumentException("forwarded chain");
        String[] chain = forwardedFor.split(",", -1);
        if (chain.length > 32) throw new IllegalArgumentException("forwarded chain");
        for (int index = chain.length - 1; index >= 0 && trusted(current); index--) {
            current = literal(chain[index].trim());
        }
        return current;
    }

    private boolean trusted(String address) {
        return trustedProxies.stream().anyMatch(network -> network.contains(address));
    }

    private record Network(byte[] address, int bits) {
        static Network parse(String value) {
            String[] parts = value.split("/", -1);
            if (parts.length > 2) throw new IllegalArgumentException("proxy CIDR");
            try {
                byte[] address = InetAddress.getByName(literal(parts[0])).getAddress();
                int bits = parts.length == 1 ? address.length * 8 : Integer.parseInt(parts[1]);
                if (bits < 0 || bits > address.length * 8) throw new IllegalArgumentException("proxy CIDR");
                return new Network(address, bits);
            } catch (UnknownHostException | NumberFormatException failure) {
                throw new IllegalArgumentException("proxy CIDR");
            }
        }

        boolean contains(String value) {
            try {
                byte[] candidate = InetAddress.getByName(value).getAddress();
                if (candidate.length != address.length) return false;
                for (int bit = 0; bit < bits; bit++) {
                    int mask = 1 << (7 - bit % 8);
                    if ((candidate[bit / 8] & mask) != (address[bit / 8] & mask)) return false;
                }
                return true;
            } catch (UnknownHostException failure) {
                return false;
            }
        }
    }

    private static String subnet(String value) {
        if (!value.contains(":")) return value;
        try {
            byte[] bytes = InetAddress.getByName(value).getAddress();
            if (bytes.length == 4) return InetAddress.getByAddress(bytes).getHostAddress();
            java.util.Arrays.fill(bytes, 8, 16, (byte) 0);
            return InetAddress.getByAddress(bytes).getHostAddress() + "/64";
        } catch (UnknownHostException ignored) {
            throw new IllegalArgumentException("IP literal");
        }
    }

    private static String literal(String value) {
        int zone = value.indexOf("%");
        if (zone >= 0) {
            if (!value.substring(zone + 1).matches("[A-Za-z0-9_.-]{1,32}"))
                throw new IllegalArgumentException("IP zone");
            value = value.substring(0, zone);
        }
        // No DNS lookups: only numeric address literals, no zones, ports, or names.
        if (value.contains(":")) {
            if (!value.matches("[0-9a-fA-F:.]+")) throw new IllegalArgumentException("IP literal");
            try {
                return InetAddress.getByName(value).getHostAddress();
            } catch (UnknownHostException ignored) {
                throw new IllegalArgumentException("IP literal");
            }
        }
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) throw new IllegalArgumentException("IP literal");
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255)
                throw new IllegalArgumentException("IP literal");
        }
        return value;
    }
}
