package com.jeeklee.loft.shared.setting.storage.oci;

import com.oracle.bmc.auth.InstancePrincipalsAuthenticationDetailsProvider;
import com.oracle.bmc.auth.ProvidesConfigurableRefresh;
import com.oracle.bmc.auth.SessionKeySupplier;
import com.oracle.bmc.auth.internal.FederationClient;
import com.oracle.bmc.http.ClientConfigurator;
import com.oracle.bmc.http.client.StandardClientProperties;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Bound IMDS discovery/certificate reads and every token refresh, including the SDK's internal retry sleeps.
 * SDK 3.97.2's federation client uses three attempts; certificate reads can sleep 30 seconds between attempts.
 * Interrupt that work at the deadline rather than allowing authentication to consume the storage-call budget.
 */
public final class BoundedInstancePrincipalBuilder
        extends InstancePrincipalsAuthenticationDetailsProvider.InstancePrincipalsAuthenticationDetailsProviderBuilder {
    static final Duration AUTH_BUDGET = Duration.ofSeconds(5);
    static final Duration CONNECT = Duration.ofMillis(500);
    static final Duration READ = Duration.ofSeconds(1);
    static final ClientConfigurator HTTP_BUDGET =
            builder -> builder.property(StandardClientProperties.CONNECT_TIMEOUT, CONNECT)
                    .property(StandardClientProperties.READ_TIMEOUT, READ);

    BoundedInstancePrincipalBuilder() {
        detectEndpointRetries(0);
        timeoutForEachRetry((int) CONNECT.toMillis());
        federationClientMetadataConfigurator(HTTP_BUDGET);
        federationClientConfigurator(HTTP_BUDGET);
    }

    @Override
    public InstancePrincipalsAuthenticationDetailsProvider build() {
        return bounded(super::build);
    }

    @Override
    protected FederationClient createFederationClient(SessionKeySupplier keys) {
        return new BoundedFederationClient(super.createFederationClient(keys));
    }

    static <T> T bounded(Supplier<T> operation) {
        FutureTask<T> task = new FutureTask<>(operation::get);
        Thread.startVirtualThread(task);
        try {
            return task.get(AUTH_BUDGET.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException("OCI authentication exceeded its budget", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("OCI authentication interrupted", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("OCI authentication failed", cause);
        } finally {
            task.cancel(true);
        }
    }

    record BoundedFederationClient(FederationClient delegate) implements FederationClient, ProvidesConfigurableRefresh {
        @Override
        public String getSecurityToken() {
            return bounded(delegate::getSecurityToken);
        }

        @Override
        public String refreshAndGetSecurityToken() {
            return bounded(delegate::refreshAndGetSecurityToken);
        }

        @Override
        public String getStringClaim(String key) {
            return bounded(() -> delegate.getStringClaim(key));
        }

        @Override
        public String refreshAndGetSecurityTokenIfExpiringWithin(Duration time) {
            return refreshAndGetSecurityTokenIfExpiringWithin(time, true);
        }

        @Override
        public String refreshAndGetSecurityTokenIfExpiringWithin(Duration time, boolean refreshKeys) {
            return bounded(() -> delegate instanceof ProvidesConfigurableRefresh configurable
                    ? configurable.refreshAndGetSecurityTokenIfExpiringWithin(time, refreshKeys)
                    : delegate.refreshAndGetSecurityToken());
        }
    }
}
