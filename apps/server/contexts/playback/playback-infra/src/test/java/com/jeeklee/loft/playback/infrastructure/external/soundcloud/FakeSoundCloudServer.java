package com.jeeklee.loft.playback.infrastructure.external.soundcloud;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

/** A local HTTP server standing in for SoundCloud oEmbed / short links: one canned answer, every request recorded. */
final class FakeSoundCloudServer implements AutoCloseable {

    private final HttpServer server;
    private final List<URI> requests = new ArrayList<>();
    private volatile int status = 200;
    private volatile String body = "{}";
    private volatile long delayMs;
    private volatile boolean drip;
    private volatile String location = "";

    FakeSoundCloudServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            synchronized (requests) {
                requests.add(exchange.getRequestURI());
            }
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (!location.isEmpty()) exchange.getResponseHeaders().add("Location", location);
            if (drip) {
                // Headers at once, then the body one byte every 100 ms (a slow-dripping server).
                try {
                    exchange.sendResponseHeaders(status, 0);
                    try (OutputStream out = exchange.getResponseBody()) {
                        for (byte b : bytes) {
                            out.write(b);
                            out.flush();
                            Thread.sleep(100);
                        }
                    }
                } catch (IOException | InterruptedException e) {
                    // The client gave up.
                }
                return;
            }
            try {
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } catch (IOException e) {
                // The client gave up (timeout test).
            }
        });
        server.start();
    }

    void answer(int status, String body) {
        this.status = status;
        this.body = body;
    }

    void redirect(String target) {
        location = target;
    }

    void drip(boolean value) {
        this.drip = value;
    }

    void delay(long ms) {
        this.delayMs = ms;
    }

    URI url(String path) {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
    }

    List<URI> requests() {
        synchronized (requests) {
            return List.copyOf(requests);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
