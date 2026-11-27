package com.jeeklee.loft.shared.support.event;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.shared.support.event.contract.IntegrationEventContracts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class ReviewRegressionTest {
    final ObjectMapper mapper = new ObjectMapper();

    public record NullableElements(
            @org.jspecify.annotations.Nullable String[] items) {}

    public record RequiredElements(String[] items) {}

    public enum ProducerKind {
        A,
        B;

        @Override
        public String toString() {
            return "label";
        }
    }

    public enum ConsumerKind {
        A;

        @Override
        public String toString() {
            return "label";
        }
    }

    public record ProducerEnum(ProducerKind kind) {}

    public record ConsumerEnum(ConsumerKind kind) {}

    public enum CustomizedProducer {
        A,
        B;

        @JsonValue
        public String wire() {
            return this == A ? "wire-a" : "wire-b";
        }
    }

    public enum CustomizedConsumer {
        @JsonProperty("wire-a")
        FIRST,
        @JsonProperty("wire-b")
        SECOND
    }

    public enum IncompleteConsumer {
        @JsonProperty("wire-a")
        FIRST
    }

    public record CustomizedSource(CustomizedProducer kind) {}

    public record CustomizedTarget(CustomizedConsumer kind) {}

    public record IncompleteTarget(IncompleteConsumer kind) {}

    public record NullableMatrix(
            @org.jspecify.annotations.Nullable String[][] items) {}

    public record RequiredMatrix(String[][] items) {}

    @Test
    void checksCustomizedWireValuesForEveryConstant() {
        check(CustomizedSource.class, new CustomizedSource(CustomizedProducer.A), CustomizedTarget.class);
        assertThatThrownBy(() -> check(
                        CustomizedSource.class, new CustomizedSource(CustomizedProducer.A), IncompleteTarget.class))
                .hasMessageContaining("Enum mismatch");
    }

    @Test
    void checksNullabilityThroughEveryArrayDimensionAndAllowsNullableConsumers() {
        assertThatThrownBy(() -> check(
                        NullableMatrix.class, new NullableMatrix(new String[][] {{"sample"}}), RequiredMatrix.class))
                .hasMessageContaining("Nullable");
        check(RequiredElements.class, new RequiredElements(new String[] {"sample"}), NullableElements.class);
    }

    @Test
    void rejectsNullableArrayElementsEvenWhenTheSampleContainsNoNull() {
        assertThatThrownBy(() -> check(
                        NullableElements.class, new NullableElements(new String[] {"sample"}), RequiredElements.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Nullable");
    }

    @Test
    void rejectsUnsampledEnumWireValueHiddenByMatchingDisplayStrings() {
        assertThat(mapper.valueToTree(ProducerKind.B).asText()).isEqualTo("B");
        assertThatThrownBy(() -> check(ProducerEnum.class, new ProducerEnum(ProducerKind.A), ConsumerEnum.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Enum mismatch");
    }

    void check(Class<?> producer, Object sample, Class<?> consumer) {
        IntegrationEventContracts.check(
                mapper,
                List.of(new IntegrationEventContracts.Producer("review.fact", 1, producer, sample)),
                List.of(new IntegrationEventContracts.Consumer("review.fact", 1, consumer)));
    }

    @Test
    void recoveredLeasePersistsTheConfiguredJitterForItsIncrementedAttempt() throws Exception {
        UUID eventId = UUID.randomUUID();
        ResultSet row = mock(ResultSet.class);
        when(row.getObject(1, UUID.class)).thenReturn(eventId);
        when(row.getString(2)).thenReturn("review.consumer");
        when(row.getString(3)).thenReturn("RETRY");
        when(row.getString(4)).thenReturn("review.fact");
        when(row.getInt(5)).thenReturn(10);
        var jdbc = new RecoveryJdbc(row);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        try (var policies = mockConstruction(
                EventBackoff.class, (policy, context) -> when(policy.delay(10)).thenReturn(Duration.ofSeconds(123)))) {
            var store = new EventStore(
                    jdbc,
                    mock(EventJson.class),
                    mock(EventRegistry.class),
                    EventProperties.defaults(),
                    mock(EventMetrics.class),
                    manager);
            assertThat(store.claim()).isEmpty();
            verify(policies.constructed().getFirst()).delay(10);
            assertThat(jdbc.delays)
                    .singleElement()
                    .satisfies(arguments -> assertThat(arguments).containsExactly(123000L, eventId, "review.consumer"));
        }
    }

    static class RecoveryJdbc extends JdbcTemplate {
        final ResultSet expired;
        final List<List<Object>> delays = new ArrayList<>();

        RecoveryJdbc(ResultSet expired) {
            this.expired = expired;
        }

        @Override
        public <T> List<T> query(
                String sql, RowMapper<T> rowMapper, @org.jspecify.annotations.Nullable Object... args) {
            try {
                return sql.contains("LEASE_EXPIRED") ? List.of(rowMapper.mapRow(expired, 0)) : List.of();
            } catch (SQLException error) {
                throw new IllegalStateException(error);
            }
        }

        @Override
        public int update(String sql, @org.jspecify.annotations.Nullable Object... args) {
            if (sql.contains("next_attempt_at")) delays.add(Arrays.asList(args));
            return 1;
        }
    }
}
