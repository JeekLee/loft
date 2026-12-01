package com.jeeklee.loft.shared.setting.storage.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.setting.storage.ObjectStore;
import com.jeeklee.loft.shared.setting.storage.local.LocalObjectStore;
import com.jeeklee.loft.shared.setting.storage.oci.OciObjectStore;
import com.jeeklee.loft.shared.setting.storage.oci.SdkOciStorageClient;
import com.jeeklee.loft.shared.setting.storage.scheduler.OciParCleanup;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@code loft.storage.kind} picks the store. {@code local} (default) never touches OCI; {@code oci} needs its
 * namespace, bucket and region or the server does not start, and still makes no OCI call while starting (the instance
 * principal only exists on the VM, so the SDK client is built on first use).
 */
class StorageConfigTest {

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(StorageConfig.class)
            .withBean(Clock.class, Clock::systemUTC);

    @Test
    void localByDefault() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(LocalObjectStore.class);
            assertThat(context).doesNotHaveBean(OciObjectStore.class);
            assertThat(context).doesNotHaveBean(OciParCleanup.class);
        });
    }

    @Test
    void ociWithEverySettingStartsWithoutCallingOci() {
        runner.withPropertyValues(
                        "loft.storage.kind=oci",
                        "loft.storage.oci.namespace=example-namespace",
                        "loft.storage.oci.bucket=example-uploads",
                        "loft.storage.oci.region=ap-chuncheon-1")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ObjectStore.class);
                    assertThat(context).hasSingleBean(OciObjectStore.class);
                    assertThat(context).doesNotHaveBean(LocalObjectStore.class);
                    assertThat(context).hasSingleBean(OciParCleanup.class);
                    assertThat(context.getBean(SdkOciStorageClient.class).started())
                            .isFalse();
                    assertThat(context.getBean(OciObjectStore.class).endpoint())
                            .isEqualTo(URI.create(
                                    "https://example-namespace.objectstorage.ap-chuncheon-1.oci.customer-oci.com"));
                });
    }

    @Test
    void ociHealthUsesBucketMetadataAndHidesItsFailure() {
        var client = org.mockito.Mockito.mock(SdkOciStorageClient.class);
        var properties = new StorageProperties(
                "oci",
                new StorageProperties.Local("", ""),
                new StorageProperties.Oci("ns", "bucket", "ap-chuncheon-1", Duration.ofDays(1), Duration.ofDays(1)));
        var health = new StorageConfig(properties).ociStorageHealth(client);
        assertThat(health.health().getStatus()).isEqualTo(Status.UP);
        org.mockito.Mockito.verify(client).checkBucket();
        org.mockito.Mockito.doThrow(new IllegalStateException("private metadata"))
                .when(client)
                .checkBucket();
        assertThat(health.health().getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.health().getDetails()).isEmpty();
    }

    @Test
    void ociWithoutTheNamespaceStopsTheStartupNamingTheProperty() {
        runner.withPropertyValues(
                        "loft.storage.kind=oci",
                        "loft.storage.oci.bucket=example-uploads",
                        "loft.storage.oci.region=ap-chuncheon-1")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .rootCause()
                            .hasMessageContaining("loft.storage.oci.namespace")
                            .hasMessageContaining("LOFT_STORAGE_OCI_NAMESPACE");
                });
    }

    @Test
    void ociWithoutBucketOrRegionStopsTheStartup() {
        runner.withPropertyValues("loft.storage.kind=oci", "loft.storage.oci.namespace=ns")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .rootCause()
                            .hasMessageContaining("loft.storage.oci.bucket")
                            .hasMessageContaining("loft.storage.oci.region");
                });
    }

    @Test
    void anUnknownKindStopsTheStartup() {
        runner.withPropertyValues("loft.storage.kind=s3").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().hasMessageContaining("loft.storage.kind");
        });
    }
}
