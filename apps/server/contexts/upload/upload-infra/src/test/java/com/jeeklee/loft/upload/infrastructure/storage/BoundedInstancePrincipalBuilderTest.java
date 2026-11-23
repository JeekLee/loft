package com.jeeklee.loft.upload.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oracle.bmc.auth.SessionKeySupplier;
import com.oracle.bmc.auth.X509CertificateSupplier;
import com.oracle.bmc.auth.internal.X509FederationClient;
import com.oracle.bmc.http.client.HttpClientBuilder;
import com.oracle.bmc.http.client.StandardClientProperties;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPrivateKey;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BoundedInstancePrincipalBuilderTest {
    @Test
    void metadataAndFederationHttpHaveExplicitTimeouts() {
        HttpClientBuilder http = mock(HttpClientBuilder.class, org.mockito.Mockito.RETURNS_SELF);
        BoundedInstancePrincipalBuilder.HTTP_BUDGET.customizeClient(http);
        verify(http).property(StandardClientProperties.CONNECT_TIMEOUT, Duration.ofMillis(500));
        verify(http).property(StandardClientProperties.READ_TIMEOUT, Duration.ofSeconds(1));
    }

    @Test
    void aRealFederationEndpointThatNeverAnswersIsBoundedOnInitialTokenAndRefresh() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer endpoint = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        endpoint.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
        endpoint.createContext("/", exchange -> {
            requests.incrementAndGet();
            // A stalled auth service: retain the exchange until the test stops the server.
        });
        endpoint.start();
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            var pair = generator.generateKeyPair();
            X509Certificate cert = mock(X509Certificate.class);
            when(cert.getEncoded()).thenReturn(new byte[] {1, 2, 3});
            X509CertificateSupplier supplier = mock(X509CertificateSupplier.class);
            when(supplier.getCertificateAndKeyPair())
                    .thenReturn(new X509CertificateSupplier.CertificateAndPrivateKeyPair(
                            cert, (RSAPrivateKey) pair.getPrivate()));
            SessionKeySupplier keys = mock(SessionKeySupplier.class);
            when(keys.getKeyPair()).thenReturn(pair);
            var federation = new X509FederationClient(
                    "http://127.0.0.1:" + endpoint.getAddress().getPort(),
                    "test-tenancy",
                    supplier,
                    keys,
                    Set.of(),
                    BoundedInstancePrincipalBuilder.HTTP_BUDGET,
                    List.of(),
                    com.oracle.bmc.util.CircuitBreakerUtils.getNoCircuitBreakerConfiguration());
            var bounded = new BoundedInstancePrincipalBuilder.BoundedFederationClient(federation);
            for (Runnable operation : List.<Runnable>of(
                    bounded::getSecurityToken,
                    bounded::refreshAndGetSecurityToken,
                    () -> bounded.refreshAndGetSecurityTokenIfExpiringWithin(Duration.ofMinutes(1), false))) {
                long started = System.nanoTime();
                assertThatThrownBy(operation::run).isInstanceOf(RuntimeException.class);
                assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
            }
            assertThat(requests.get()).isGreaterThanOrEqualTo(3);
        } finally {
            endpoint.stop(0);
        }
    }
}
