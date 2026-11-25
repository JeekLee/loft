package com.jeeklee.loft.shared.support.security.annotation;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Aspect
@Component
@RequiredArgsConstructor
public class RequireAuthorityAspect {
    private final com.jeeklee.loft.shared.support.security.handler.AuthorityChecks authorityChecks;

    @Around("@within(com.jeeklee.loft.shared.support.security.annotation.RequireAuthority) || "
            + "@annotation(com.jeeklee.loft.shared.support.security.annotation.RequireAuthority)")
    public Object authorize(ProceedingJoinPoint invocation) throws Throwable {
        var method = AopUtils.getMostSpecificMethod(
                ((MethodSignature) invocation.getSignature()).getMethod(),
                invocation.getTarget().getClass());
        var requirement = AnnotatedElementUtils.findMergedAnnotation(method, RequireAuthority.class);
        if (requirement == null) {
            requirement = AnnotatedElementUtils.findMergedAnnotation(
                    invocation.getTarget().getClass(), RequireAuthority.class);
        }
        if (requirement == null) throw new AccessDeniedException("Authority annotation missing");
        authorityChecks.require(SecurityContextHolder.getContext().getAuthentication(), requirement.value());
        return invocation.proceed();
    }
}
