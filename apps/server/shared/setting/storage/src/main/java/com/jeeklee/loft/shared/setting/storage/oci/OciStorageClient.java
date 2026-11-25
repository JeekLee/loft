package com.jeeklee.loft.shared.setting.storage.oci;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/**
 * The few OCI Object Storage calls {@link OciObjectStore} makes, on one bucket. The production implementation is
 * {@link SdkOciStorageClient} (OCI Java SDK, instance principal); tests use a fake. Any failure is a runtime exception;
 * {@link OciObjectStore} turns it into {@code ObjectStoreException}.
 */
public interface OciStorageClient {

    /** PutObject in one request (never multipart: the uploads policy grants no multipart permissions). */
    void putObject(String key, Path file, String contentType);

    default byte[] readObject(String key) {
        throw new UnsupportedOperationException("Byte reads unavailable");
    }

    /** DeleteObject; a missing object is not an error. */
    void deleteObject(String key);

    /** A pre-authenticated request that can only read {@code objectName} (ObjectRead, no listing). */
    CreatedPar createObjectReadPar(String name, String objectName, Instant expiresAt);

    /** Every PAR on the bucket whose name starts with {@code namePrefix}, all pages. */
    List<ParSummary> listPars(String namePrefix);

    /** Deletes a PAR; a missing one is not an error. */
    void deletePar(String parId);

    /** @param accessUri the path OCI returns ({@code /p/<token>/n/<ns>/b/<bucket>/o/<object>}); a bearer secret */
    record CreatedPar(String id, String accessUri) {
        @Override
        public String toString() {
            return "CreatedPar[id=" + id + ", accessUri=(secret)]";
        }
    }

    record ParSummary(String id, String name, Instant expiresAt) {}
}
