package com.jeeklee.loft.support;

import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** A cookie jar for MockMvc: applies every Set-Cookie, including rotations and deletions. */
public final class TestBrowser implements RequestPostProcessor {
    private final Map<String, Cookie> cookies = new LinkedHashMap<>();

    public static TestBrowser from(MvcResult result) {
        TestBrowser browser = new TestBrowser();
        browser.accept(result);
        return browser;
    }

    public void accept(MvcResult result) {
        for (Cookie cookie : result.getResponse().getCookies()) {
            if (cookie.getMaxAge() == 0) cookies.remove(cookie.getName());
            else cookies.put(cookie.getName(), cookie);
        }
    }

    @Override
    public MockHttpServletRequest postProcessRequest(MockHttpServletRequest request) {
        Map<String, Cookie> merged = new LinkedHashMap<>(cookies);
        if (request.getCookies() != null)
            for (Cookie cookie : request.getCookies()) merged.put(cookie.getName(), cookie);
        request.setCookies(merged.values().toArray(Cookie[]::new));
        return request;
    }

    public static RequestPostProcessor xsrf() {
        return request -> {
            Map<String, Cookie> merged = new LinkedHashMap<>();
            if (request.getCookies() != null)
                for (Cookie cookie : request.getCookies()) merged.put(cookie.getName(), cookie);
            merged.put("XSRF-TOKEN", new Cookie("XSRF-TOKEN", "test-xsrf-token"));
            request.setCookies(merged.values().toArray(Cookie[]::new));
            request.addHeader("X-XSRF-TOKEN", "test-xsrf-token");
            request.addHeader("Origin", "http://localhost");
            return request;
        };
    }
}
