package com.jeeklee.loft.upload.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.oracle.bmc.objectstorage.model.CreatePreauthenticatedRequestDetails;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;

/** The PAR request the SDK client sends: read one object, no listing, the given expiry. */
class SdkOciStorageClientTest {

    @Test
    void readParsAreObjectReadOnOneObjectWithoutListing() {
        Instant expires = Instant.parse("2026-11-05T11:00:00Z");

        CreatePreauthenticatedRequestDetails details =
                SdkOciStorageClient.readParDetails("loft-media-x", "uploads/a/b.mp3", expires);

        assertThat(details.getAccessType()).isEqualTo(CreatePreauthenticatedRequestDetails.AccessType.ObjectRead);
        assertThat(details.getObjectName()).isEqualTo("uploads/a/b.mp3");
        assertThat(details.getName()).isEqualTo("loft-media-x");
        assertThat(details.getTimeExpires()).isEqualTo(Date.from(expires));
        assertThat(details.getBucketListingAction())
                .isIn(null, com.oracle.bmc.objectstorage.model.PreauthenticatedRequest.BucketListingAction.Deny);
    }
}
