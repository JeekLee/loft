package com.jeeklee.loft.api.config;

import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.actuate.endpoint.SecurityContext;
import org.springframework.boot.actuate.health.AdditionalHealthEndpointPath;
import org.springframework.boot.actuate.health.HealthEndpointGroup;
import org.springframework.boot.actuate.health.HealthEndpointGroups;
import org.springframework.boot.actuate.health.HealthEndpointGroupsPostProcessor;
import org.springframework.boot.actuate.health.HttpCodeStatusMapper;
import org.springframework.boot.actuate.health.StatusAggregator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Until JWT cutover, Redis is an operational prerequisite, not an application dependency. */
@Configuration(proxyBeanMethods = false)
public class RedisHealthConfig {
    @Bean
    static HealthEndpointGroupsPostProcessor redisOutsideAggregateHealth() {
        return groups -> HealthEndpointGroups.of(
                new WithoutRedis(groups.getPrimary()),
                groups.getNames().stream()
                        .collect(Collectors.toMap(
                                Function.identity(), name -> Objects.requireNonNull(groups.get(name)))));
    }

    /** Preserve every primary-group policy except membership of the unused Redis contributor. */
    private record WithoutRedis(HealthEndpointGroup delegate) implements HealthEndpointGroup {
        @Override
        public boolean isMember(String name) {
            return !name.equals("redis") && delegate.isMember(name);
        }

        @Override
        public boolean showComponents(SecurityContext securityContext) {
            return delegate.showComponents(securityContext);
        }

        @Override
        public boolean showDetails(SecurityContext securityContext) {
            return delegate.showDetails(securityContext);
        }

        @Override
        public StatusAggregator getStatusAggregator() {
            return delegate.getStatusAggregator();
        }

        @Override
        public HttpCodeStatusMapper getHttpCodeStatusMapper() {
            return delegate.getHttpCodeStatusMapper();
        }

        @Override
        public @Nullable AdditionalHealthEndpointPath getAdditionalPath() {
            return delegate.getAdditionalPath();
        }
    }
}
