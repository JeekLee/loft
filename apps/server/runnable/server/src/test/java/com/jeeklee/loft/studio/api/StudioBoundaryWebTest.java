package com.jeeklee.loft.studio.api;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jeeklee.loft.api.error.GlobalExceptionHandler;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.controller.*;
import com.jeeklee.loft.studio.application.service.*;
import java.time.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.*;

/** Real controller and application parsers plus the production MVC error mapper, without persistence. */
class StudioBoundaryWebTest {
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var events = mock(StudioEventService.class);
        when(events.ownedVenue(any())).thenReturn("public-1");
        var presentation = new StudioEventPresentationService(
                events, mock(StudioEventCreation.class), mock(StudioEventQueries.class));
        mvc = MockMvcBuilders.standaloneSetup(
                        new AdminStudioController(
                                mock(StudioAdminQueries.class),
                                new StudioAllocationPresentationService(mock(StudioAllocationService.class))),
                        new StudioInfoController(
                                mock(StudioInfoQueries.class, CALLS_REAL_METHODS),
                                new StudioRegularsPresentationService(mock(StudioRegularsService.class))),
                        new StudioEaselController(
                                new StudioEaselPresentationService(mock(StudioEaselQueries.class), Clock.systemUTC()),
                                Clock.systemUTC()),
                        new DoorController(mock(StudioDoorService.class, CALLS_REAL_METHODS)),
                        new StudioDesignController(mock(StudioDesignService.class, CALLS_REAL_METHODS)),
                        new StudioRegularsController(
                                new StudioRegularsPresentationService(mock(StudioRegularsService.class))),
                        new StudioAnnouncementController(new StudioAnnouncementPresentationService(
                                mock(StudioAnnouncementService.class), Clock.systemUTC())),
                        new StudioEventsController(presentation))
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    @Override
                    public boolean supportsParameter(MethodParameter p) {
                        return p.hasParameterAnnotation(CurrentUserId.class);
                    }

                    @Override
                    public Object resolveArgument(
                            MethodParameter p,
                            ModelAndViewContainer c,
                            NativeWebRequest r,
                            org.springframework.web.bind.support.WebDataBinderFactory b) {
                        return "0190a3b2-0000-7000-8000-000000000001";
                    }
                })
                .setControllerAdvice(new GlobalExceptionHandler(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)))
                .build();
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(
                        post("/api/admin/studios/malformed-studio-id-that-exceeds-thirty-six-characters/announcements")
                                .contentType("application/json")
                                .content("{}"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        put("/api/admin/studios/malformed-studio-id-that-exceeds-thirty-six-characters/announcements/bad")
                                .contentType("application/json")
                                .content("{}"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        put("/api/admin/studios/malformed-studio-id-that-exceeds-thirty-six-characters/announcements/0190a3b2-0000-7000-8000-000000000001")
                                .contentType("application/json")
                                .content("{}"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        post("/api/admin/studios/malformed-studio-id-that-exceeds-thirty-six-characters/announcements/bad/take-down")
                                .contentType("application/json")
                                .content("{\"version\":1}"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        post("/api/admin/studios/malformed-studio-id-that-exceeds-thirty-six-characters/announcements/0190a3b2-0000-7000-8000-000000000001/take-down")
                                .contentType("application/json")
                                .content("{}"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        get("/api/studios/malformed-studio-id-that-exceeds-thirty-six-characters"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        get("/api/studios/malformed-studio-id-that-exceeds-thirty-six-characters/easel"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        get("/api/studios/malformed-studio-id-that-exceeds-thirty-six-characters/door-photo?v=1"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        delete("/api/admin/studios/malformed-studio-id-that-exceeds-thirty-six-characters/door-photo"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(post("/api/admin/studio-applications/bad/approve"), 404, "COM-404", "Resource not found"),
                Arguments.of(
                        post("/api/admin/studio-applications/bad/reject")
                                .contentType("application/json")
                                .content("{\"reason\":\"x\"}"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        post("/api/admin/studios/malformed-studio-id-that-exceeds-thirty-six-characters/revoke")
                                .contentType("application/json")
                                .content("{\"reason\":\"x\"}"),
                        404,
                        "COM-404",
                        "Resource not found"),
                Arguments.of(
                        delete("/api/me/studio/regulars/bad"),
                        400,
                        "STU-023",
                        "Provide exactly one nickname or userId"),
                Arguments.of(
                        put("/api/me/studio/door-plate")
                                .contentType("application/json")
                                .content("{\"color\":\"UNKNOWN\"}"),
                        400,
                        "COM-400",
                        "Invalid request"),
                Arguments.of(
                        put("/api/me/studio/design")
                                .contentType("application/json")
                                .content("{\"design\":\"unknown\"}"),
                        400,
                        "STU-029",
                        "Unknown studio design"),
                Arguments.of(
                        post("/api/me/studio/gatherings")
                                .contentType("application/json")
                                .content(
                                        "{\"title\":\"x\",\"kind\":\"UNKNOWN\",\"description\":\"x\",\"date\":\"2026-12-01\",\"start\":\"12:00\",\"end\":\"13:00\",\"clientId\":\"0190a3b2-0000-7000-8000-000000000001\"}"),
                        400,
                        "GTH-013",
                        "이벤트 요청이 올바르지 않아요"),
                Arguments.of(
                        post("/api/me/studio/announcements/bad/take-down")
                                .contentType("application/json")
                                .content("{\"version\":1}"),
                        404,
                        "STU-038",
                        "Announcement not found"));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void parsingKeepsTheExactHttpError(MockHttpServletRequestBuilder request, int status, String code, String message)
            throws Exception {
        mvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(content()
                        .json(
                                "{\"code\":\"" + code + "\",\"message\":\"" + message
                                        + "\",\"timestamp\":\"1970-01-01T00:00:00Z\"}",
                                true));
    }
}
