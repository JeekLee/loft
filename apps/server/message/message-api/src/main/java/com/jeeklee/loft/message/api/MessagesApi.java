package com.jeeklee.loft.message.api;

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
 * Exists only while {@code loft.features.messages} is on (404 COM-404 otherwise).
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

    @GetMapping("/api/me/conversations")
    @Operation(operationId = "getConversations", summary = "My conversations, newest message first")
    @ApiResponse(responseCode = "200", description = "A page and my unread conversation count")
    MessageResponses.Page conversations(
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
    MessageResponses.WithUser withUser(@PathVariable String userId);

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
    MessageResponses.Sent send(@RequestBody SendRequest body);

    @PostMapping(value = "/api/me/conversations/{id}/read", consumes = "application/json")
    @Operation(operationId = "readConversation", summary = "Mark read up to a message (never moves back)")
    @ApiResponse(responseCode = "200", description = "Updated")
    MessageResponses.ReadResult read(@PathVariable String id, @RequestBody ReadRequest body);

    @GetMapping("/api/messages/recipients")
    @Operation(
            operationId = "findMessageRecipient",
            summary = "Find one person by exact 닉네임#태그 (never a list); 30 per minute")
    @ApiResponse(responseCode = "200", description = "Found")
    MessageResponses.RecipientResponse recipient(@RequestParam(required = false) @Nullable String handle);

    @GetMapping("/api/me/message-settings")
    @Operation(operationId = "getMessageSettings", summary = "Who may send me new messages")
    @ApiResponse(responseCode = "200", description = "Success")
    Settings settings();

    @PutMapping(value = "/api/me/message-settings", consumes = "application/json")
    @Operation(operationId = "putMessageSettings", summary = "Choose who may send me new messages")
    @ApiResponse(responseCode = "200", description = "Updated")
    Settings settings(@RequestBody Settings body);
}
