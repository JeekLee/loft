package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.playback.application.dto.PlaybackStateView;
import com.jeeklee.loft.playback.application.support.*;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class PlaybackChannelTransactionsTest {
    private final InMemoryChannels channels = new InMemoryChannels();
    private final Transactions manager = new Transactions();
    private final PlaybackChannelTransactions transactions = proxy();

    private PlaybackChannelTransactions proxy() {
        var proxy = new ProxyFactory(new PlaybackChannelTransactions(channels));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        return (PlaybackChannelTransactions) proxy.getProxy();
    }

    @Test
    void callbacksKeepRequiresNewAndReadOnlyWhileReconcilerPagesKeepRequired() {
        transactions.apply(() -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isTrue();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly())
                    .isFalse();
            return true;
        });
        transactions.read(() -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isTrue();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly())
                    .isTrue();
            return true;
        });
        transactions.studioChannelsAfter("", 100);
        assertThat(manager.propagations)
                .containsExactly(
                        TransactionDefinition.PROPAGATION_REQUIRES_NEW,
                        TransactionDefinition.PROPAGATION_REQUIRES_NEW,
                        TransactionDefinition.PROPAGATION_REQUIRED);
        assertThat(manager.readOnly).containsExactly(false, true, true);
        assertThat(manager.commits).isEqualTo(3);
    }

    @Test
    void engineInstallsMemoryAndPublishesAfterCommitAndLeavesItAloneOnCommitFailure() {
        var clock = new MutableClock(PlaybackFixture.BOOT);
        var published = new ArrayList<PlaybackStateView>();
        var engine = com.jeeklee.loft.playback.application.service.TestPlaybackEngines.create(
                channels,
                new Fakes.Audience(),
                new Fakes.Uploads(),
                (channel, state) -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    assertThat(manager.commits).isPositive();
                    published.add(state);
                },
                new VirtualPlaybackScheduler(clock),
                clock,
                transactions);
        var channel = ChannelId.studio("public-1");
        engine.change(channel, (stored, timeline, now) -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isTrue();
            return PlaybackEngine.Change.of(stored, timeline.unchanged());
        });
        var before = engine.stateOf(channel);
        assertThat(published).containsExactly(before);
        manager.failCommit = true;
        assertThatThrownBy(() -> engine.change(
                        channel,
                        (stored, timeline, now) -> PlaybackEngine.Change.of(
                                stored, timeline.onOccupancy(true, now, stored.items(), stored.delay()))))
                .hasMessage("commit failed");
        assertThat(engine.stateOf(channel)).isSameAs(before);
        assertThat(published).containsExactly(before);
    }

    static class Transactions extends AbstractPlatformTransactionManager {
        final List<Integer> propagations = new ArrayList<>();
        final List<Boolean> readOnly = new ArrayList<>();
        int commits;
        boolean failCommit;

        protected Object doGetTransaction() {
            return new Object();
        }

        protected void doBegin(Object transaction, TransactionDefinition definition) {
            assertThat(definition.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_DEFAULT);
            propagations.add(definition.getPropagationBehavior());
            readOnly.add(definition.isReadOnly());
        }

        protected void doCommit(DefaultTransactionStatus status) {
            if (failCommit) throw new IllegalStateException("commit failed");
            commits++;
        }

        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
