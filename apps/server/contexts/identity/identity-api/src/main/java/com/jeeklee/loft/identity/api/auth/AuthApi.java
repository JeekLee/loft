package com.jeeklee.loft.identity.api.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

public interface AuthApi {
    @GetMapping("/api/auth/csrf")
    @Operation(operationId = "getCsrf", summary = "Bootstrap the CSRF cookie")
    @ApiResponse(responseCode = "204", description = "Eager XSRF-TOKEN cookie; no session")
    ResponseEntity<Void> getCsrf(HttpServletRequest request, HttpServletResponse response);

    @PostMapping("/api/auth/refresh")
    @Operation(
            operationId = "refreshAuth",
            summary = "Rotate the current refresh family",
            description =
                    "Requires same Origin/Referer and double-submit CSRF; independent of ACCESS expiry. No bearer body.")
    @ApiResponse(
            responseCode = "204",
            description = "ACCESS and rotated REFRESH cookies; absolute family deadline unchanged")
    @ApiResponse(
            responseCode = "401",
            description = "IDN-901 invalid/revoked/account/version, IDN-902 expired, IDN-904 reused")
    @ApiResponse(responseCode = "403", description = "COM-403: CSRF or external/missing Origin/Referer")
    @ApiResponse(
            responseCode = "409",
            description = "IDN-903: previous digest within 3 seconds; no cookies, bounded retry")
    @ApiResponse(responseCode = "429", description = "COM-429: wait Retry-After seconds")
    @ApiResponse(responseCode = "503", description = "IDN-905: dependency unavailable; preserve client login state")
    ResponseEntity<Void> refreshAuth(HttpServletRequest request, HttpServletResponse response);

    @PostMapping("/api/logout")
    @Operation(
            operationId = "logout",
            summary = "Revoke this browser's refresh family",
            description =
                    "CSRF and same-origin required. Missing/already-revoked family and TEMP cleanup are idempotent. Other families and their voice remain active.")
    @ApiResponse(responseCode = "204", description = "Family revoked; auth cookies cleared; CSRF regenerated")
    @ApiResponse(
            responseCode = "401",
            description = "IDN-901 invalid bearer; IDN-904 reused bearer; browser auth cookies still cleared")
    @ApiResponse(
            responseCode = "409",
            description = "IDN-903: matching predecessor within 3 seconds; retry with current shared cookies")
    @ApiResponse(responseCode = "403", description = "COM-403: CSRF or external/missing Origin/Referer")
    @ApiResponse(responseCode = "503", description = "IDN-905: revocation unavailable; logout has not succeeded, retry")
    ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response);
}
