package com.jeeklee.loft.social.api.api;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.request.FriendRequests;
import com.jeeklee.loft.social.api.response.FriendsResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.*;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Friends")
@SecurityRequirement(name = "session")
@RequestMapping(produces = "application/json")
@ApiResponse(
        responseCode = "400",
        description = "SOC-001 malformed handle; SOC-004 self",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "403",
        description = "SOC-003 requests disabled; COM-403 CSRF",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "404",
        description = "SOC-002 unknown or blocked user; SOC-009 missing relation",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "409",
        description = "SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
@ApiResponse(
        responseCode = "429",
        description = "SOC-008 request creation limit",
        content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
public interface FriendsApi {
    @GetMapping("/api/friends")
    @Operation(operationId = "getFriends", summary = "My friends, received and sent requests")
    @ApiResponse(responseCode = "200", description = "Success")
    FriendsResponses.ListView list(@CurrentUserId String callerId);

    @PostMapping("/api/friends/requests")
    @Operation(operationId = "requestFriend", summary = "Request a friend by exact handle or user ID")
    @ApiResponse(responseCode = "201", description = "Created or mutual friendship")
    @ApiResponse(responseCode = "200", description = "Existing outgoing request")
    ResponseEntity<FriendRequests.Result> send(
            @CurrentUserId String callerId, @Valid @RequestBody FriendRequests.Create body);

    @PostMapping("/api/friends/requests/{userId}/accept")
    @Operation(operationId = "acceptFriendRequest", summary = "Accept a received request")
    @ApiResponse(responseCode = "200", description = "Accepted")
    void accept(@CurrentUserId String callerId, @PathVariable UUID userId);

    @PostMapping("/api/friends/requests/{userId}/decline")
    @Operation(operationId = "declineFriendRequest", summary = "Quietly decline a received request")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Declined")
    void decline(@CurrentUserId String callerId, @PathVariable UUID userId);

    @DeleteMapping("/api/friends/requests/{userId}")
    @Operation(operationId = "cancelFriendRequest", summary = "Cancel my outgoing request")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Cancelled")
    void cancel(@CurrentUserId String callerId, @PathVariable UUID userId);

    @DeleteMapping("/api/friends/{userId}")
    @Operation(operationId = "unfriend", summary = "Remove a friendship for both users")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Removed")
    void unfriend(@CurrentUserId String callerId, @PathVariable UUID userId);

    @GetMapping("/api/me/friend-settings")
    @Operation(operationId = "getFriendSettings", summary = "Read whether I accept new requests")
    @ApiResponse(responseCode = "200", description = "Success")
    FriendRequests.Settings settings(@CurrentUserId String callerId);

    @PutMapping("/api/me/friend-settings")
    @Operation(operationId = "putFriendSettings", summary = "Choose whether to accept new requests")
    @ApiResponse(responseCode = "200", description = "Updated")
    FriendRequests.Settings settings(@CurrentUserId String callerId, @Valid @RequestBody FriendRequests.Settings body);
}
