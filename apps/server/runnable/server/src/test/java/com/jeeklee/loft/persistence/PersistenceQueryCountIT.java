package com.jeeklee.loft.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.library.application.service.LibraryService;
import com.jeeklee.loft.social.application.repository.SocialRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.support.*;
import java.lang.reflect.*;
import java.sql.*;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** Counts JDBC and Hibernate statements alike on the GET library service path and friends lookup. */
@IntegrationTest
@ActiveProfiles("e2e")
@Import(PersistenceQueryCountIT.CountingConfig.class)
class PersistenceQueryCountIT {
    static final ThreadLocal<Integer> COUNT = ThreadLocal.withInitial(() -> 0);

    @Autowired
    LibraryService library;

    @Autowired
    SocialRepository social;

    @Autowired
    com.jeeklee.loft.social.application.service.SocialService socialService;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    UserRepository users;

    @LocalServerPort
    int port;

    @Test
    void libraryGetAndFriendsHaveBoundedStatementCounts() {
        new LoftHttp(port).devLogin("query-count@example.com", "계수");
        UUID owner = UUID.fromString(users.findByGoogleSubject("dev:query-count@example.com")
                .orElseThrow()
                .id()
                .value());
        var folder = library.createFolder(owner, "folder", null);
        library.saveSoundCloud(
                owner,
                new com.jeeklee.loft.library.application.port.LibraryPlayback.Resolved(
                        "https://soundcloud.com/a/b", "count-track", "count", "artist", null),
                120000,
                java.util.List.of(folder.id()));
        new LoftHttp(port).devLogin("query-friend@example.com", "친구");
        UUID friend = UUID.fromString(users.findByGoogleSubject("dev:query-friend@example.com")
                .orElseThrow()
                .id()
                .value());
        jdbc.update(
                "insert into loft.social_friendships(user_low,user_high,created_at) values(least(?::uuid,?::uuid),greatest(?::uuid,?::uuid),now())",
                owner,
                friend,
                owner,
                friend);
        COUNT.set(0);
        assertThat(library.get(owner).folders()).hasSize(1);
        int libraryStatements = COUNT.get();
        COUNT.set(0);
        assertThat(social.friends(new UserId(owner))).containsExactly(new UserId(friend));
        int friendStatements = COUNT.get();
        COUNT.set(0);
        assertThat(socialService.list(new UserId(owner)).friends()).hasSize(1);
        int friendListStatements = COUNT.get();
        System.out.printf(
                "PERSISTENCE_QUERY_COUNTS libraryGet=%d friends=%d friendsList=%d%n",
                libraryStatements, friendStatements, friendListStatements);
        assertThat(friendListStatements).isLessThanOrEqualTo(6);
        assertThat(libraryStatements).isLessThanOrEqualTo(9);
        assertThat(friendStatements).isEqualTo(1);
        COUNT.remove();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class CountingConfig {
        @Bean
        static BeanPostProcessor countStatements() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof DataSource)) return bean;
                    return wrap(bean, DataSource.class);
                }
            };
        }
    }

    static Object wrap(Object target, Class<?> api) {
        return Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[] {api}, (proxy, method, args) -> {
            try {
                Object result = method.invoke(target, args);
                if (result instanceof Connection) return wrap(result, Connection.class);
                if (result instanceof PreparedStatement) return wrap(result, PreparedStatement.class);
                if (method.getName().startsWith("execute")) COUNT.set(COUNT.get() + 1);
                return result;
            } catch (InvocationTargetException ex) {
                throw ex.getCause();
            }
        });
    }
}
