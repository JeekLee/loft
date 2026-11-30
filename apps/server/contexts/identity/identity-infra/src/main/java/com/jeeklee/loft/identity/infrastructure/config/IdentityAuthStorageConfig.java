package com.jeeklee.loft.identity.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.identity.application.port.*;
import com.jeeklee.loft.identity.infrastructure.dao.JpaAuthAccounts;
import com.jeeklee.loft.identity.infrastructure.repository.*;
import com.jeeklee.loft.identity.infrastructure.repository.jpa.JpaUserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
public class IdentityAuthStorageConfig {
    @Bean
    AuthAccounts authAccounts(JpaUserRepository users) {
        return new JpaAuthAccounts(users);
    }

    @Bean
    RefreshFamilies refreshFamilies(StringRedisTemplate redis, ObjectMapper mapper, SocketLogins sockets) {
        var delegate = new RedisRefreshFamilies(redis, mapper);
        var admission = new AuthMemoryAdmission(redis);
        return new RefreshFamilies() {
            public void create(com.jeeklee.loft.identity.application.dto.RefreshFamily family) {
                admission.requireCapacity();
                delegate.create(family);
            }

            public java.util.Optional<com.jeeklee.loft.identity.application.dto.RefreshFamily> find(String id) {
                return delegate.find(id);
            }

            public boolean verifies(String id, long generation, String digest) {
                return delegate.verifies(id, generation, digest);
            }

            public void rotate(String id, long generation, String digest, String successor) {
                try {
                    delegate.rotate(id, generation, digest, successor);
                } catch (com.jeeklee.loft.shared.exception.AbstractException failure) {
                    if (failure.errorCode() == com.jeeklee.loft.identity.application.enums.AuthErrorCode.REFRESH_REUSED)
                        sockets.closeFamily(id);
                    throw failure;
                }
            }

            public void revokeBearer(String id, long generation, String digest) {
                try {
                    delegate.revokeBearer(id, generation, digest);
                } catch (com.jeeklee.loft.shared.exception.AbstractException failure) {
                    if (failure.errorCode() == com.jeeklee.loft.identity.application.enums.AuthErrorCode.REFRESH_REUSED)
                        sockets.closeFamily(id);
                    throw failure;
                }
                sockets.closeFamily(id);
            }

            public void revoke(String id) {
                delegate.revoke(id);
                sockets.closeFamily(id);
            }
        };
    }

    @Bean
    OAuthContexts oauthContexts(StringRedisTemplate redis, ObjectMapper mapper) {
        var delegate = new RedisOAuthContexts(redis, mapper);
        var admission = new AuthMemoryAdmission(redis);
        return new OAuthContexts() {
            public void create(com.jeeklee.loft.identity.application.dto.OAuthContext context) {
                admission.requireCapacity();
                delegate.create(context);
            }

            public java.util.Optional<com.jeeklee.loft.identity.application.dto.OAuthContext> consumeObserved(
                    String state,
                    String binding,
                    java.util.function.Consumer<com.jeeklee.loft.identity.application.enums.OAuthContextResult>
                            outcome) {
                return delegate.consumeObserved(state, binding, outcome);
            }

            public java.util.Optional<com.jeeklee.loft.identity.application.dto.OAuthContext> consume(
                    String state, String binding) {
                return delegate.consume(state, binding);
            }
        };
    }
}
