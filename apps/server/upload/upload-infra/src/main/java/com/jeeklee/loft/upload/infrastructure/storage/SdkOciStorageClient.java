package com.jeeklee.loft.upload.infrastructure.storage;

import com.jeeklee.loft.upload.application.port.ObjectStore;
import com.oracle.bmc.Region;
import com.oracle.bmc.auth.InstancePrincipalsAuthenticationDetailsProvider;
import com.oracle.bmc.model.BmcException;
import com.oracle.bmc.objectstorage.ObjectStorageClient;
import com.oracle.bmc.objectstorage.model.CreatePreauthenticatedRequestDetails;
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequest;
import com.oracle.bmc.objectstorage.model.PreauthenticatedRequestSummary;
import com.oracle.bmc.objectstorage.requests.CreatePreauthenticatedRequestRequest;
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest;
import com.oracle.bmc.objectstorage.requests.DeletePreauthenticatedRequestRequest;
import com.oracle.bmc.objectstorage.requests.GetObjectRequest;
import com.oracle.bmc.objectstorage.requests.HeadBucketRequest;
import com.oracle.bmc.objectstorage.requests.ListPreauthenticatedRequestsRequest;
import com.oracle.bmc.objectstorage.requests.PutObjectRequest;
import com.oracle.bmc.objectstorage.responses.ListPreauthenticatedRequestsResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.DisposableBean;

/**
 * {@link OciStorageClient} on the OCI Java SDK with the VM's instance principal (no keys; policy {@code
 * loft-prod-app-uploads}, {@code infra/oci/identity.sh}). The instance principal only exists on the VM, so nothing
 * touches OCI until the first call: the server starts (and its health check passes) even when OCI is unreachable, and
 * uploads then answer {@code UPL-008}.
 *
 * <p>Two SDK clients with bounded budgets ({@link OciClientSettings}): one for small API calls, one for puts. A failed
 * build (no instance metadata, IMDS down) is logged once at WARN and not tried again for {@link #REBUILD_AFTER}; calls
 * in that window fail at once instead of each waiting on IMDS behind the build lock (review P3 M2).
 */
@Slf4j
class SdkOciStorageClient implements OciStorageClient, DisposableBean {

    static final Duration REBUILD_AFTER = Duration.ofSeconds(30);

    /** The two SDK clients: {@code api} for PAR and delete calls, {@code put} for PutObject. */
    record Clients(ObjectStorageClient api, ObjectStorageClient put) {}

    /** Builds the clients; the production one authenticates as the instance principal (an IMDS call). */
    @FunctionalInterface
    interface ClientFactory {
        Clients build();
    }

    private final String namespace;
    private final String bucket;
    private final Clock clock;
    private final ClientFactory factory;
    private @Nullable Clients clients;
    private @Nullable RuntimeException lastFailure;
    private @Nullable Instant lastFailureAt;

    SdkOciStorageClient(String namespace, String bucket, Clock clock, ClientFactory factory) {
        this.namespace = namespace;
        this.bucket = bucket;
        this.clock = clock;
        this.factory = factory;
    }

    /** The production factory for {@code region}: instance principal, {@link OciClientSettings} budgets. */
    static ClientFactory instancePrincipal(String region) {
        return instancePrincipal(region, null);
    }

    static ClientFactory instancePrincipal(String region, @Nullable String metadataBaseUrl) {
        Region r = Region.fromRegionId(region);
        return () -> {
            var builder = new BoundedInstancePrincipalBuilder();
            if (metadataBaseUrl != null) {
                builder.metadataBaseUrl(metadataBaseUrl);
            }
            InstancePrincipalsAuthenticationDetailsProvider auth = builder.build();
            ObjectStorageClient api = ObjectStorageClient.builder()
                    .region(r)
                    .configuration(OciClientSettings.apiCalls())
                    .build(auth);
            ObjectStorageClient put = ObjectStorageClient.builder()
                    .region(r)
                    .configuration(OciClientSettings.puts())
                    .build(auth);
            return new Clients(api, put);
        };
    }

    synchronized boolean started() {
        return clients != null;
    }

