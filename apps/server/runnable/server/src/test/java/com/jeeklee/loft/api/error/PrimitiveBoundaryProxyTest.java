package com.jeeklee.loft.api.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.bulletin.application.service.NoticeAdminService;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminTransactions;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.moderation.application.service.ReportTransactions;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.lock.LockNamespace;
import com.jeeklee.loft.shared.support.concurrency.AdvisoryLockAspect;
import com.jeeklee.loft.shared.support.concurrency.AdvisoryLockConfiguration;
import com.jeeklee.loft.shared.support.concurrency.PgAdvisoryLocks;
import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.port.SocialMembers;
import com.jeeklee.loft.social.application.repository.BlockRepository;
import com.jeeklee.loft.social.application.service.BlockService;
import com.jeeklee.loft.social.application.service.BlockTransactions;
import com.jeeklee.loft.social.application.service.SocialService;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Uses the production transaction and advisory-lock advisors, without a database or Spring Boot. */
class PrimitiveBoundaryProxyTest {
    private static final String CALLER = "0190f5a0-0000-7000-8000-000000000001";
    private static final String TARGET = "0190f5a0-0000-7000-8000-000000000002";

    @Test
    void malformedTargetsNeverStartTransactionAcquireLockOrTouchRepositories() {
        try (var fixture = new Fixture()) {
            // If advice runs first, the simulated unavailable database would hide COM-400.
            doThrow(new IllegalStateException("database unavailable"))
                    .when(fixture.locks)
                    .lock(any(), any());
            for (boolean remove : new boolean[] {false, true}) {
                assertThatThrownBy(() -> {
                            if (remove) fixture.service.unblockForCaller(CALLER, "bad");
                            else fixture.service.blockForCaller(CALLER, "bad");
                        })
                        .isInstanceOfSatisfying(AbstractException.class, failure -> {
                            assertThat(failure.errorCode().getType().status()).isEqualTo(400);
                            assertThat(failure.errorCode().getCode()).isEqualTo("COM-400");
                        });
            }
            assertThat(fixture.manager.begins).isZero();
            verifyNoInteractions(fixture.locks, fixture.repository, fixture.dao, fixture.members, fixture.events);
        }
    }

    @Test
    void validMutationStillBeginsTransactionThenLocksCanonicalUuidBeforeRepositoryAndCommits() {
        try (var fixture = new Fixture()) {
            doAnswer(invocation -> {
                        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                                .isTrue();
                        assertThat(fixture.manager.begins).isEqualTo(1);
                        return null;
                    })
                    .when(fixture.locks)
                    .lock(LockNamespace.BLOCK, CALLER);
            fixture.service.unblockForCaller(CALLER.toUpperCase(java.util.Locale.ROOT), TARGET);
            var order = inOrder(fixture.locks, fixture.repository);
            order.verify(fixture.locks).lock(LockNamespace.BLOCK, CALLER);
            order.verify(fixture.repository).remove(UserId.of(CALLER), UserId.of(TARGET));
            assertThat(fixture.manager.begins).isEqualTo(1);
            assertThat(fixture.manager.commits).isEqualTo(1);
        }
    }

    @Test
    void malformedNoticesAndReportsAlsoRejectBeforeTransactionAdviceOrDatabaseAccess() {
        try (var fixture = new Fixture()) {
            var notices = fixture.context.getBean(NoticeAdminService.class);
            var reports = fixture.context.getBean(ReportService.class);
            assertThat(AopUtils.isAopProxy(fixture.context.getBean(NoticeAdminTransactions.class)))
                    .isTrue();
            assertThat(AopUtils.isAopProxy(fixture.context.getBean(ReportTransactions.class)))
                    .isTrue();
            assertThatThrownBy(() -> notices.editForCaller(CALLER, "bad", "title", "body", false))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode().getCode()).isEqualTo("COM-404"));
            assertThatThrownBy(() -> notices.deleteForCaller(CALLER, "bad"))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode().getCode()).isEqualTo("COM-404"));
            assertThatThrownBy(() -> reports.file(CALLER, "bad", null, null, "SPAM", null))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode().getCode()).isEqualTo("COM-400"));
            assertThatThrownBy(() -> reports.file(CALLER, TARGET, null, null, "UNKNOWN", null))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode().getCode()).isEqualTo("COM-400"));
            assertThat(fixture.manager.begins).isZero();
            verifyNoInteractions(fixture.noticeTransactions, fixture.reportTransactions, fixture.locks);
        }
    }

    private static class Fixture implements AutoCloseable {
        final CountingTransactionManager manager = new CountingTransactionManager();
        final PgAdvisoryLocks locks = mock(PgAdvisoryLocks.class);
        final BlockRepository repository = mock(BlockRepository.class);
        final BlockDao dao = mock(BlockDao.class);
        final SocialMembers members = mock(SocialMembers.class);
        final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        final NoticeAdminTransactions noticeTransactions = mock(NoticeAdminTransactions.class, CALLS_REAL_METHODS);
        final ReportTransactions reportTransactions = mock(ReportTransactions.class, CALLS_REAL_METHODS);
        final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        final BlockService service;

        Fixture() {
            context.register(AdvisoryLockConfiguration.class);
            context.registerBean("transactionManager", CountingTransactionManager.class, () -> manager);
            context.registerBean(PgAdvisoryLocks.class, () -> locks);
            context.registerBean(AdvisoryLockAspect.class, () -> new AdvisoryLockAspect(locks));
            context.registerBean(
                    BlockTransactions.class,
                    () -> new BlockTransactions(
                            repository, dao, members, events, Clock.systemUTC(), mock(SocialService.class)));
            context.registerBean(BlockService.class);
            context.registerBean(NoticeAdminTransactions.class, () -> noticeTransactions);
            context.registerBean(ReportTransactions.class, () -> reportTransactions);
            context.registerBean(NoticeAdminService.class);
            context.registerBean(ReportService.class);
            context.refresh();
            service = context.getBean(BlockService.class);
            assertThat(AopUtils.isAopProxy(context.getBean(BlockTransactions.class)))
                    .isTrue();
            assertThat(AopUtils.isAopProxy(service)).isFalse();
        }

        @Override
        public void close() {
            context.close();
        }
    }

    private static class CountingTransactionManager extends AbstractPlatformTransactionManager {
        int begins;
        int commits;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begins++;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
