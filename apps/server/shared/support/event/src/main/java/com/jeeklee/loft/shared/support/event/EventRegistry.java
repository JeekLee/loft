package com.jeeklee.loft.shared.support.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;

@Component
@lombok.RequiredArgsConstructor
public final class EventRegistry implements SmartInitializingSingleton {
    private final ApplicationContext applicationContext;
    private final EventJson eventJson;
    private final Map<String, Listener> listeners = new LinkedHashMap<>();
    private boolean frozen;

    @Override
    public void afterSingletonsInstantiated() {
        for (String name : applicationContext.getBeanDefinitionNames()) {
            Class<?> type = applicationContext.getType(name);
            if (type == null) continue;
            Map<Method, IntegrationEventListener> methods = MethodIntrospector.selectMethods(
                    AopUtils.getTargetClass(applicationContext.getBean(name)),
                    (MethodIntrospector.MetadataLookup<IntegrationEventListener>) method ->
                            AnnotatedElementUtils.findMergedAnnotation(method, IntegrationEventListener.class));
            if (!methods.isEmpty()) register(applicationContext.getBean(name), methods);
        }
        ordered();
        frozen = true;
    }

    /** Also useful for isolated registration/contract fixtures. */
    public void register(Object bean) {
        Map<Method, IntegrationEventListener> methods = MethodIntrospector.selectMethods(
                AopUtils.getTargetClass(bean), (MethodIntrospector.MetadataLookup<IntegrationEventListener>)
                        method -> AnnotatedElementUtils.findMergedAnnotation(method, IntegrationEventListener.class));
        register(bean, methods);
    }

    private void register(Object bean, Map<Method, IntegrationEventListener> methods) {
        if (frozen) throw new IllegalStateException("Integration consumer registry is frozen");
        methods.forEach((method, annotation) -> {
            if (annotation.value().isBlank()
                    || annotation.value().length() > 160
                    || annotation.consumer().isBlank()
                    || annotation.consumer().length() > 160
                    || annotation.group().length() > 160
                    || (!annotation.group().isEmpty() && annotation.group().isBlank())
                    || (!annotation.group().isEmpty() && annotation.after().length != 0)
                    || annotation.schemaVersion() < 1
                    || !Modifier.isPublic(method.getModifiers())
                    || Modifier.isStatic(method.getModifiers())
                    || method.getReturnType() != void.class
                    || method.getParameterCount() != 2
                    || !method.getParameterTypes()[0].isRecord()
                    || method.getParameterTypes()[1] != DeliveryContext.class
                    || method.getParameterTypes()[0].getTypeParameters().length != 0
                    || method.getTypeParameters().length != 0
                    || AnnotatedElementUtils.hasAnnotation(
                            method, org.springframework.scheduling.annotation.Async.class)) {
                throw new IllegalStateException("Invalid integration event listener: " + method);
            }
            Method callable = AopUtils.selectInvocableMethod(method, bean.getClass());
            if (!callable.canAccess(bean)
                    || AnnotatedElementUtils.hasAnnotation(
                            AopUtils.getTargetClass(bean), org.springframework.scheduling.annotation.Async.class))
                throw new IllegalStateException("Integration listener must be synchronous and accessible");
            var transactional = AnnotatedElementUtils.findMergedAnnotation(
                    method, org.springframework.transaction.annotation.Transactional.class);
            if (transactional == null)
                transactional = AnnotatedElementUtils.findMergedAnnotation(
                        AopUtils.getTargetClass(bean), org.springframework.transaction.annotation.Transactional.class);
            if (transactional != null
                    && (transactional.readOnly()
                            || !transactional.transactionManager().isBlank()
                            || !java.util.Set.of(
                                            org.springframework.transaction.annotation.Propagation.REQUIRED,
                                            org.springframework.transaction.annotation.Propagation.MANDATORY,
                                            org.springframework.transaction.annotation.Propagation.SUPPORTS)
                                    .contains(transactional.propagation())))
                throw new IllegalStateException("Integration listener must join the delivery transaction");
            Listener listener = new Listener(
                    annotation.value(),
                    annotation.consumer(),
                    annotation.schemaVersion(),
                    List.of(annotation.after()),
                    method.getParameterTypes()[0],
                    bean,
                    callable,
                    annotation.group());
            if (!listener.group().isEmpty()
                    && listeners.values().stream()
                            .anyMatch(existing -> existing.group().equals(listener.group())
                                    && existing.name().equals(listener.name())))
                throw new IllegalStateException(
                        "Duplicate event subscription in integration group: " + listener.group());
            if (listeners.putIfAbsent(listener.consumer(), listener) != null) {
                throw new IllegalStateException("Duplicate integration consumer: " + listener.consumer());
            }
        });
    }

    public List<Listener> forEvent(EventEnvelope envelope) {
        return ordered().stream()
                .filter(l -> l.name().equals(envelope.name()) && l.version() == envelope.schemaVersion())
                .toList();
    }

    public Collection<Listener> all() {
        return List.copyOf(listeners.values());
    }

    public Listener consumer(String id) {
        Listener listener = listeners.get(id);
        if (listener == null) throw new IllegalStateException("Unresolved integration consumer: " + id);
        return listener;
    }

    public List<Listener> ordered() {
        List<Listener> result = new ArrayList<>();
        Set<String> active = new HashSet<>();
        Set<String> done = new HashSet<>();
        for (Listener listener : listeners.values()) visit(listener, active, done, result);
        return List.copyOf(result);
    }

    private void visit(Listener listener, Set<String> active, Set<String> done, List<Listener> result) {
        if (done.contains(listener.consumer())) return;
        if (!active.add(listener.consumer())) throw new IllegalStateException("Integration prerequisite cycle");
        for (String id : listener.after()) {
            Listener prerequisite = consumer(id);
            if (!prerequisite.name().equals(listener.name()) || prerequisite.version() != listener.version())
                throw new IllegalStateException("Prerequisite must consume same event/version");
            visit(prerequisite, active, done, result);
        }
        active.remove(listener.consumer());
        done.add(listener.consumer());
        result.add(listener);
    }

    public void invoke(Listener listener, JsonNode payload, DeliveryContext context) {
        invoke(listener, payload, context, false);
    }

    /** Synchronous Spring listeners expose the original runtime failure to the transaction/completion boundary. */
    public void invokeWithOriginalFailure(Listener listener, JsonNode payload, DeliveryContext context) {
        invoke(listener, payload, context, true);
    }

    private void invoke(Listener listener, JsonNode payload, DeliveryContext context, boolean originalFailure) {
        Object record = eventJson.decode(payload, listener.record());
        try {
            listener.method().invoke(listener.bean(), record, context);
        } catch (InvocationTargetException e) {
            if (originalFailure && e.getCause() instanceof RuntimeException failure) throw failure;
            if (originalFailure)
                throw new java.lang.reflect.UndeclaredThrowableException(
                        e.getCause(), "Failed to invoke event listener method");
            throw new IllegalStateException("Integration handler failed", e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Integration handler inaccessible", e);
        }
    }

    public record Listener(
            String name,
            String consumer,
            int version,
            List<String> after,
            Class<?> record,
            Object bean,
            Method method,
            String group) {}
}
