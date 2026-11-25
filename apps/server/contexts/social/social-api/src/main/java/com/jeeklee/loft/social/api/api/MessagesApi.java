package com.jeeklee.loft.social.api.api;

import com.jeeklee.loft.shared.ratelimit.RateLimited;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.response.MessageResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * 쪽지 (M22, ruling R10). Own data only; a conversation the caller is not in is 404 MSG-009 like an unknown one.
 */
@Tag(name = "Messages")
@SecurityRequirement(name = "session")
@RequestMapping(produces = "application/json")
@ApiResponse(
        responseCode = "400",
        description =
                "MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "401",
        description = "COM-401 authentication required",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "403",
        description =
                "MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "404",
        description = "MSG-002 no such person; MSG-009 no such conversation (or not mine)",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "429",
        description =
                "MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds)",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
public interface MessagesApi {
    @Schema(name = "SendMessageRequest")
    record SendRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Nullable
            String recipientId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "1–500 characters of plain text")
            @Nullable
            String body,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "UUID; the same one again is idempotent")
            @Nullable
            String clientId) {}

    @Schema(name = "ReadConversationRequest")
    record ReadRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Nullable
            String upTo) {}

    @Schema(name = "MessageSettings")
    record Settings(
            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"EVERYONE", "FRIENDS", "NOBODY"})
            @Nullable
            String receive) {}

    @Schema(name = "ReportMessageRequest")
    record ReportRequest(
            @Schema(
                    requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"HARASSMENT", "SEXUAL", "SPAM", "OTHER"},
                    description = "HARASSMENT (괴롭힘·욕설), SEXUAL (성적인 내용), SPAM (스팸·광고), OTHER (기타: detail required)")
            @Nullable
            String reason,

            @Schema(
                    types = {"string", "null"},
                    description = "What happened, at most 500 characters; trimmed, blank = none. Required for OTHER.")
            @Nullable
            String detail) {}

    @Schema(name = "MessageReportFiled")
    record ReportFiled(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The new report's id (UUID v7 string)")
            String id) {}

    @GetMapping("/api/me/conversations")
    @Operation(operationId = "getConversations", summary = "My conversations, newest message first")
    @ApiResponse(responseCode = "200", description = "A page and my unread conversation count")
    MessageResponses.Page conversations(
            @CurrentUserId String callerId,
            @Parameter(description = "Opaque cursor from nextBefore") @RequestParam(required = false) @Nullable
                    String before,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
                    @RequestParam(required = false)
                    @Nullable
                    String limit);

    @GetMapping("/api/me/conversations/{id}/messages")
    @Operation(operationId = "getConversationMessages", summary = "A conversation's messages, newest first")
    @ApiResponse(responseCode = "200", description = "Success")
    MessageResponses.ThreadView thread(
            @CurrentUserId String callerId,
            @PathVariable String id,
            @Parameter(description = "Message id: older than this") @RequestParam(required = false) @Nullable
                    String before,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "30"))
                    @RequestParam(required = false)
                    @Nullable
                    String limit);

    @GetMapping("/api/me/conversations/with/{userId}")
    @Operation(
            operationId = "getConversationWithUser",
            summary = "My conversation with a person, if any (the first message creates it)")
    @ApiResponse(responseCode = "200", description = "Success")
    MessageResponses.WithUser withUser(@CurrentUserId String callerId, @PathVariable String userId);

    @PostMapping(value = "/api/me/messages", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "sendMessage",
            summary = "Send a message; the same clientId again returns the stored message")
    @ApiResponse(responseCode = "201", description = "Stored")
    @ApiResponse(
            responseCode = "409",
            description = "MSG-010 clientId already used for another recipient or text",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    MessageResponses.Sent send(@CurrentUserId String callerId, @RequestBody SendRequest body);

    @PostMapping(value = "/api/me/conversations/{id}/read", consumes = "application/json")
    @Operation(operationId = "readConversation", summary = "Mark read up to a message (never moves back)")
    @ApiResponse(responseCode = "200", description = "Updated")
    MessageResponses.ReadResult read(
            @CurrentUserId String callerId, @PathVariable String id, @RequestBody ReadRequest body);

    @GetMapping("/api/messages/recipients")
    @Operation(
            operationId = "findMessageRecipient",
            summary = "Find one person by exact 닉네임#태그 (never a list); 30 per minute")
    @ApiResponse(responseCode = "200", description = "Found")
    MessageResponses.RecipientResponse recipient(
            @CurrentUserId String callerId, @RequestParam(required = false) @Nullable String handle);

    @GetMapping("/api/me/message-settings")
    @Operation(operationId = "getMessageSettings", summary = "Who may send me new messages")
    @ApiResponse(responseCode = "200", description = "Success")
    Settings settings(@CurrentUserId String callerId);

    @PutMapping(value = "/api/me/message-settings", consumes = "application/json")
    @Operation(operationId = "putMessageSettings", summary = "Choose who may send me new messages")
    @ApiResponse(responseCode = "200", description = "Updated")
    Settings settings(@CurrentUserId String callerId, @RequestBody Settings body);

    /**
     * 신고 a message I received (ruling R26). Shares the {@code report} budget with {@code POST /api/reports} (5 per 10
     * minutes, the same rules as any report: no dedupe). Files the report only: nothing is blocked or deleted.
     */
    @PostMapping(value = "/api/me/messages/{id}/report", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @RateLimited(key = "report", permits = 5, windowSeconds = 600)
    @Operation(
            operationId = "reportMessage",
            summary = "Report a message I received; moderation keeps a snapshot of it")
    @ApiResponse(responseCode = "201", description = "Filed")
    @ApiResponse(
            responseCode = "400",
            description =
                    "MOD-005 OTHER needs a detail; MOD-006 detail over 500 characters; MSG-010 malformed id or reason",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    @ApiResponse(
            responseCode = "404",
            description =
                    "MSG-011 not a message I received (mine, not my conversation, unknown or older than 90 days); MOD-002 the sender's account is gone",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
    ReportFiled report(@CurrentUserId String callerId, @PathVariable String id, @RequestBody ReportRequest body);
}
