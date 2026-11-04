package com.jeeklee.loft.upload.infrastructure.storage;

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
import com.oracle.bmc.objectstorage.requests.ListPreauthenticatedRequestsRequest;
import com.oracle.bmc.objectstorage.requests.PutObjectRequest;
import com.oracle.bmc.objectstorage.responses.ListPreauthenticatedRequestsResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * uploads then answer {@code UPL-008}. A failed first call is retried on the next one.
 */
@Slf4j
class SdkOciStorageClient implements OciStorageClient, DisposableBean {

    private final String namespace;
    private final String bucket;
    private final Region region;
    private @Nullable ObjectStorageClient client;

    SdkOciStorageClient(String namespace, String bucket, String region) {
        this.namespace = namespace;
        this.bucket = bucket;
        this.region = Region.fromRegionId(region);
    }

    synchronized boolean started() {
        return client != null;
    }

    private synchronized ObjectStorageClient client() {
        ObjectStorageClient c = client;
        if (c == null) {
            InstancePrincipalsAuthenticationDetailsProvider auth =
                    InstancePrincipalsAuthenticationDetailsProvider.builder().build();
            c = ObjectStorageClient.builder().region(region).build(auth);
            log.info("OCI Object Storage client ready (bucket {}, region {})", bucket, region.getRegionId());
            client = c;
        }
        return c;
    }

    @Override
    public void putObject(String key, Path file, String contentType) {
        try (InputStream body = Files.newInputStream(file)) {
            client().putObject(PutObjectRequest.builder()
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
    public void deleteObject(String key) {
        try {
            client().deleteObject(DeleteObjectRequest.builder()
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
        PreauthenticatedRequest par = client().createPreauthenticatedRequest(
                        CreatePreauthenticatedRequestRequest.builder()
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
            ListPreauthenticatedRequestsResponse response = client().listPreauthenticatedRequests(
                            ListPreauthenticatedRequestsRequest.builder()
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
            client().deletePreauthenticatedRequest(DeletePreauthenticatedRequestRequest.builder()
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
        ObjectStorageClient c = client;
        if (c != null) {
            c.close();
            client = null;
        }
    }
}
