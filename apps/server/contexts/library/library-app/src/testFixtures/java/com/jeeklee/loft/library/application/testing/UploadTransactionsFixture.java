package com.jeeklee.loft.library.application.testing;

import com.jeeklee.loft.library.application.port.TrackWriteJournal;
import com.jeeklee.loft.library.application.service.UploadTrackTransactions;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.shared.lock.AdvisoryLock;
import java.time.Clock;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationEventPublisher;

/** No database: records advisory entry while executing the real database-step rules over in-memory ports. */
public final class UploadTransactionsFixture {
    private UploadTransactionsFixture() {}

    public static UploadTrackTransactions create(
            InMemoryTrackRepository uploads, TrackWriteJournal journal, ApplicationEventPublisher events, Clock clock) {
        ProxyFactory proxy = new ProxyFactory(new UploadTrackTransactions(uploads, journal, events, clock));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice((MethodInterceptor) invocation -> {
            if (invocation.getMethod().isAnnotationPresent(AdvisoryLock.class)) {
                uploads.recordOwnerLock((MemberId) invocation.getArguments()[0]);
            }
            return invocation.proceed();
        });
        return (UploadTrackTransactions) proxy.getProxy();
    }
}
