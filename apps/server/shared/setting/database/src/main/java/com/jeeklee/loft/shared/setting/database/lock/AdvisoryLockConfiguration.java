package com.jeeklee.loft.shared.setting.database.lock;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.core.Ordered;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** Lower order enters first: transaction -> advisory lock -> method -> commit/rollback. */
@Configuration(proxyBeanMethods = false)
@EnableAspectJAutoProxy
@EnableTransactionManagement(order = AdvisoryLockConfiguration.TRANSACTION_ORDER)
public class AdvisoryLockConfiguration {
    public static final int TRANSACTION_ORDER = Ordered.LOWEST_PRECEDENCE - 1;
    public static final int LOCK_ORDER = Ordered.LOWEST_PRECEDENCE;
}
