package com.jeeklee.loft.upload.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.upload.application.service.UploadIdGenerator;
import com.jeeklee.loft.upload.application.service.UploadMeta;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.testing.InMemoryUploadRepository;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.upload.application.testing.StubMp3Probe;
import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.oracle.bmc.ClientConfiguration;
import com.oracle.bmc.objectstorage.model.CreatePreauthenticatedRequestDetails;
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest;
import com.oracle.bmc.retrier.RetryConfiguration;
import com.oracle.bmc.waiter.WaiterConfiguration;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionOperations;

/**
 * The SDK client's request shapes and its failure budget (review P3 I1, Ruling R34): an OCI outage must end as
 * {@code UPL-008} well before Cloudflare's 100 s origin timeout, never after the SDK default of 8 attempts / 600 s.
 */
class SdkOciStorageClientTest {

    @Test
    void anUnavailableMetadataEndpointReturnsUpl008WithinTheRequestBudget(@TempDir Path staging) throws Exception {
        HttpServer endpoint = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        endpoint.createContext("/", exchange -> {
            if (exchange.getRequestURI().getPath().endsWith("/region")) {
                byte[] body = "ap-chuncheon-1".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } else {
                exchange.sendResponseHeaders(503, -1);
            }
            exchange.close();
        });
        endpoint.start();
        try {
            Clock clock = Clock.systemUTC();
            SdkOciStorageClient client = new SdkOciStorageClient(
                    "ns",
                    "b",
                    clock,
                    SdkOciStorageClient.instancePrincipal(
                            "ap-chuncheon-1",
                            "http://127.0.0.1:" + endpoint.getAddress().getPort() + "/opc/v2/"));
            OciObjectStore objects = new OciObjectStore(client, URI.create("https://example.test"), clock);
            var service = new UploadService(
                    new InMemoryUploadRepository(),
                    objects,
                    new com.jeeklee.loft.upload.application.testing.InMemoryObjectWriteJournal(),
                    new StubMp3Probe(),
                    new UploadIdGenerator(clock, new SplittableRandom(7)),
                    event -> {},
                    clock,
                    TransactionOperations.withoutTransaction(),
                    staging);
            long started = System.nanoTime();
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    Duration.ofSeconds(12),
                    () -> assertThatThrownBy(() -> service.upload(
                                    new MemberId("0190a000-0000-7000-8000-0000000000aa"),
                                    new ByteArrayInputStream(Mp3Fixtures.cbr(10)),
                                    "a.mp3",
                                    UploadMeta.empty(),
                                    null))
                            .isInstanceOfSatisfying(
                                    AbstractException.class,
                                    failure -> assertThat(failure.errorCode().getCode())
                                            .isEqualTo("UPL-008")));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
        } finally {
            endpoint.stop(0);
        }
    }

    @Test
    void readParsAreObjectReadOnOneObjectWithoutListing() {
        Instant expires = Instant.parse("2026-11-05T11:00:00Z");

        CreatePreauthenticatedRequestDetails details =
                SdkOciStorageClient.readParDetails("loft-media-x", "uploads/a/b.mp3", expires);

        assertThat(details.getAccessType()).isEqualTo(CreatePreauthenticatedRequestDetails.AccessType.ObjectRead);
        assertThat(details.getObjectName()).isEqualTo("uploads/a/b.mp3");
        assertThat(details.getName()).isEqualTo("loft-media-x");
        assertThat(details.getTimeExpires()).isEqualTo(Date.from(expires));
        assertThat(details.getBucketListingAction()).isEqualTo(PreauthenticatedRequest.BucketListingAction.Deny);
    }

    @Test
    void apiCallsHaveShortTimeoutsAndAtMostThreeAttemptsWithinAboutTenSeconds() {
        ClientConfiguration api = OciClientSettings.apiCalls();

        assertThat(api.getConnectionTimeoutMillis()).isEqualTo(2_000);
        assertThat(api.getReadTimeoutMillis()).isEqualTo(3_000);
        RetryConfiguration retry = api.getRetryConfiguration();
        assertThat(retry).isNotSameAs(RetryConfiguration.SDK_DEFAULT_RETRY_CONFIGURATION);
        assertThat(retry.getTerminationStrategy()).isInstanceOf(OciClientSettings.BoundedTermination.class);
        OciClientSettings.BoundedTermination stop =
                (OciClientSettings.BoundedTermination) retry.getTerminationStrategy();
        assertThat(stop.maxAttempts()).isEqualTo(3);
        assertThat(stop.maxElapsed()).isEqualTo(Duration.ofSeconds(5));
        // No retry starts once 5 s have passed and one attempt is at most connect + read = 5 s (+ 250 ms pause), so a
        // call that hangs on every attempt still ends within ~10 s; quick 5xx/429 answers get all three attempts.
        assertThat(OciClientSettings.worstCaseApiCall()).isLessThanOrEqualTo(Duration.ofMillis(10_500));
    }

    @Test
    void putsAreOneAttemptWithALongerButBoundedReadTimeout() {
        ClientConfiguration put = OciClientSettings.puts();

        assertThat(put.getConnectionTimeoutMillis()).isEqualTo(5_000);
        assertThat(put.getReadTimeoutMillis()).isEqualTo(30_000);
        // The body is a file stream that cannot be rewound, so a retry could not resend it.
        assertThat(put.getRetryConfiguration()).isSameAs(RetryConfiguration.NO_RETRY_CONFIGURATION);
        assertThat(Duration.ofMillis(put.getConnectionTimeoutMillis() + put.getReadTimeoutMillis()))
                .isLessThan(Duration.ofSeconds(100));
    }

    @Test
    void theTerminationStopsAfterThreeAttemptsOrFiveSeconds() {
        OciClientSettings.BoundedTermination stop = new OciClientSettings.BoundedTermination(3, Duration.ofSeconds(5));

        assertThat(stop.shouldStop(1, 0)).isFalse();
        assertThat(stop.shouldStop(2, 4_999)).isFalse();
        assertThat(stop.shouldStop(3, 100)).isTrue();
        assertThat(stop.shouldStop(1, 5_000)).isTrue();

        WaiterConfiguration.WaitContext context = new WaiterConfiguration.WaitContext(System.currentTimeMillis());
        context.incrementAttempts();
        context.incrementAttempts();
        assertThat(stop.shouldTerminate(context)).isFalse();
        context.incrementAttempts();
        assertThat(stop.shouldTerminate(context)).isTrue();
    }

    @Test
    void aFailedClientBuildIsNotRetriedForThirtySeconds() {
        OciObjectStoreTest.MutableClock clock =
                new OciObjectStoreTest.MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
        AtomicInteger builds = new AtomicInteger();
        SdkOciStorageClient client = new SdkOciStorageClient("ns", "b", clock, () -> {
            builds.incrementAndGet();
            throw new IllegalStateException("no instance metadata");
        });

        assertThatThrownBy(() -> client.deleteObject("k")).hasMessageContaining("no instance metadata");
        assertThatThrownBy(() -> client.deleteObject("k"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OCI client unavailable")
                .hasRootCauseMessage("no instance metadata");
        clock.advance(Duration.ofSeconds(29));
        assertThatThrownBy(() -> client.deleteObject("k")).hasMessageContaining("OCI client unavailable");
        assertThat(builds).hasValue(1);

        clock.advance(Duration.ofSeconds(1));
        assertThatThrownBy(() -> client.deleteObject("k")).hasMessageContaining("no instance metadata");
        assertThat(builds).hasValue(2);
        assertThat(client.started()).isFalse();
    }
}