    private synchronized Clients clients() {
        Clients c = clients;
        if (c != null) {
            return c;
        }
        Instant now = clock.instant();
        RuntimeException failure = lastFailure;
        Instant failedAt = lastFailureAt;
        if (failure != null && failedAt != null && now.isBefore(failedAt.plus(REBUILD_AFTER))) {
            throw new IllegalStateException("OCI client unavailable (failed at " + failedAt + ")", failure);
        }
        try {
            c = factory.build();
        } catch (RuntimeException e) {
            lastFailure = e;
            lastFailureAt = now;
            log.warn(
                    "Could not build the OCI Object Storage client; not retrying for {}: {}",
                    REBUILD_AFTER,
                    e.toString());
            throw e;
        }
        log.info("OCI Object Storage client ready (bucket {})", bucket);
        lastFailure = null;
        lastFailureAt = null;
        clients = c;
        return c;
    }

    /** Bucket HEAD checks the actual instance principal and bucket permission without listing/reading objects. */
    void checkBucket() {
        clients()
                .api()
                .headBucket(HeadBucketRequest.builder()
                        .namespaceName(namespace)
                        .bucketName(bucket)
                        .build());
    }

    @Override
    public void putObject(String key, Path file, String contentType) {
        try (InputStream body = Files.newInputStream(file)) {
            clients()
                    .put()
                    .putObject(PutObjectRequest.builder()
                            .namespaceName(namespace)
                            .bucketName(bucket)
                            .objectName(key)
                            .contentType(contentType)
                            .contentLength(Files.size(file))
                            .putObjectBody(body)
                            .build());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public byte[] readObject(String key) {
        var response = clients()
                .api()
                .getObject(GetObjectRequest.builder()
                        .namespaceName(namespace)
                        .bucketName(bucket)
                        .objectName(key)
                        .build());
        try (InputStream input = response.getInputStream()) {
            byte[] bytes = input.readNBytes(ObjectStore.MAX_IMAGE_BYTES + 1);
            if (bytes.length > ObjectStore.MAX_IMAGE_BYTES) throw new IllegalStateException("Image too large");
            return bytes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void deleteObject(String key) {
        try {
            clients()
                    .api()
                    .deleteObject(DeleteObjectRequest.builder()
                            .namespaceName(namespace)
                            .bucketName(bucket)
                            .objectName(key)
                            .build());
        } catch (BmcException e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
        }
    }

    @Override
    public CreatedPar createObjectReadPar(String name, String objectName, Instant expiresAt) {
        PreauthenticatedRequest par = clients()
                .api()
                .createPreauthenticatedRequest(CreatePreauthenticatedRequestRequest.builder()
                        .namespaceName(namespace)
                        .bucketName(bucket)
                        .createPreauthenticatedRequestDetails(readParDetails(name, objectName, expiresAt))
                        .build())
                .getPreauthenticatedRequest();
        return new CreatedPar(par.getId(), par.getAccessUri());
    }

    /** ObjectRead on exactly one object, listing denied. */
    static CreatePreauthenticatedRequestDetails readParDetails(String name, String objectName, Instant expiresAt) {
        return CreatePreauthenticatedRequestDetails.builder()
                .name(name)
                .objectName(objectName)
                .accessType(CreatePreauthenticatedRequestDetails.AccessType.ObjectRead)
                .bucketListingAction(PreauthenticatedRequest.BucketListingAction.Deny)
                .timeExpires(Date.from(expiresAt))
                .build();
    }

    @Override
    public List<ParSummary> listPars(String namePrefix) {
        List<ParSummary> found = new ArrayList<>();
        String page = null;
        do {
            ListPreauthenticatedRequestsResponse response = clients()
                    .api()
                    .listPreauthenticatedRequests(ListPreauthenticatedRequestsRequest.builder()
                            .namespaceName(namespace)
                            .bucketName(bucket)
                            .page(page)
                            .build());
            for (PreauthenticatedRequestSummary par : response.getItems()) {
                if (par.getName() != null && par.getName().startsWith(namePrefix)) {
                    found.add(new ParSummary(
                            par.getId(), par.getName(), par.getTimeExpires().toInstant()));
                }
            }
            page = response.getOpcNextPage();
        } while (page != null);
        return found;
    }

    @Override
    public void deletePar(String parId) {
        try {
            clients()
                    .api()
                    .deletePreauthenticatedRequest(DeletePreauthenticatedRequestRequest.builder()
                            .namespaceName(namespace)
                            .bucketName(bucket)
                            .parId(parId)
                            .build());
        } catch (BmcException e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
        }
    }

    @Override
    public synchronized void destroy() {
        Clients c = clients;
        if (c != null) {
            c.api().close();
            c.put().close();
            clients = null;
        }
    }
}
