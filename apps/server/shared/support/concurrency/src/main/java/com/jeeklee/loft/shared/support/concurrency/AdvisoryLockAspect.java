package com.jeeklee.loft.shared.support.concurrency;

import com.jeeklee.loft.shared.lock.AdvisoryLock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
public class AdvisoryLockAspect {
    private final PgAdvisoryLocks pgAdvisoryLocks;
    private final SpelExpressionParser spelExpressionParser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer defaultParameterNameDiscoverer = new DefaultParameterNameDiscoverer();

    @Around("@annotation(annotation)")
    public Object lock(ProceedingJoinPoint point, AdvisoryLock annotation) throws Throwable {
        PgAdvisoryLocks.requireTransaction();
        var method = ((MethodSignature) point.getSignature()).getMethod();
        var context = new MethodBasedEvaluationContext(
                point.getTarget(), method, point.getArgs(), defaultParameterNameDiscoverer);
        Object key = spelExpressionParser.parseExpression(annotation.key()).getValue(context);
        pgAdvisoryLocks.lock(
                annotation.namespace(),
                Objects.requireNonNull(key, "Advisory lock key must not be null")
                        .toString());
        return point.proceed();
    }
}
