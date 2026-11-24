package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.event.StudioDesignChanged;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class StudioDesignServiceTest {
    private final MemberId owner = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    private final MutableClock clock = new MutableClock(Instant.EPOCH);
    private final List<Object> events = new ArrayList<>();
    private final Studios studios = new Studios();
    private final StudioDesignService service =
            new StudioDesignService(transactional(new StudioDesignTransactions(studios, events::add, clock)));

    @Test
    void noOpDoesNotPushOrConsumeCooldownAndChangesPushAfterTenSeconds() {
        assertThat(service.change(owner, StudioDesign.DEFAULT)).isEqualTo(StudioDesign.DEFAULT);
        assertThat(events).isEmpty();
        service.change(owner, StudioDesign.VINYL);
        assertThat(events).containsExactly(new StudioDesignChanged(studios.current.id()));
        service.change(owner, StudioDesign.VINYL);
        assertThat(events).hasSize(1);
        assertThatThrownBy(() -> service.change(owner, StudioDesign.LIVE)).hasMessageContaining("ten seconds");
        clock.advance(Duration.ofSeconds(9));
        assertThatThrownBy(() -> service.change(owner, StudioDesign.LIVE)).hasMessageContaining("ten seconds");
        clock.advance(Duration.ofSeconds(1));
        assertThat(service.change(owner, StudioDesign.LIVE)).isEqualTo(StudioDesign.LIVE);
        assertThat(events).hasSize(2);
    }

    @Test
    void projectionShowsStoredDesign() {
        service.change(owner, StudioDesign.RECORDING);
        assertThat(studios.current.design()).isEqualTo(StudioDesign.RECORDING);
        assertThat(StudioView.of(studios.current).design()).isEqualTo(StudioDesign.RECORDING);
    }

    @Test
    void failedSaveDoesNotConsumeCooldown() {
        studios.fail = true;
        assertThatThrownBy(() -> service.change(owner, StudioDesign.LIVE)).hasMessageContaining("database");
        studios.fail = false;
        assertThat(service.change(owner, StudioDesign.LIVE)).isEqualTo(StudioDesign.LIVE);
    }

    class Studios implements StudioRepository {
        Studio current = Studio.allocate(
                new StudioId("studio"),
                FloorSlot.of(2, 1),
                StudioName.of("방"),
                StudioIntro.of(""),
                owner,
                Instant.EPOCH);
        boolean fail;

        public Optional<Studio> findById(StudioId id) {
            return Optional.of(current);
        }

        public Optional<Studio> findActiveByOwner(MemberId id) {
            return current.active() && id.equals(current.owner()) ? Optional.of(current) : Optional.empty();
        }

        public List<Studio> findActive() {
            return List.of(current);
        }

        public Studio save(Studio value) {
            if (fail) throw new IllegalStateException("database");
            current = value;
            return value;
        }
    }

    private static StudioDesignTransactions transactional(StudioDesignTransactions target) {
        var proxy = new org.springframework.aop.framework.ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                new Transactions(),
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        return (StudioDesignTransactions) proxy.getProxy();
    }

    static class Transactions extends AbstractPlatformTransactionManager {
        protected Object doGetTransaction() {
            return new Object();
        }

        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        protected void doCommit(DefaultTransactionStatus status) {}

        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
