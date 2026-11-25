package com.jeeklee.loft.studio.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.identity.application.service.*;
import com.jeeklee.loft.studio.application.service.*;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

class PresentationTransactionBoundaryTest {
    static final String BAD_STUDIO = "malformed-studio-id-that-exceeds-thirty-six-characters";
    static final String USER = "0190a3b2-0000-7000-8000-000000000001";

    record Case(Class<?> type, Class<?> transactional, String method, Object[] args) {}

    @Test
    void allThirtyBoundaryConversionsRejectBeforeTransactionAcquisitionAndValidCallsStillUseTheProxy()
            throws Exception {
        var cases = new ArrayList<Case>();
        cases.add(new Case(AccountPresentationService.class, AccountService.class, "getUser", new Object[] {"bad"}));
        cases.add(new Case(
                AccountPresentationService.class, AccountService.class, "deleteAccount", new Object[] {"bad"}));
        cases.add(
                new Case(GoogleLoginPresentationService.class, GoogleLoginService.class, "loginAccount", new Object[] {
                    "", "email", true, null
                }));
        cases.add(new Case(
                StudioApplicationPresentationService.class,
                StudioApplicationService.class,
                "submitApplication",
                new Object[] {"bad", "name", "intro"}));
        cases.add(new Case(StudioBanPresentationService.class, StudioBanService.class, "banMember", new Object[] {
            BAD_STUDIO, USER, 10
        }));
        cases.add(new Case(
                StudioEaselPresentationService.class, StudioEaselQueries.class, "getEasel", new Object[] {BAD_STUDIO}));
        for (String m : List.of(
                "approveApplication",
                "rejectApplication",
                "revokeStudio",
                "returnOwnedStudio",
                "renameStudio",
                "unlockStudio")) {
            Object[] args = switch (m) {
                case "approveApplication" -> new Object[] {"bad", USER};
                case "rejectApplication" -> new Object[] {"bad", USER, "reason"};
                case "revokeStudio" -> new Object[] {BAD_STUDIO, USER, "reason"};
                case "renameStudio" -> new Object[] {"bad", "name"};
                default -> new Object[] {"bad"};
            };
            cases.add(new Case(StudioAllocationPresentationService.class, StudioAllocationService.class, m, args));
        }
        var input = new com.jeeklee.loft.studio.application.dto.AnnouncementForm(
                "title", "body", "2026-11-25", null, false);
        var uuid = UUID.randomUUID().toString();
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "listAnnouncements",
                new Object[] {"bad"}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "listAdminAnnouncements",
                new Object[] {USER, BAD_STUDIO}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "createAnnouncement",
                new Object[] {"bad", input}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "createAdminAnnouncement",
                new Object[] {USER, BAD_STUDIO, input}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "editAnnouncement",
                new Object[] {"bad", uuid, input, 1L}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "editAdminAnnouncement",
                new Object[] {USER, BAD_STUDIO, uuid, input, 1L}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "takeDownAnnouncement",
                new Object[] {"bad", uuid, 1L}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "takeDownAdminAnnouncement",
                new Object[] {USER, BAD_STUDIO, uuid, 1L}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "visibleAnnouncements",
                new Object[] {USER, false, BAD_STUDIO}));
        cases.add(new Case(
                StudioAnnouncementPresentationService.class,
                StudioAnnouncementService.class,
                "announcementSummaries",
                new Object[] {"bad"}));
        for (String m : List.of("myStudio", "ownedActiveData", "activeData", "recordedData")) {
            cases.add(new Case(StudioQueryPresentationService.class, StudioQueries.class, m, new Object[] {
                m.contains("Data") && !m.equals("ownedActiveData") ? BAD_STUDIO : "bad"
            }));
        }
        cases.add(new Case(
                StudioRegularsPresentationService.class, StudioRegularsService.class, "isRegularMember", new Object[] {
                    BAD_STUDIO, USER
                }));
        cases.add(new Case(
                StudioRegularsPresentationService.class, StudioRegularsService.class, "myRegulars", new Object[] {"bad"
                }));
        cases.add(new Case(
                StudioRegularsPresentationService.class, StudioRegularsService.class, "addRegular", new Object[] {
                    "bad", null, USER
                }));
        cases.add(new Case(
                StudioRegularsPresentationService.class, StudioRegularsService.class, "removeRegular", new Object[] {
                    USER, "bad"
                }));
        for (var c : cases) {
            int[] begins = {0};
            PlatformTransactionManager tm = new PlatformTransactionManager() {
                @Override
                public TransactionStatus getTransaction(TransactionDefinition definition) {
                    begins[0]++;
                    throw new TransactionTouched();
                }

                @Override
                public void commit(TransactionStatus s) {}

                @Override
                public void rollback(TransactionStatus s) {}
            };
            Object transactional = proxy(mock(c.transactional(), CALLS_REAL_METHODS), tm);
            var constructor = c.type().getConstructors()[0];
            Object[] dependencies = Arrays.stream(constructor.getParameterTypes())
                    .map(type -> type == java.time.Clock.class ? java.time.Clock.systemUTC() : transactional)
                    .toArray();
            Object facade = proxy(constructor.newInstance(dependencies), tm);
            var method = Arrays.stream(c.type().getMethods())
                    .filter(m -> m.getName().equals(c.method()))
                    .findFirst()
                    .orElseThrow();
            Throwable invalid = invoke(method, facade, c.args());
            String entry = c.type().getSimpleName() + "." + c.method();
            assertThat(invalid)
                    .as(entry)
                    .isInstanceOfAny(
                            IllegalArgumentException.class, com.jeeklee.loft.shared.exception.AbstractException.class);
            assertThat(begins[0])
                    .as(entry + " malformed input must not touch the transaction manager")
                    .isZero();
            Object[] valid = Arrays.stream(c.args())
                    .map(arg -> "bad".equals(arg)
                            ? USER
                            : BAD_STUDIO.equals(arg) ? "public-1" : "".equals(arg) ? "subject" : arg)
                    .toArray();
            assertThat(invoke(method, facade, valid))
                    .as(entry + " valid input must reach the transactional proxy")
                    .isInstanceOf(TransactionTouched.class);
            assertThat(begins[0]).as(entry).isEqualTo(1);
        }
        assertThat(cases).hasSize(30);
    }

    private static Object proxy(Object target, PlatformTransactionManager manager) {
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        return factory.getProxy();
    }

    private static Throwable invoke(java.lang.reflect.Method method, Object target, Object[] args) throws Exception {
        try {
            method.invoke(target, args);
            return null;
        } catch (InvocationTargetException e) {
            return e.getCause();
        }
    }

    private static class TransactionTouched extends RuntimeException {}
}
