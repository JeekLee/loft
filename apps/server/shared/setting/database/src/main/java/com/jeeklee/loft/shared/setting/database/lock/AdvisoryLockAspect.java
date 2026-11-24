package com.jeeklee.loft.shared.setting.database.lock;

import com.jeeklee.loft.shared.lock.AdvisoryLock;
import java.util.Objects;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.annotation.Order;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Order(AdvisoryLockConfiguration.LOCK_ORDER)
public class AdvisoryLockAspect {
    private final PgAdvisoryLocks locks;
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer names = new DefaultParameterNameDiscoverer();

    public AdvisoryLockAspect(PgAdvisoryLocks locks) {
        this.locks = locks;
    }

    @Around("@annotation(annotation)")
    public Object lock(ProceedingJoinPoint point, AdvisoryLock annotation) throws Throwable {
        PgAdvisoryLocks.requireTransaction();
        var method = ((MethodSignature) point.getSignature()).getMethod();
        var context = new MethodBasedEvaluationContext(point.getTarget(), method, point.getArgs(), names);
        Object key = parser.parseExpression(annotation.key()).getValue(context);
        locks.lock(
                annotation.namespace(),
                Objects.requireNonNull(key, "Advisory lock key must not be null")
                        .toString());
        return point.proceed();
    }
}
