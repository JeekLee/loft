/**
 * Generated from apps/server/runnable/server/openapi/loft-api.json by `corepack pnpm --filter @loft/web gen:api`.
 * Do not edit. Import through `@/shared/api/http`.
 */

export interface paths {
    "/api/admin/gatherings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** adminList */
        get: operations["adminList"];
        put?: never;
        /** createAdmin */
        post: operations["createAdmin"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/gatherings/counts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** counts */
        get: operations["counts"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/gatherings/past": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** adminPast */
        get: operations["adminPast"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/gatherings/venues": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** venues */
        get: operations["venues"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/gatherings/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** editAdmin */
        put: operations["editAdmin"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/gatherings/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** cancelAdmin */
        post: operations["cancelAdmin"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/gatherings/{id}/end": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** endAdmin */
        post: operations["endAdmin"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/gatherings/{id}/takedown": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** takedown */
        post: operations["takedown"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/hall-playlist": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The hall's playback state (channelId hall) */
        get: operations["getHallPlaylist"];
        put?: never;
        /** Append a SoundCloud link or an admin upload to the hall playlist */
        post: operations["addToHallPlaylist"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/hall-playlist/delay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set the hall's listener delay D (applies from the next item) */
        put: operations["setHallDelay"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/hall-playlist/soundcloud/resolve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Resolve SoundCloud share text to a canonical public track before widget preview */
        get: operations["resolveHallSoundCloud"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/hall-playlist/{itemId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove an item; removing the playing one plays the next */
        delete: operations["removeFromHallPlaylist"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/hall-playlist/{itemId}/position": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Move an item to an index of the playlist (clamped) */
        put: operations["moveInHallPlaylist"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/notices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** All notices, pinned first then newest, with current author names */
        get: operations["listAdminNotices"];
        put?: never;
        /** Create a notice */
        post: operations["createNotice"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/notices/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Edit a notice without changing its creation time */
        put: operations["editNotice"];
        post?: never;
        /** Delete a notice */
        delete: operations["deleteNotice"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/reports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Reports, newest first (keyset pages) */
        get: operations["listReports"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studio-announcements": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Public studio active announcement counts */
        get: operations["adminAnnouncementSummaries"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studio-applications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Pending studio applications, oldest first */
        get: operations["listStudioApplications"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studio-applications/{id}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Approve: the studio gets the lowest free slot of the lowest floor (a new floor when all are full) */
        post: operations["approveStudioApplication"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studio-applications/{id}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Reject with a reason shown to the applicant */
        post: operations["rejectStudioApplication"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studio-playlists": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Public studios with default playlist counts, by name */
        get: operations["getAdminStudioPlaylists"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Every active studio (the public ones and every allocated one), by floor then slot */
        get: operations["listAdminStudios"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios/{id}/design": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Admin changes a public studio design
         * @description DB-backed ADMIN required. Allocated studio: STU-030 (409); unknown design: STU-029 (400).
         */
        put: operations["adminPutStudioDesign"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios/{id}/door-photo": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Admin removes a current door photo (DB-backed ADMIN) */
        delete: operations["adminDeleteDoorPhoto"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios/{id}/revoke": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Take an allocated studio back with a reason shown to the owner (everyone inside is sent out) */
        post: operations["revokeStudio"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios/{studioId}/announcements": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * admin announcement list
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        get: operations["adminAnnouncementList"];
        put?: never;
        /**
         * admin announcement create
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        post: operations["adminAnnouncementCreate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios/{studioId}/announcements/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * admin announcement edit
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        put: operations["adminAnnouncementEdit"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios/{studioId}/announcements/{id}/take-down": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * admin announcement takedown
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        post: operations["adminAnnouncementTakeDown"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/admin/studios/{studioId}/gatherings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** moderation */
        get: operations["moderation"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/auth/csrf": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Bootstrap the CSRF cookie */
        get: operations["getCsrf"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/auth/refresh": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Rotate the current refresh family
         * @description Requires same Origin/Referer and double-submit CSRF; independent of ACCESS expiry. No bearer body.
         */
        post: operations["refreshAuth"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/friends": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** My friends, received and sent requests */
        get: operations["getFriends"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/friends/requests": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Request a friend by exact handle or user ID */
        post: operations["requestFriend"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/friends/requests/{userId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Cancel my outgoing request */
        delete: operations["cancelFriendRequest"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/friends/requests/{userId}/accept": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Accept a received request */
        post: operations["acceptFriendRequest"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/friends/requests/{userId}/decline": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Quietly decline a received request */
        post: operations["declineFriendRequest"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/friends/{userId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove a friendship for both users */
        delete: operations["unfriend"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/gatherings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** publicList */
        get: operations["publicList"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/gatherings/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** one */
        get: operations["one"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Read my entire bag */
        get: operations["getLibrary"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/folders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Create a folder */
        post: operations["createLibraryFolder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/folders/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Delete a folder tree, retaining tracks */
        delete: operations["deleteLibraryFolder"];
        options?: never;
        head?: never;
        /** Rename a folder */
        patch: operations["renameLibraryFolder"];
        trace?: never;
    };
    "/api/library/folders/{id}/move": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Move a folder and descendants */
        post: operations["moveLibraryFolder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/items/enqueue-batch": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Add bag tracks in order, skipping individual failures */
        post: operations["enqueueLibraryBatch"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/items/soundcloud": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Save a SoundCloud track, unioning folders on duplicate */
        post: operations["saveLibrarySoundCloud"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/items/upload": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Add my automatic upload item to folders */
        post: operations["saveLibraryUpload"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/items/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Delete a saved SoundCloud item */
        delete: operations["deleteLibraryItem"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/items/{id}/enqueue": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Enqueue through existing playback rules; PLY errors propagate */
        post: operations["enqueueLibraryItem"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/items/{id}/folders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Replace a track's memberships */
        put: operations["replaceLibraryMemberships"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/items/{id}/folders/{folderId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove one membership */
        delete: operations["removeLibraryMembership"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/library/soundcloud/resolve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Resolve a SoundCloud share text or link without a studio */
        post: operations["resolveLibrarySoundCloud"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/logout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Revoke this browser's refresh family
         * @description CSRF and same-origin required. Missing/already-revoked family and TEMP cleanup are idempotent. Other families and their voice remain active.
         */
        post: operations["logout"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The logged-in user (onboarding = the next missing step, or COMPLETE) */
        get: operations["getMe"];
        put?: never;
        post?: never;
        /**
         * Delete the account
         * @description Irreversible. USER ACCESS only; TEMP is forbidden. Clears this browser auth cookies and closes sockets/voice of the account. Existing copied HTTP ACCESS claims remain usable until expiry (900 seconds plus 30-second skew); refresh rejects deleted accounts.
         */
        delete: operations["deleteMe"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/avatar": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Set (onboarding step 2) or change the avatar look
         * @description One option id per axis of the avatar manifest (assets/art/avatar/avatar-manifest.json). Allowed before onboarding is complete; with a nickname already set it completes onboarding. Setting the same look again changes nothing.
         */
        put: operations["setAvatar"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/blocks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** People I block, newest first (at most 200) */
        get: operations["listBlocks"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/blocks/{userId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Block a user (idempotent)
         * @description Blocking someone already blocked changes nothing.
         */
        put: operations["blockUser"];
        post?: never;
        /**
         * Unblock a user (idempotent)
         * @description Unblocking someone not blocked (or an unknown or deleted id) changes nothing: 204, never 404.
         */
        delete: operations["unblockUser"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/conversations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** My conversations, newest message first */
        get: operations["getConversations"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/conversations/with/{userId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** My conversation with a person, if any (the first message creates it) */
        get: operations["getConversationWithUser"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/conversations/{id}/messages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** A conversation's messages, newest first */
        get: operations["getConversationMessages"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/conversations/{id}/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Mark read up to a message (never moves back) */
        post: operations["readConversation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/friend-settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Read whether I accept new requests */
        get: operations["getFriendSettings"];
        /** Choose whether to accept new requests */
        put: operations["putFriendSettings"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/message-settings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Who may send me new messages */
        get: operations["getMessageSettings"];
        /** Choose who may send me new messages */
        put: operations["putMessageSettings"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/messages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Send a message; the same clientId again returns the stored message */
        post: operations["sendMessage"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/messages/{id}/report": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Report a message I received; moderation keeps a snapshot of it */
        post: operations["reportMessage"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/nickname": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Set (onboarding) or change the nickname
         * @description A change keeps the current tag when the new name with that tag is free; otherwise the server assigns a random free tag.
         */
        put: operations["setNickname"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/notification-preferences": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** My notification settings (defaults when unset) */
        get: operations["getNotificationPreferences"];
        /** Switch friend studio perform alerts on or off */
        put: operations["updateNotificationPreferences"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/notifications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * My notifications from the last 30 days
         * @description Default: newest-first inbox pages. filter=unread-studio: oldest-first unread studio results, capped at 50, nextBefore null; before/limit forbidden.
         */
        get: operations["getNotifications"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/notifications/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Mark my notifications read; foreign and unknown IDs are silently ignored */
        post: operations["readNotifications"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The viewer's active studio, pending application */
        get: operations["getMyStudio"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/announcements": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * my announcement list
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        get: operations["myAnnouncementList"];
        put?: never;
        /**
         * my announcement create
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        post: operations["myAnnouncementCreate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/announcements/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * my announcement edit
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        put: operations["myAnnouncementEdit"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/announcements/{id}/take-down": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * my announcement takedown
         * @description STU-032 public-only admin write; STU-033/034/035 limits; STU-036 period; STU-037 text; STU-038 missing; STU-039 version.
         */
        post: operations["myAnnouncementTakeDown"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/design": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Change the owner's active studio design
         * @description Unknown design: STU-029 (400); not owner: STU-012 (403). Same design is a no-op.
         */
        put: operations["putStudioDesign"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/door-intro": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set the public door introduction (0–80 code points) */
        put: operations["putDoorIntro"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/door-photo": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Upload the processed door PNG
         * @description Raw image/png body; at most 64 KB, exactly 96×96 opaque RGB/RGBA pixels. Returns STU-016/017 (400) for invalid images. Six uploads per hour.
         */
        put: operations["putDoorPhoto"];
        post?: never;
        /** Remove the owner's door photo */
        delete: operations["deleteDoorPhoto"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/door-plate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Choose a plate color; null restores the slot default */
        put: operations["putDoorPlate"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/gatherings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** mine */
        get: operations["mine"];
        put?: never;
        /** createMine */
        post: operations["createMine"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/gatherings/past": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** myPast */
        get: operations["myPast"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/gatherings/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** editMine */
        put: operations["editMine"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/gatherings/{id}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** cancelMine */
        post: operations["cancelMine"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/gatherings/{id}/end": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** endMine */
        post: operations["endMine"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/lock": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Lock the viewer's studio with a password, or change the password
         * @description Guests then need the password to enter; the owner never does. People already inside stay.
         */
        put: operations["lockMyStudio"];
        post?: never;
        /** Remove the password (unlocking an open studio does nothing) */
        delete: operations["unlockMyStudio"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/name": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Rename the viewer's studio */
        put: operations["renameMyStudio"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/regulars": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List regulars of your active allocated studio */
        get: operations["getStudioRegulars"];
        put?: never;
        /** Add by exact NFC name#tag or userId; duplicate adds are idempotent */
        post: operations["addStudioRegular"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/regulars/{userId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove a regular; absent members are idempotent */
        delete: operations["removeStudioRegular"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/studio/return": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Give the viewer's studio back (everyone inside is sent out, the slot is free again) */
        post: operations["returnMyStudio"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/uploads": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** My uploads, newest first, with my storage use */
        get: operations["listMyUploads"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/messages/recipients": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Find one person by exact 닉네임#태그 (never a list); 30 per minute */
        get: operations["findMessageRecipient"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/notices": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Pinned first, then newest; up to 50 notices and unread status */
        get: operations["listNotices"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/notices/seen": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Record now as the user's last seen time */
        post: operations["markNoticesSeen"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/playback/items/{itemId}/media": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** An uploaded item's short-lived audio and cover URLs: its channel's audience and admins only (never broadcast) */
        get: operations["getItemMedia"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/reports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Report a user or a door photo */
        post: operations["reportUser"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studio-applications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Apply for a studio (an admin approves or rejects it; there is no withdraw) */
        post: operations["applyForStudio"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Read an active studio and its current owner */
        get: operations["getStudioInfo"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{id}/door-photo": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Read the current door image
         * @description Session required. Matching version: private immutable cache for one year; absent or stale: 404.
         */
        get: operations["getDoorPhoto"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/announcements": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Read active studio announcements
         * @description Inside the room, owner anywhere, or admin for PUBLIC. Includes next scheduled start/active end as UTC nextChangeAt, without scheduled content.
         */
        get: operations["studioAnnouncements"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/easel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Read an allocated studio's door easel
         * @description Any authenticated member. Active announcements have the room visitor shape and ordering. Requires studio-events; public, unknown and returned studios are 404.
         */
        get: operations["studioEasel"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/gatherings": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** studioList */
        get: operations["studioList"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playback": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** The studio's playback state: for people inside, admins and the owner of an allocated studio */
        get: operations["getStudioPlayback"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playback/delay": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set the listener delay D (applies from the next item): the owner, or an admin for a public studio */
        put: operations["setStudioDelay"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playback/queue-policy": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set the queue policy: allocated studio owner only */
        put: operations["setStudioQueuePolicy"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playback/skip": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Skip the playing item, which must still be itemId */
        post: operations["skipPlaying"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playlist": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Read the studio default playlist */
        get: operations["getStudioPlaylist"];
        put?: never;
        /** Add a SoundCloud track or your own upload */
        post: operations["addToStudioPlaylist"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playlist/soundcloud/resolve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Resolve a default playlist SoundCloud preview */
        get: operations["resolveStudioPlaylistSoundCloud"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playlist/{itemId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove a default playlist song */
        delete: operations["removeFromStudioPlaylist"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/playlist/{itemId}/position": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Reorder within the default playlist */
        put: operations["moveInStudioPlaylist"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/queue": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Queue a SoundCloud link or one of the caller's uploads; it starts at once when nothing plays */
        post: operations["addToQueue"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/queue/soundcloud/resolve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Resolve SoundCloud share text to a canonical public track before widget preview */
        get: operations["resolveStudioSoundCloud"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/queue/{itemId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /** Remove an item; removing the playing one skips it. Your own song even from outside */
        delete: operations["removeFromQueue"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/studios/{studioId}/queue/{itemId}/position": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Move a waiting item to an index of the waiting list (clamped); the playing item cannot move */
        put: operations["moveInQueue"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/uploads": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Upload an mp3
         * @description The title defaults to the ID3 title ("artist - title" when both are set), else the file name without its extension. The cover defaults to the ID3 picture when it is a jpg/png/webp of at most 2 MB.
         */
        post: operations["createUpload"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/uploads/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Delete my upload
         * @description Removes the file and its cover; queue items that play it are removed too.
         */
        delete: operations["deleteUpload"];
        options?: never;
        head?: never;
        /** Change the title of my upload */
        patch: operations["updateUpload"];
        trace?: never;
    };
    "/api/uploads/{id}/cover": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /** Set or replace the cover of my upload */
        put: operations["replaceUploadCover"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/voice/token": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * A LiveKit join token for the building's voice room
         * @description Room loft-<worldId>, identity = the user id, name = the nickname name. Grants: join, subscribe, publish the microphone only (no camera, screen or data). Who hears whom is enforced by the clients' subscription permissions from VoiceAudibleSet, not by the token. Valid 10 minutes; ask again before each (re)connect.
         */
        post: operations["createVoiceToken"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/oauth2/authorization/google": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Start the Google login (a browser navigation, not a fetch)
         * @description Redirects to Google. Google returns to /login/oauth2/code/google; then 302 to /onboarding (no nickname yet) or /, or to /login?error[=code] on failure.
         */
        get: operations["loginWithGoogle"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        AdminGatheringVenues: {
            items: components["schemas"]["VenueCount"][];
            nextChangeAt: string | null;
            /** Format: date-time */
            serverNow: string;
        };
        AdminNotice: {
            author: components["schemas"]["NoticeAuthor"] | null;
            body: string;
            /** Format: date-time */
            createdAt: string;
            id: string;
            pinned: boolean;
            title: string;
            /** Format: date-time */
            updatedAt: string;
        };
        AdminReport: {
            context: components["schemas"]["ReportContext"];
            /** Format: date-time */
            createdAt: string;
            detail: string | null;
            id: string;
            /** @enum {string} */
            reason: "HARASSMENT" | "SEXUAL" | "SPAM" | "OTHER";
            reporterId: string;
            /** @description Reporter's nickname now (name#tag); null once the account is deleted */
            reporterName: string | null;
            subject: components["schemas"]["AdminReportSubject"];
            targetId: string;
            /** @description Target's nickname now (name#tag); null once the account is deleted */
            targetName: string | null;
        };
        AdminReportMessage: {
            /** @description The text exactly as sent (plain text) */
            body: string;
            conversationId: string;
            messageId: string;
            /** Format: date-time */
            sentAt: string;
        };
        AdminReportPage: {
            items: components["schemas"]["AdminReport"][];
            /** @description Pass as ?cursor= for the next page; null on the last page */
            nextCursor: string | null;
        };
        AdminReportSubject: {
            /** Format: int64 */
            currentPhotoVersion: number;
            /** Format: int32 */
            floor: number | null;
            /** @enum {string} */
            kind: "MEMBER" | "DOOR_PHOTO" | "MESSAGE";
            /** @description The reported 쪽지 as filed (kind MESSAGE); null for the other kinds */
            message: components["schemas"]["AdminReportMessage"] | null;
            /** Format: int64 */
            photoVersion: number | null;
            /** Format: int32 */
            slot: number | null;
            studioId: string | null;
            studioName: string | null;
        };
        AdminStudio: {
            /**
             * Format: date-time
             * @description When it was allocated; null for a public studio
             */
            allocatedAt: string | null;
            /**
             * Format: int64
             * @description Non-ended announcements (active and scheduled)
             */
            announcementCount: number;
            design: string;
            /** Format: int64 */
            doorPhotoVersion: number;
            /**
             * Format: int32
             * @description Floor number (1 = hall)
             * @example 2
             */
            floor: number;
            /** @description Studio id: UUID v7, or public-1/public-2 */
            id: string;
            /** @enum {string} */
            kind: "PUBLIC" | "ALLOCATED";
            locked: boolean;
            name: string;
            /** @description The owner; null for a public studio */
            owner: components["schemas"]["StudioUserRef"] | null;
            /**
             * Format: int32
             * @description Slot on the floor, 1-4
             * @example 1
             */
            slot: number;
        };
        AdminStudioApplication: {
            applicant: components["schemas"]["StudioUserRef"];
            /** @description Application id (UUID v7) */
            id: string;
            intro: string;
            name: string;
            /** Format: date-time */
            submittedAt: string;
        };
        AnnouncementCreateRequest: {
            body: string;
            /** Format: date */
            endDate: string | null;
            pinned: boolean;
            /** Format: date */
            startDate: string;
            title: string;
        };
        AnnouncementEditRequest: {
            body: string;
            /** Format: date */
            endDate: string | null;
            pinned: boolean;
            /** Format: date */
            startDate: string;
            title: string;
            /** Format: int64 */
            version: number;
        };
        AnnouncementItem: {
            body: string;
            /** Format: date */
            endDate: string | null;
            /** Format: date-time */
            endedAt: string | null;
            id: string;
            pinned: boolean;
            /** Format: date */
            startDate: string;
            /** @enum {string} */
            state: "SCHEDULED" | "ACTIVE" | "ENDED";
            title: string;
            /** Format: int64 */
            version: number;
        };
        AnnouncementManagement: {
            ended: components["schemas"]["AnnouncementItem"][];
            items: components["schemas"]["AnnouncementItem"][];
        };
        AnnouncementSummary: {
            /** Format: int64 */
            activeCount: number;
            name: string;
            studioId: string;
        };
        AnnouncementVersionRequest: {
            /** Format: int64 */
            version: number;
        };
        AnnouncementVisitor: {
            items: components["schemas"]["AnnouncementItem"][];
            /** Format: date-time */
            nextChangeAt: string | null;
            /** Format: int64 */
            revision: number;
        };
        AvatarRequest: {
            /**
             * @description Manifest axis accessory
             * @example none
             */
            accessory: string;
            /**
             * @description Manifest axis hairColor
             * @example brown
             */
            hairColor: string;
            /**
             * @description Manifest axis hairStyle
             * @example short
             */
            hairStyle: string;
            /**
             * @description Manifest axis outfit
             * @example tee
             */
            outfit: string;
            /**
             * @description Manifest axis skin
             * @example tone-2
             */
            skin: string;
        };
        BlockedUser: {
            /**
             * Format: date-time
             * @description When the block began
             */
            blockedAt: string;
            /**
             * @description Nickname name now; null once the account is deleted
             * @example 루나
             */
            name: string | null;
            /**
             * @description 4-digit tag now; null once the account is deleted
             * @example 0427
             */
            tag: string | null;
            /** @description The blocked user's id (UUID string) */
            userId: string;
        };
        ConversationLastMessage: {
            /** Format: date-time */
            createdAt: string;
            id: string;
            /** @enum {string} */
            kind: "TEXT" | "GATHERING_INVITE";
            /** @description One line, at most 80 code points */
            preview: string;
            senderIsMe: boolean;
        };
        ConversationPage: {
            items: components["schemas"]["ConversationSummary"][];
            /** @description Opaque cursor */
            nextBefore: string | null;
            /** Format: int64 */
            unreadConversations: number;
        };
        ConversationReadResult: {
            conversation: components["schemas"]["ConversationSummary"];
            /** Format: int64 */
            unreadConversations: number;
        };
        ConversationSummary: {
            /** @description Whether I can send to them right now */
            canSend: boolean;
            counterpart: components["schemas"]["Counterpart"];
            id: string;
            lastMessage: components["schemas"]["ConversationLastMessage"] | null;
            /** @description The MSG- code that would refuse my next send; null when canSend */
            refusal: string | null;
            /** Format: int32 */
            unreadCount: number;
        };
        ConversationThread: {
            conversation: components["schemas"]["ConversationSummary"];
            /** @description The counterpart read up to this message (읽음) */
            counterpartReadUpTo: string | null;
            /** @description Newest first */
            items: components["schemas"]["MessageItem"][];
            nextBefore: string | null;
        };
        ConversationWithUser: {
            /** @description Null until the first message creates it */
            conversation: components["schemas"]["ConversationSummary"] | null;
            counterpart: components["schemas"]["RecipientCounterpart"];
        };
        /** @description The other person; deleted accounts have no name */
        Counterpart: {
            deleted: boolean;
            displayName: string | null;
            friend: boolean;
            tag: string | null;
            /** Format: uuid */
            userId: string;
        };
        CreateGatheringRequest: {
            /**
             * Format: uuid
             * @description Required for create; retries return the stored gathering
             */
            clientId: string;
            /** Format: date */
            date: string;
            description: string;
            end: string;
            /** @enum {unknown} */
            kind: "PERFORMANCE" | "LISTENING" | "JAM" | "MEETUP";
            notifyFriends?: boolean;
            start: string;
            title: string;
            /**
             * Format: int32
             * @description Required for edit; ignored for create
             */
            version?: number;
        };
        DelayRequest: {
            /**
             * Format: int32
             * @description 400-1500 ms in steps of 50 (PLY-009 otherwise)
             * @example 500
             */
            delayMs: number;
        };
        DesignRequest: {
            /** @enum {string} */
            design: "default" | "listening" | "recording" | "vinyl" | "live";
        };
        DesignResponse: {
            design: string;
        };
        EaselOwner: {
            displayName: string;
            tag: string;
            userId: string;
        };
        EditGatheringRequest: {
            /**
             * Format: uuid
             * @description Required for create; retries return the stored gathering
             */
            clientId?: string;
            /** Format: date */
            date: string;
            description: string;
            end: string;
            /** @enum {unknown} */
            kind: "PERFORMANCE" | "LISTENING" | "JAM" | "MEETUP";
            notifyFriends?: boolean;
            start: string;
            title: string;
            /**
             * Format: int32
             * @description Required for edit; ignored for create
             */
            version: number;
        };
        Enqueue: {
            perform?: boolean;
            studioId: string;
        };
        EnqueueBatch: {
            itemIds: string[];
            studioId: string;
            /** @enum {string} */
            target: "QUEUE" | "PLAYLIST";
        };
        /** @description Every error body (ErrorResponse) */
        ErrorResponse: {
            /**
             * @description e.g. COM-401, IDN-001
             * @example IDN-001
             */
            code: string;
            /** @description Human-readable, English */
            message: string;
            /** Format: date-time */
            timestamp: string;
        };
        FolderCreate: {
            name: string;
            /** Format: uuid */
            parentId?: string;
        };
        FolderMove: {
            /** Format: uuid */
            parentId?: string;
        };
        FolderRename: {
            name: string;
        };
        Folders: {
            folderIds: string[];
        };
        Friend: {
            presence: components["schemas"]["FriendPresence"];
            studio: components["schemas"]["FriendOwnedStudio"] | null;
            user: components["schemas"]["FriendUser"];
        };
        FriendAvatar: {
            accessory: string;
            hairColor: string;
            hairStyle: string;
            outfit: string;
            skin: string;
        };
        FriendOwnedStudio: {
            /** Format: int32 */
            floorNumber: number;
            id: string;
            locked: boolean;
            name: string;
        };
        FriendPendingRequest: {
            /** Format: date-time */
            createdAt: string;
            user: components["schemas"]["FriendUser"];
        };
        /** @description The friend performs live in their own studio here */
        FriendPerforming: {
            /** Format: int32 */
            floor: number;
            /** Format: int32 */
            slot: number;
        };
        FriendPresence: {
            floor: components["schemas"]["FriendPresenceFloor"] | null;
            performing: components["schemas"]["FriendPerforming"] | null;
            /** @enum {string} */
            status: "ONLINE" | "AWAY" | "OFFLINE";
            studio: components["schemas"]["FriendPresenceStudio"] | null;
        };
        FriendPresenceFloor: {
            id: string;
            /** Format: int32 */
            number: number;
        };
        FriendPresenceStudio: {
            id: string;
            locked: boolean;
            name: string;
        };
        FriendRequestCreate: {
            handle?: string;
            /** Format: uuid */
            userId?: string;
        };
        FriendRequestResult: {
            /** @enum {string} */
            result: "SENT" | "FRIENDS";
        };
        FriendSettings: {
            acceptsRequests: boolean;
        };
        FriendUser: {
            avatar: components["schemas"]["FriendAvatar"];
            nickname: string;
            tag: string;
            userId: string;
        };
        FriendsList: {
            acceptsRequests: boolean;
            friends: components["schemas"]["Friend"][];
            received: components["schemas"]["FriendPendingRequest"][];
            sent: components["schemas"]["FriendPendingRequest"][];
        };
        GatheringCreated: {
            gathering: components["schemas"]["GatheringItem"];
            /** Format: int32 */
            invitedCount: number;
        };
        GatheringForm: {
            /**
             * Format: uuid
             * @description Required for create; retries return the stored gathering
             */
            clientId?: string;
            /** Format: date */
            date: string;
            description: string;
            end: string;
            /** @enum {unknown} */
            kind: "PERFORMANCE" | "LISTENING" | "JAM" | "MEETUP";
            notifyFriends?: boolean;
            start: string;
            title: string;
            /**
             * Format: int32
             * @description Required for edit; ignored for create
             */
            version?: number;
        };
        GatheringItem: {
            cancelReason: ("OWNER" | "ADMIN" | "TAKEDOWN" | "STUDIO_CLOSED" | "OWNER_DELETED") | null;
            description: string;
            /** Format: date-time */
            endsAt: string;
            id: string;
            /** Format: int32 */
            invitedCount?: number;
            /** @enum {string} */
            kind: "PERFORMANCE" | "LISTENING" | "JAM" | "MEETUP";
            notifyFriends?: boolean;
            ownerIsFriend: boolean;
            /** Format: date-time */
            scheduledEndsAt: string;
            /** Format: date-time */
            startsAt: string;
            /** @enum {string} */
            state: "SCHEDULED" | "LIVE" | "ENDED" | "CANCELLED";
            title: string;
            venue: components["schemas"]["VenueItem"];
            /** Format: int32 */
            version: number;
        };
        GatheringPage: {
            /** Format: int32 */
            friendCount?: number;
            items: components["schemas"]["GatheringItem"][];
            /** Format: int32 */
            maxScheduled?: number;
            nextChangeAt: string | null;
            /** Format: int32 */
            pastCount?: number;
            /** Format: int32 */
            scheduledCount?: number;
            /** Format: date-time */
            serverNow: string;
        };
        GatheringTakenDown: {
            id: string;
            /** @enum {unknown} */
            state: "CANCELLED";
            /** @enum {unknown} */
            takenDown: true;
        };
        GatheringVersion: {
            /** Format: int32 */
            version: number;
        };
        HallAddRequest: {
            /**
             * Format: int32
             * @description SOUNDCLOUD: required length measured by the adder widget, 1 s-20 min
             */
            durationMs?: number;
            /**
             * @description UPLOAD (default) or SOUNDCLOUD
             * @enum {string}
             */
            source?: "UPLOAD" | "SOUNDCLOUD";
            /** @description UPLOAD: one of the caller's own uploads */
            uploadId?: string;
            /** @description SOUNDCLOUD: public track link */
            url?: string;
        };
        IntroRequest: {
            intro?: string;
        };
        Library: {
            folders: components["schemas"]["LibraryFolder"][];
            items: components["schemas"]["LibraryItem"][];
            limits: components["schemas"]["LibraryLimits"];
        };
        LibraryBatchAdded: {
            /** Format: uuid */
            itemId: string;
            queued: components["schemas"]["LibraryPlaybackItem"];
        };
        LibraryBatchResult: {
            added: components["schemas"]["LibraryBatchAdded"][];
            skipped: components["schemas"]["LibraryBatchSkipped"][];
        };
        LibraryBatchSkipped: {
            code: string;
            /** Format: uuid */
            itemId: string;
            /** @enum {string} */
            reason: "DUPLICATE" | "QUEUE_FULL" | "UNPLAYABLE" | "NOT_FOUND" | "UNAVAILABLE" | "FAILED";
        };
        LibraryFolder: {
            /** Format: date-time */
            createdAt: string;
            /** Format: uuid */
            id: string;
            name: string;
            /** Format: uuid */
            parentId: string | null;
        };
        LibraryItem: {
            /** Format: date-time */
            addedAt: string;
            artist: string | null;
            artworkUrl: string | null;
            /** Format: int32 */
            durationMs: number;
            folderAddedAt: {
                [key: string]: string;
            };
            folderIds: string[];
            hasCover: boolean;
            /** Format: uuid */
            id: string;
            playable: boolean;
            /** @enum {string} */
            source: "UPLOAD" | "SOUNDCLOUD";
            title: string;
            trackId: string | null;
            /** Format: uuid */
            uploadId: string | null;
            url: string | null;
        };
        LibraryLimits: {
            /** Format: int32 */
            folderNameMax: number;
            /** Format: int32 */
            maxDepth: number;
            /** Format: int32 */
            maxFolders: number;
            /** Format: int32 */
            maxItems: number;
        };
        LibraryPlaybackAddedBy: {
            id: string;
            name: string;
        };
        LibraryPlaybackItem: {
            addedBy: components["schemas"]["LibraryPlaybackAddedBy"];
            /** Format: int32 */
            durationMs: number;
            hasCover: boolean;
            id: string;
            perform: boolean;
            /** @enum {string} */
            source: "UPLOAD" | "SOUNDCLOUD";
            sourceRef: string;
            sourceUrl: string | null;
            thumbnailUrl: string | null;
            title: string;
        };
        LibrarySoundCloudResolved: {
            artist: string;
            artworkUrl: string | null;
            title: string;
            trackId: string;
            url: string;
        };
        MessageItem: {
            /** @description Plain text; render as text only */
            body: string;
            conversationId: string;
            /** Format: date-time */
            createdAt: string;
            gatheringId: string | null;
            id: string;
            /** @enum {string} */
            kind: "TEXT" | "GATHERING_INVITE";
            /** Format: uuid */
            senderId: string;
        };
        MessageRecipient: {
            counterpart: components["schemas"]["RecipientCounterpart"];
        };
        MessageReportFiled: {
            /** @description The new report's id (UUID v7 string) */
            id: string;
        };
        MessageSettings: {
            /** @enum {string} */
            receive: "EVERYONE" | "FRIENDS" | "NOBODY";
        };
        MyStudio: {
            design: string;
            doorIntro: string;
            /** Format: int64 */
            doorPhotoVersion: number;
            /**
             * Format: int32
             * @description Floor number, 2 and up
             * @example 2
             */
            floor: number;
            /** @description Studio id (UUID v7) */
            id: string;
            intro: string;
            /** @description True while a password is set */
            locked: boolean;
            name: string;
            /** @enum {string|null} */
            plateColor: "VIOLET" | "MINT" | "AMBER" | "PINK" | "SKY" | "ORANGE" | "LEAF" | "BONE" | null;
            /**
             * Format: int32
             * @description Slot on the floor, 1-4
             * @example 1
             */
            slot: number;
        };
        MyStudioApplication: {
            /** @description Application id (UUID v7) */
            id: string;
            intro: string;
            name: string;
            /** @enum {string} */
            status: "PENDING";
            /** Format: date-time */
            submittedAt: string;
        };
        MyStudioState: {
            /** @description The viewer's pending application, or null */
            application: components["schemas"]["MyStudioApplication"] | null;
            /** @description The viewer's active studio, or null */
            studio: components["schemas"]["MyStudio"] | null;
        };
        MyUploads: {
            /** @description Newest first */
            items: components["schemas"]["Upload"][];
            /**
             * Format: int64
             * @description The quota (200 MB)
             */
            limitBytes: number;
            /**
             * Format: int64
             * @description Bytes used by every mp3 and cover
             */
            usedBytes: number;
        };
        NicknameRequest: {
            /**
             * @description Wanted name, 2-12 characters (Hangul syllables, Latin letters, digits, '_', inner spaces). Normalized by the server (NFC, trimmed, runs of spaces collapsed).
             * @example 루나
             */
            name: string;
        };
        Notice: {
            body: string;
            /** Format: date-time */
            createdAt: string;
            id: string;
            pinned: boolean;
            title: string;
            /** Format: date-time */
            updatedAt: string;
        };
        NoticeAuthor: {
            name: string;
            tag: string;
        };
        NoticeList: {
            notices: components["schemas"]["Notice"][];
            unread: boolean;
        };
        NoticeRequest: {
            /**
             * @description Body, 1–2000 code points after trimming; CRLF and CR become LF
             * @example 반가워요
             *     함께 곡 들어요
             */
            body: string;
            /** @description Pinned notices come first */
            pinned: boolean;
            /**
             * @description Title, 1–60 code points after trimming
             * @example 새 소식
             */
            title: string;
        };
        NotificationActor: {
            displayName: string | null;
            tag: string | null;
            /** Format: uuid */
            userId: string;
        };
        NotificationFriendRequest: {
            /** @enum {string} */
            state: "PENDING" | "ACCEPTED" | "DECLINED" | "CANCELLED";
        };
        NotificationItem: {
            actor: components["schemas"]["NotificationActor"] | null;
            /** Format: date-time */
            createdAt: string;
            friendRequest: components["schemas"]["NotificationFriendRequest"] | null;
            id: string;
            /** @enum {string} */
            kind: "STUDIO_APPROVED" | "STUDIO_REJECTED" | "STUDIO_REVOKED" | "FRIEND_REQUEST_RECEIVED" | "FRIEND_REQUEST_ACCEPTED" | "FRIEND_PERFORM_STARTED" | "MESSAGE_RECEIVED";
            message: components["schemas"]["NotificationMessage"] | null;
            perform: components["schemas"]["NotificationPerform"] | null;
            read: boolean;
            studio: components["schemas"]["NotificationStudio"] | null;
        };
        /** @description Unread messages from the actor collapsed into one item: how many, the newest one's conversation and one-line preview (at most 80 code points) */
        NotificationMessage: {
            conversationId: string;
            /** Format: int32 */
            count: number;
            preview: string;
        };
        NotificationPage: {
            items: components["schemas"]["NotificationItem"][];
            nextBefore: string | null;
            /** Format: int64 */
            unreadCount: number;
        };
        /** @description A friend's perform in their own studio; live=false once it ended (no visit action) */
        NotificationPerform: {
            /** Format: int32 */
            floor: number;
            live: boolean;
            /** Format: int32 */
            slot: number;
            studioId: string;
        };
        NotificationPreferences: {
            friendPerform: boolean;
        };
        NotificationPreferencesRequest: {
            friendPerform: boolean;
        };
        NotificationReadRequest: {
            ids: string[];
        };
        NotificationReadResult: {
            /** Format: int64 */
            unreadCount: number;
        };
        NotificationStudio: {
            /** Format: int32 */
            floor: number | null;
            name: string;
            reason: string | null;
            /** Format: int32 */
            slot: number | null;
        };
        NowPlaying: {
            /**
             * Format: int32
             * @description D fixed for this item at its start
             */
            delayMs: number;
            fromPlaylist: boolean;
            item: components["schemas"]["PlaybackItem"];
            /**
             * Format: int64
             * @description Server epoch ms the item starts at
             */
            startedAtServerMs: number;
        };
        PhotoVersion: {
            /** Format: int64 */
            version: number;
        };
        PlateRequest: {
            /** @enum {string} */
            color?: "VIOLET" | "MINT" | "AMBER" | "PINK" | "SKY" | "ORANGE" | "LEAF" | "BONE";
        };
        Playback: {
            /** @description studio:<studioId> or hall */
            channelId: string;
            /**
             * Format: int32
             * @description D setting, applies from the next item
             */
            listenerDelayMs: number;
            /** @description null when nothing plays */
            nowPlaying: components["schemas"]["NowPlaying"] | null;
            /** Format: int32 */
            playlistIndex: number;
            playlistNext: components["schemas"]["PlaybackItem"][];
            /** Format: int32 */
            playlistSize: number;
            /** @enum {string} */
            queuePolicy: "ANYONE" | "OWNER_AND_REGULARS";
            /** @description A queue's waiting items; the hall's whole playlist */
            upcoming: components["schemas"]["PlaybackItem"][];
            /**
             * Format: int64
             * @description Strictly increasing per channel, also across restarts
             */
            version: number;
        };
        PlaybackAddedBy: {
            /** @description Their nickname name (no #tag) when they added it */
            name: string;
            userId: string;
        };
        PlaybackItem: {
            addedBy: components["schemas"]["PlaybackAddedBy"];
            /** Format: int32 */
            durationMs: number;
            hasCover: boolean;
            /** @description Item id (UUID v7) */
            id: string;
            perform: boolean;
            /** @enum {string} */
            source: "UPLOAD" | "SOUNDCLOUD";
            /** @description SoundCloud numeric track id or upload id */
            sourceRef: string;
            /** @description Canonical SoundCloud permalink for the credit link; null for other sources */
            sourceUrl: string | null;
            /** @description SoundCloud public thumbnail; null for an upload */
            thumbnailUrl: string | null;
            title: string;
        };
        PlaybackMedia: {
            audioUrl: string;
            coverUrl: string | null;
            /** Format: int32 */
            encoderDelaySamples: number | null;
            /** Format: int32 */
            encoderPaddingSamples: number | null;
            /**
             * Format: date-time
             * @description When the URLs stop working
             */
            expiresAt: string;
        };
        PositionRequest: {
            /**
             * Format: int32
             * @description 0 = next; past the end = last
             * @example 0
             */
            index: number;
        };
        QueueAddRequest: {
            /**
             * Format: int32
             * @description SOUNDCLOUD: required length measured by the adder widget, 1 s-20 min; ignored for uploads
             */
            durationMs?: number;
            /** @description UPLOAD: an M6 perform song; default false */
            perform?: boolean;
            /** @enum {string} */
            source: "UPLOAD" | "SOUNDCLOUD";
            /** @description UPLOAD: one of the caller's own uploads */
            uploadId?: string;
            /** @description SOUNDCLOUD: public track link */
            url?: string;
        };
        QueuePolicyRequest: {
            /** @enum {string} */
            policy: "ANYONE" | "OWNER_AND_REGULARS";
        };
        ReadConversationRequest: {
            upTo: string;
        };
        /** @description A person before (or besides) a conversation, with whether I can send to them right now (R33) */
        RecipientCounterpart: {
            /** @description Whether I can send to them right now */
            canSend: boolean;
            deleted: boolean;
            displayName: string | null;
            friend: boolean;
            /** @description The MSG- code that would refuse my next send; null when canSend */
            refusal: string | null;
            tag: string | null;
            /** Format: uuid */
            userId: string;
        };
        ReportContext: {
            /** Format: date-time */
            capturedAt: string;
            /** @description Floor both were on, when known */
            floorId: string | null;
            /** @description Reporter's position then; null when unknown */
            reporterPosition: components["schemas"]["ReportContextPosition"] | null;
            /**
             * @description The target's nickname then (name#tag); null if they had none
             * @example 루나#0427
             */
            targetNickname: string | null;
            /** @description Target's position then; null when unknown */
            targetPosition: components["schemas"]["ReportContextPosition"] | null;
        };
        ReportContextPosition: {
            /** Format: double */
            x: number;
            /** Format: double */
            y: number;
        };
        ReportFiled: {
            /** @description The new report's id (UUID v7 string) */
            id: string;
        };
        ReportMessageRequest: {
            /** @description What happened, at most 500 characters; trimmed, blank = none. Required for OTHER. */
            detail?: string | null;
            /**
             * @description HARASSMENT (괴롭힘·욕설), SEXUAL (성적인 내용), SPAM (스팸·광고), OTHER (기타: detail required)
             * @enum {string}
             */
            reason: "HARASSMENT" | "SEXUAL" | "SPAM" | "OTHER";
        };
        ReportRequest: {
            /** @description What happened, at most 500 characters; trimmed, blank = none. Required for OTHER. */
            detail?: string | null;
            /**
             * @description HARASSMENT (괴롭힘·욕설), SEXUAL (성적인 내용), SPAM (스팸·광고), OTHER (기타: detail required)
             * @enum {string}
             */
            reason: "HARASSMENT" | "SEXUAL" | "SPAM" | "OTHER";
            subject?: components["schemas"]["ReportSubjectRequest"];
            /** @description Member target; exactly one of targetUserId or subject is required */
            targetUserId?: string | null;
        };
        ReportSubjectRequest: {
            /** @enum {string} */
            kind: "DOOR_PHOTO";
            studioId: string;
        };
        Resolve: {
            input: string;
        };
        SendMessageRequest: {
            /** @description 1–500 characters of plain text */
            body: string;
            /** @description UUID; the same one again is idempotent */
            clientId: string;
            recipientId: string;
        };
        SentMessage: {
            conversation: components["schemas"]["ConversationSummary"];
            message: components["schemas"]["MessageItem"];
        };
        SkipRequest: {
            itemId: string;
        };
        SoundCloudResolveResponse: {
            artworkUrl: string | null;
            title: string;
            /** @description Canonical public SoundCloud track permalink */
            url: string;
        };
        SoundCloudSave: {
            /** Format: int32 */
            durationMs: number;
            folderIds: string[];
            url: string;
        };
        StudioApplicationCreated: {
            /** @description Application id (UUID v7) */
            id: string;
        };
        StudioApplicationRequest: {
            /**
             * @description Introduction, 0-200 characters (line breaks allowed)
             * @example 같이 곡 들어요
             */
            intro: string;
            /**
             * @description Studio name, 1-20 characters on one line after trimming (NFC)
             * @example 루나의 작업실
             */
            name: string;
        };
        StudioApproveResult: {
            /**
             * Format: int32
             * @example 2
             */
            floor: number;
            /**
             * Format: int32
             * @example 1
             */
            slot: number;
            /** @description The new studio's id (UUID v7) */
            studioId: string;
        };
        StudioEasel: {
            announcements: components["schemas"]["AnnouncementItem"][];
            /** Format: int32 */
            floor: number;
            intro: string | null;
            name: string;
            /** Format: date-time */
            nextChangeAt: string | null;
            owner: components["schemas"]["EaselOwner"];
            /** Format: int64 */
            photoVersion: number;
            /**
             * Format: date-time
             * @description Server instant when the response is produced
             */
            serverNow: string;
            /** Format: int32 */
            slot: number;
            studioId: string;
        };
        StudioInfo: {
            design: string;
            doorIntro: string;
            /** Format: int64 */
            doorPhotoVersion: number;
            /** Format: int32 */
            floorNumber: number;
            id: string;
            /** @enum {string} */
            kind: "PUBLIC" | "ALLOCATED";
            locked: boolean;
            name: string;
            /** @description Null for a public studio; null name/tag for a deleted owner */
            owner: components["schemas"]["StudioOwner"] | null;
            /** @enum {string|null} */
            plateColor: "VIOLET" | "MINT" | "AMBER" | "PINK" | "SKY" | "ORANGE" | "LEAF" | "BONE" | null;
            /** Format: int32 */
            slot: number;
            viewerIsRegular: boolean;
        };
        StudioLockRequest: {
            /**
             * Format: password
             * @description Password, 4-32 characters (not trimmed)
             */
            password: string;
        };
        StudioNameRequest: {
            /**
             * @description New studio name, 1-20 characters on one line after trimming (NFC)
             * @example 루나의 작업실
             */
            name: string;
        };
        StudioOwner: {
            name: string | null;
            tag: string | null;
        };
        StudioPlaylist: {
            items: components["schemas"]["PlaybackItem"][];
            /** Format: int32 */
            max: number;
            nowPlayingItemId: string | null;
            studioId: string;
        };
        StudioPlaylistSummary: {
            /** Format: int32 */
            count: number;
            name: string;
            studioId: string;
        };
        StudioReasonRequest: {
            /**
             * @description Reason shown to the user, 1-200 characters after trimming
             * @example 작업실 이름이 규칙에 맞지 않아요
             */
            reason: string;
        };
        StudioRegular: {
            /** Format: date-time */
            addedAt: string;
            name: string;
            tag: string;
            userId: string;
        };
        /** @description Provide exactly one of nickname or userId */
        StudioRegularRequest: {
            /**
             * @description Exact NFC name and four-digit tag; no partial or case-insensitive search
             * @example 루나#0427
             */
            nickname?: string;
            /** @example 0190a3b2-0000-7000-8000-000000000001 */
            userId?: string;
        };
        StudioRegulars: {
            /**
             * Format: int32
             * @example 50
             */
            max: number;
            regulars: components["schemas"]["StudioRegular"][];
        };
        StudioUserRef: {
            /** @description Nickname name; null when the account no longer exists */
            name: string | null;
            /**
             * @description Four-digit nickname tag; null when the account no longer exists
             * @example 0427
             */
            tag: string | null;
            /** @description User id (UUID v7) */
            userId: string;
        };
        Upload: {
            /** @description A read URL of the cover that works for about an hour; null without a cover */
            coverUrl: string | null;
            /** Format: date-time */
            createdAt: string;
            /**
             * Format: int64
             * @description Length in milliseconds
             */
            durationMs: number;
            hasCover: boolean;
            /** @description Upload id (UUID string) */
            id: string;
            /**
             * Format: int64
             * @description The mp3's size in bytes
             */
            sizeBytes: number;
            /** @example 밤편지 */
            title: string;
        };
        UploadForm: {
            /**
             * Format: binary
             * @description Cover image: jpg, png or webp, at most 2 MB
             */
            cover?: string;
            /**
             * Format: binary
             * @description The mp3 (at most 20 MB)
             */
            file: string;
            /** @description Title, 1-100 characters; default from the tags or the file name */
            title?: string;
        };
        UploadPatchRequest: {
            /** @description New title, 1-100 characters after trimming (UPL-006) */
            title?: string | null;
        };
        UploadSave: {
            folderIds: string[];
            /** Format: uuid */
            uploadId: string;
        };
        VenueCount: {
            /** Format: int64 */
            liveCount: number;
            /** Format: int64 */
            scheduledCount: number;
            venue: string;
        };
        VenueItem: {
            floor: number | null;
            /** @enum {unknown} */
            kind: "STUDIO";
            name: string | null;
            slot: number | null;
            studioId: string | null;
            studioKind: ("ALLOCATED" | "PUBLIC") | null;
        };
        Viewer: {
            /** @description null until the avatar step of onboarding */
            avatar: components["schemas"]["ViewerAvatar"] | null;
            /** @description Google account email */
            email: string;
            /** @description User id (UUID v7) */
            id: string;
            /** @description null until the nickname step of onboarding */
            nickname: components["schemas"]["ViewerNickname"] | null;
            /**
             * @description Next onboarding step: NICKNAME (no nickname yet), AVATAR (nickname set, no avatar yet) or COMPLETE. Until COMPLETE only the onboarding calls work and /ws answers 403 IDN-004.
             * @enum {string}
             */
            onboarding: "NICKNAME" | "AVATAR" | "COMPLETE";
            /** @enum {string} */
            role: "USER" | "ADMIN";
        };
        ViewerAvatar: {
            /** @example none */
            accessory: string;
            /** @example brown */
            hairColor: string;
            /** @example short */
            hairStyle: string;
            /** @example tee */
            outfit: string;
            /** @example tone-2 */
            skin: string;
        };
        ViewerNickname: {
            /**
             * @description name#tag
             * @example 루나#0427
             */
            display: string;
            /**
             * @description Normalized name
             * @example 루나
             */
            name: string;
            /**
             * @description 4 digits, 0000-9999
             * @example 0427
             */
            tag: string;
        };
        /** @description A LiveKit join token and the URL to connect with it */
        VoiceToken: {
            /** @description LiveKit access token (JWT), valid 10 minutes; LiveKit refreshes it while connected */
            token: string;
            /**
             * @description LiveKit URL (wss://…) for Room.connect
             * @example wss://lk.loft.jeeklee.com
             */
            url: string;
        };
    };
    responses: {
        /** @description SEC-001: TEMP permits only GET /api/me, PUT /api/me/nickname, PUT /api/me/avatar and public POST /api/logout are allowed */
        OnboardingRequired: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ErrorResponse"];
            };
        };
    };
    parameters: never;
    requestBodies: never;
    headers: never;
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    adminList: {
        parameters: {
            query: {
                venue: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Gatherings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringPage"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    createAdmin: {
        parameters: {
            query: {
                venue: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateGatheringRequest"];
            };
        };
        responses: {
            /** @description Created or idempotently returned */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringCreated"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    counts: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Active gathering counts by studio */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        [key: string]: number;
                    };
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminPast: {
        parameters: {
            query: {
                venue: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Gatherings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringPage"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    venues: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Fixed admin venues */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminGatheringVenues"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    editAdmin: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EditGatheringRequest"];
            };
        };
        responses: {
            /** @description Updated gathering */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    cancelAdmin: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GatheringVersion"];
            };
        };
        responses: {
            /** @description Updated gathering */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    endAdmin: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GatheringVersion"];
            };
        };
        responses: {
            /** @description Updated gathering */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    takedown: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GatheringVersion"];
            };
        };
        responses: {
            /** @description Updated gathering */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getHallPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The state */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Playback"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    addToHallPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["HallAddRequest"];
            };
        };
        responses: {
            /** @description The new item */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PlaybackItem"];
                };
            };
            /** @description PLY-014: invalid or unavailable track; PLY-003: invalid length; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin, or missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-013: no such upload of the caller */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-004: the playlist has 50 songs */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'playback-add', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    setHallDelay: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DelayRequest"];
            };
        };
        responses: {
            /** @description Set */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description PLY-009: outside 400-1500 ms in steps of 50; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin, or missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'playback-delay', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    resolveHallSoundCloud: {
        parameters: {
            query: {
                input: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Canonical permalink, title and nullable artwork */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SoundCloudResolveResponse"];
                };
            };
            /** @description PLY-014: invalid or unavailable public track; input bounded to 2048 characters like add */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'playback-soundcloud-resolve', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-015: SoundCloud could not be reached */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    removeFromHallPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                itemId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Removed */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin, or missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-007: no such item */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'playback-modify', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    moveInHallPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                itemId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PositionRequest"];
            };
        };
        responses: {
            /** @description Moved */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin, or missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-007: no such item */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'playback-modify', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    listAdminNotices: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description All notices */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminNotice"][];
                };
            };
            /** @description COM-401: session required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: forbidden or missing CSRF; IDN-004: onboarding required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    createNotice: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NoticeRequest"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Notice"];
                };
            };
            /** @description BLT-001: title outside 1–60 code points; BLT-002: body outside 1–2000; COM-400: missing fields */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: session required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: forbidden or missing CSRF; IDN-004: onboarding required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-409: concurrent modification */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'bulletin-admin-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    editNotice: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NoticeRequest"];
            };
        };
        responses: {
            /** @description Updated */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Notice"];
                };
            };
            /** @description BLT-001: title outside 1–60 code points; BLT-002: body outside 1–2000; COM-400: missing fields */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: session required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: forbidden or missing CSRF; IDN-004: onboarding required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-404: unknown notice id */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-409: concurrent modification */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'bulletin-admin-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    deleteNotice: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Deleted */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: session required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: forbidden or missing CSRF; IDN-004: onboarding required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-404: unknown notice id */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-409: concurrent modification */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'bulletin-admin-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    listReports: {
        parameters: {
            query?: {
                /** @description nextCursor of the previous page; omit for the newest */
                cursor?: string;
                /** @description Page size, 1-100 (default 20) */
                limit?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description One page */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminReportPage"];
                };
            };
            /** @description COM-400: limit outside 1-100; MOD-007: cursor not from a previous page */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not a service admin; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminAnnouncementSummaries: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Public studio announcement counts */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementSummary"][];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    listStudioApplications: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Pending applications */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminStudioApplication"][];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    approveStudioApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The new studio and where it sits */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["StudioApproveResult"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin, or missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-404: no such application */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-013: the application is not pending; STU-008: the applicant already has a studio */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 60 calls in 60 s (budget 'studio-admin', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    rejectStudioApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StudioReasonRequest"];
            };
        };
        responses: {
            /** @description Rejected */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description STU-014: reason; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin, or missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-404: no such application */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-013: the application is not pending */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 60 calls in 60 s (budget 'studio-admin', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getAdminStudioPlaylists: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StudioPlaylistSummary"][];
                };
            };
        };
    };
    listAdminStudios: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Active studios */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminStudio"][];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminPutStudioDesign: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DesignRequest"];
            };
        };
        responses: {
            /** @description Selected studio design */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["DesignResponse"];
                };
            };
            /** @description STU-031: one change per studio per ten seconds */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminDeleteDoorPhoto: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Photo removed */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-admin-door-photo-delete', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    revokeStudio: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StudioReasonRequest"];
            };
        };
        responses: {
            /** @description Revoked */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description STU-014: reason; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: not an admin, or missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-404: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-013: a public studio, or one that has already ended */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 60 calls in 60 s (budget 'studio-admin', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminAnnouncementList: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Announcement result */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementManagement"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminAnnouncementCreate: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AnnouncementCreateRequest"];
            };
        };
        responses: {
            /** @description Announcement result */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementItem"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminAnnouncementEdit: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AnnouncementEditRequest"];
            };
        };
        responses: {
            /** @description Announcement result */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementItem"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    adminAnnouncementTakeDown: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AnnouncementVersionRequest"];
            };
        };
        responses: {
            /** @description Announcement result */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementItem"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    moderation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Gatherings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringPage"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getCsrf: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Eager XSRF-TOKEN cookie; no session */
            204: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    refreshAuth: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description ACCESS and rotated REFRESH cookies; absolute family deadline unchanged */
            204: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description IDN-901 invalid/revoked/account/version, IDN-902 expired, IDN-904 reused */
            401: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-403: CSRF or external/missing Origin/Referer */
            403: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description IDN-903: previous digest within 3 seconds; no cookies, bounded retry */
            409: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-429: wait Retry-After seconds */
            429: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Seconds until another attempt is allowed */
                    "Retry-After": number;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description IDN-905: dependency unavailable; preserve client login state */
            503: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    getFriends: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["FriendsList"];
                };
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    requestFriend: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FriendRequestCreate"];
            };
        };
        responses: {
            /** @description Existing outgoing request */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["FriendRequestResult"];
                };
            };
            /** @description Created or mutual friendship */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["FriendRequestResult"];
                };
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    cancelFriendRequest: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cancelled */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    acceptFriendRequest: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Accepted */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    declineFriendRequest: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Declined */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    unfriend: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Removed */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    publicList: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Gatherings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringPage"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    one: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"] | components["schemas"]["GatheringTakenDown"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getLibrary: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Library"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    createLibraryFolder: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FolderCreate"];
            };
        };
        responses: {
            /** @description Created */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryFolder"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    deleteLibraryFolder: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Deleted */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    renameLibraryFolder: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FolderRename"];
            };
        };
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryFolder"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    moveLibraryFolder: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FolderMove"];
            };
        };
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryFolder"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    enqueueLibraryBatch: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EnqueueBatch"];
            };
        };
        responses: {
            /** @description Added and skipped tracks */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryBatchResult"];
                };
            };
            /** @description LIB-011: 1-50 distinct item IDs required */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005/006: outside or not a playlist manager */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-010: unknown studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    saveLibrarySoundCloud: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SoundCloudSave"];
            };
        };
        responses: {
            /** @description Existing track refreshed */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryItem"];
                };
            };
            /** @description New track */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryItem"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'playback-soundcloud-resolve', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-015: SoundCloud temporarily unavailable */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    saveLibraryUpload: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UploadSave"];
            };
        };
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryItem"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    deleteLibraryItem: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Deleted */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    enqueueLibraryItem: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["Enqueue"];
            };
        };
        responses: {
            /** @description Queued playback item */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryPlaybackItem"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'playback-add', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-015: SoundCloud temporarily unavailable */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    replaceLibraryMemberships: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["Folders"];
            };
        };
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibraryItem"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    removeLibraryMembership: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
                folderId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Deleted */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    resolveLibrarySoundCloud: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["Resolve"];
            };
        };
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LibrarySoundCloudResolved"];
                };
            };
            /** @description Invalid request or SoundCloud track */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing CSRF or onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Unknown or foreign item/folder */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Library limits or unplayable item */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'playback-soundcloud-resolve', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-015: SoundCloud temporarily unavailable */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    logout: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Family revoked; auth cookies cleared; CSRF regenerated */
            204: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description IDN-901 invalid bearer; IDN-904 reused bearer */
            401: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-403: CSRF or external/missing Origin/Referer */
            403: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description IDN-905: revocation unavailable; logout has not succeeded, retry */
            503: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    getMe: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The viewer */
            200: {
                headers: {
                    "X-Loft-Token-Kind"?: "TEMP" | "ACCESS";
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Viewer"];
                };
            };
            /** @description COM-401: not logged in, or the account no longer exists */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    deleteMe: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Deleted, logged out */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    setAvatar: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AvatarRequest"];
            };
        };
        responses: {
            /** @description The viewer with the new avatar */
            200: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Viewer"];
                };
            };
            /** @description IDN-006: an id is not an option of its axis in the manifest; COM-400: malformed body (an axis missing) */
            400: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-409: concurrent change of the same account, try again */
            409: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'avatar', per user); wait Retry-After seconds */
            429: {
                headers: {
                    "Cache-Control"?: string;
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    /** @description Auth cookies are HttpOnly, host-only, SameSite=Lax, Path=/; Secure in production. Never return bearer in JSON. */
                    "Set-Cookie"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-905: avatar committed but issuance unavailable; TEMP may re-save the same avatar to recover */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    listBlocks: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The block list */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BlockedUser"][];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    blockUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Blocked */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description MOD-001: that is you; COM-400: userId is not a UUID */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MOD-002: no such user (or the account was deleted) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MOD-003: already blocking 200 people */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'block', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    unblockUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Not blocked (any more) */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description MOD-001: that is you; COM-400: userId is not a UUID */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'block', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getConversations: {
        parameters: {
            query?: {
                /** @description Opaque cursor from nextBefore */
                before?: string;
                limit?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description A page and my unread conversation count */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ConversationPage"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getConversationWithUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ConversationWithUser"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getConversationMessages: {
        parameters: {
            query?: {
                /** @description Message id: older than this */
                before?: string;
                limit?: number;
            };
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ConversationThread"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    readConversation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReadConversationRequest"];
            };
        };
        responses: {
            /** @description Updated */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ConversationReadResult"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getFriendSettings: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["FriendSettings"];
                };
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    putFriendSettings: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["FriendSettings"];
            };
        };
        responses: {
            /** @description Updated */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["FriendSettings"];
                };
            };
            /** @description SOC-001 malformed handle; SOC-004 self */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-003 requests disabled; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-002 unknown or blocked user; SOC-009 missing relation */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-005 already friends; SOC-006 friend cap; SOC-007 outgoing cap */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description SOC-008 request creation limit */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getMessageSettings: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Success */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MessageSettings"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    putMessageSettings: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["MessageSettings"];
            };
        };
        responses: {
            /** @description Updated */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MessageSettings"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    sendMessage: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SendMessageRequest"];
            };
        };
        responses: {
            /** @description Stored */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SentMessage"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-010 clientId already used for another recipient or text */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    reportMessage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportMessageRequest"];
            };
        };
        responses: {
            /** @description Filed */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MessageReportFiled"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 5 calls in 600 s (budget 'report', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    setNickname: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NicknameRequest"];
            };
        };
        responses: {
            /** @description The viewer with the new nickname */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Viewer"];
                };
            };
            /** @description IDN-001: name format (length, characters); IDN-002: reserved name; COM-400: malformed body (no name) */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-003: all 10,000 tags of this name are taken; COM-409: concurrent change of the same account (or a repeated tag clash), try again */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 5 calls in 60 s (budget 'nickname', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getNotificationPreferences: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Current settings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["NotificationPreferences"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    updateNotificationPreferences: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NotificationPreferencesRequest"];
            };
        };
        responses: {
            /** @description Stored settings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["NotificationPreferences"];
                };
            };
            /** @description NTF-003 friendPerform must be a boolean */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getNotifications: {
        parameters: {
            query?: {
                before?: string;
                limit?: number;
                /** @description Unread studio card feed; cannot combine with before or limit */
                filter?: "unread-studio";
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Inbox page and total unread count */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["NotificationPage"];
                };
            };
            /** @description NTF-001 ids must contain 1..100 entries; NTF-002 invalid filter, cursor or limit */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    readNotifications: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NotificationReadRequest"];
            };
        };
        responses: {
            /** @description Updated unread count */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["NotificationReadResult"];
                };
            };
            /** @description NTF-001 ids must contain 1..100 entries; NTF-002 invalid filter, cursor or limit */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getMyStudio: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The viewer's studio state */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyStudioState"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    myAnnouncementList: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Announcement result */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementManagement"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    myAnnouncementCreate: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AnnouncementCreateRequest"];
            };
        };
        responses: {
            /** @description Announcement result */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementItem"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    myAnnouncementEdit: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AnnouncementEditRequest"];
            };
        };
        responses: {
            /** @description Announcement result */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementItem"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    myAnnouncementTakeDown: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AnnouncementVersionRequest"];
            };
        };
        responses: {
            /** @description Announcement result */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementItem"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    putStudioDesign: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DesignRequest"];
            };
        };
        responses: {
            /** @description Selected studio design */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["DesignResponse"];
                };
            };
            /** @description STU-031: one change per studio per ten seconds */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    putDoorIntro: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["IntroRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyStudio"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-door-intro', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    putDoorPhoto: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "image/png": string;
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PhotoVersion"];
                };
            };
            /** @description COM-429: more than 6 calls in 3600 s (budget 'studio-door-photo-upload', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    deleteDoorPhoto: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Photo removed */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-door-photo-delete', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    putDoorPlate: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlateRequest"];
            };
        };
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyStudio"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-door-plate', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    mine: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Gatherings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringPage"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    createMine: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CreateGatheringRequest"];
            };
        };
        responses: {
            /** @description Created or idempotently returned */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringCreated"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    myPast: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Gatherings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringPage"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    editMine: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EditGatheringRequest"];
            };
        };
        responses: {
            /** @description Updated gathering */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    cancelMine: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GatheringVersion"];
            };
        };
        responses: {
            /** @description Updated gathering */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    endMine: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["GatheringVersion"];
            };
        };
        responses: {
            /** @description Updated gathering */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringItem"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'gathering-write', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    lockMyStudio: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StudioLockRequest"];
            };
        };
        responses: {
            /** @description Locked */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description STU-011: password; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'studio-lock', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    unlockMyStudio: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Open */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'studio-lock', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    renameMyStudio: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StudioNameRequest"];
            };
        };
        responses: {
            /** @description The studio with its new name */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyStudio"];
                };
            };
            /** @description STU-009: name; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'studio-rename', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getStudioRegulars: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Current regulars; deleted accounts omitted */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StudioRegulars"];
                };
            };
            /** @description STU-021: owner self-add; STU-023: provide exactly one valid nickname or userId */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-004: onboarding incomplete; COM-403: CSRF failure on writes */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-022: no member matches */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-013: no active allocated studio; STU-020: regular cap reached */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    addStudioRegular: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StudioRegularRequest"];
            };
        };
        responses: {
            /** @description Current regulars; duplicate adds preserve addedAt */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StudioRegulars"];
                };
            };
            /** @description STU-021: owner self-add; STU-023: provide exactly one valid nickname or userId */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-004: onboarding incomplete; COM-403: CSRF failure on writes */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-022: no member matches */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-013: no active allocated studio; STU-020: regular cap reached */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-regulars', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    removeStudioRegular: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Removed; absent regulars are idempotent */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description STU-021: owner self-add; STU-023: provide exactly one valid nickname or userId */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-004: onboarding incomplete; COM-403: CSRF failure on writes */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-022: no member matches */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-013: no active allocated studio; STU-020: regular cap reached */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-regulars', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    returnMyStudio: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Returned */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-012: the viewer has no studio; COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 5 calls in 60 s (budget 'studio-return', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    listMyUploads: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description My uploads */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyUploads"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-008: storage unavailable (cover URLs), try again */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    findMessageRecipient: {
        parameters: {
            query?: {
                handle?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Found */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MessageRecipient"];
                };
            };
            /** @description MSG-001 body must be 1–500 characters; MSG-003 self; MSG-010 malformed id, cursor, limit, handle or setting */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 authentication required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-004 not receiving (setting or a hidden block); MSG-005 friends only; MSG-006 you blocked them; COM-403 CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-002 no such person; MSG-009 no such conversation (or not mine) */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MSG-007 daily non-friend quota; MSG-008 too fast: 10 messages or 60 send requests per minute, 30 lookups per minute (Retry-After in seconds) */
            429: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    listNotices: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Notices and whether any notice was created after the last seen time */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["NoticeList"];
                };
            };
            /** @description COM-401: session required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: forbidden or missing CSRF; IDN-004: onboarding required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 60 calls in 60 s (budget 'bulletin-list', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    markNoticesSeen: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Seen time recorded (idempotent) */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: session required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: forbidden or missing CSRF; IDN-004: onboarding required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'bulletin-seen', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getItemMedia: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                itemId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The media */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PlaybackMedia"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005: not in the item's channel */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-007: no such item, a SoundCloud item, or the upload is gone */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 60 calls in 60 s (budget 'playback-media', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    reportUser: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportRequest"];
            };
        };
        responses: {
            /** @description Filed */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ReportFiled"];
                };
            };
            /** @description MOD-004: that is you; MOD-005: OTHER needs a detail; MOD-006: detail over 500 characters; MOD-009: invalid subject; COM-400: malformed body (no target, unknown reason, target not a UUID) */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description MOD-002: no such user; MOD-008: no photo, public or ended studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 5 calls in 600 s (budget 'report', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    applyForStudio: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["StudioApplicationRequest"];
            };
        };
        responses: {
            /** @description The pending application */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["StudioApplicationCreated"];
                };
            };
            /** @description STU-009: name; STU-010: intro; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-008: the viewer already has a studio or a pending application */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 5 calls in 600 s (budget 'studio-apply', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getStudioInfo: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Public or allocated studio information */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["StudioInfo"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description IDN-004: onboarding incomplete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-404: unknown, revoked or returned studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 60 calls in 60 s (budget 'studio-info', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getDoorPhoto: {
        parameters: {
            query: {
                v: number;
            };
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Current sanitized PNG */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "image/png": string;
                };
            };
        };
    };
    studioAnnouncements: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Active announcement content and next transition */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AnnouncementVisitor"];
                };
            };
            /** @description STU-036 invalid period or STU-037 invalid text */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Owner, administrator or room audience required */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description Studio missing or STU-038 announcement missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description STU-032 public-only; STU-033/034/035 limits; STU-039 stale version */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    studioEasel: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Door introduction, owner, photo version and active announcements */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["StudioEasel"];
                };
            };
            /** @description Feature disabled or active allocated studio missing */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    studioList: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Gatherings */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["GatheringPage"];
                };
            };
            /** @description GTH-001…005,013…015 text or schedule refused */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401 login required */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403 admin or CSRF; GTH-010,012 ownership or venue */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-009 not found; COM-404 flag off */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description GTH-006 cap; GTH-007 overlap; GTH-008 stale; GTH-011 wrong state */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 120 calls in 60 s (budget 'gathering-read', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getStudioPlayback: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The state */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Playback"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005: not inside the studio */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    setStudioDelay: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DelayRequest"];
            };
        };
        responses: {
            /** @description Set */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description PLY-009: outside 400-1500 ms in steps of 50; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-006: not the owner (or an admin for a public studio); COM-403: CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'playback-delay', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    setStudioQueuePolicy: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["QueuePolicyRequest"];
            };
        };
        responses: {
            /** @description Set */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-400: malformed body or unknown policy */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-006: not the allocated studio owner; COM-403: CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'playback-queue-policy', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    skipPlaying: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SkipRequest"];
            };
        };
        responses: {
            /** @description Skipped: the next item starts */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005: not inside; PLY-006: queue permission refused; COM-403: CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-007: that item is no longer playing; PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'playback-modify', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    getStudioPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["StudioPlaylist"];
                };
            };
        };
    };
    addToStudioPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["QueueAddRequest"];
            };
        };
        responses: {
            /** @description Added */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["PlaybackItem"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'studio-playlist-add', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    resolveStudioPlaylistSoundCloud: {
        parameters: {
            query: {
                url: string;
            };
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description OK */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "*/*": components["schemas"]["SoundCloudResolveResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'playback-soundcloud-resolve', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    removeFromStudioPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
                itemId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Removed */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-playlist-modify', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    moveInStudioPlaylist: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
                itemId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PositionRequest"];
            };
        };
        responses: {
            /** @description Moved */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'studio-playlist-modify', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    addToQueue: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["QueueAddRequest"];
            };
        };
        responses: {
            /** @description The new item */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PlaybackItem"];
                };
            };
            /** @description PLY-014: invalid or unavailable track; PLY-003: length outside 1 s-20 min (or unknown); PLY-008: perform needs an uploaded mp3; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005: not inside the studio; COM-403: missing or wrong X-XSRF-TOKEN */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-013: no such upload of the caller; PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-004: the queue has 50 songs or the caller already has 5 waiting */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'playback-add', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-015: SoundCloud could not be reached */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    resolveStudioSoundCloud: {
        parameters: {
            query: {
                input: string;
            };
            header?: never;
            path: {
                studioId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Canonical permalink, title and nullable artwork */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SoundCloudResolveResponse"];
                };
            };
            /** @description PLY-014: invalid or unavailable public track; input bounded to 2048 characters like add */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005: not inside the studio */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'playback-soundcloud-resolve', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-015: SoundCloud could not be reached */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    removeFromQueue: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
                itemId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Removed */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005: not inside; PLY-006: queue permission refused; COM-403: CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-007: no such item; PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'playback-modify', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    moveInQueue: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                studioId: string;
                itemId: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PositionRequest"];
            };
        };
        responses: {
            /** @description Moved */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-005: not inside; PLY-006: queue permission refused; COM-403: CSRF */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description PLY-007: no such waiting item; PLY-010: no such studio */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'playback-modify', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    createUpload: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "multipart/form-data": components["schemas"]["UploadForm"];
            };
        };
        responses: {
            /** @description Stored */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Upload"];
                };
            };
            /** @description UPL-001: not an mp3; UPL-006: bad title; UPL-007: bad cover; COM-400: no file part */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-003: the 200 MB quota would be exceeded */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-002: the mp3 is over 20 MB; COM-413: the request is over the server's multipart limit (21 MB per file, 24 MB in all) */
            413: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 3600 s (budget 'upload', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-008: storage unavailable, try again */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    deleteUpload: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Deleted */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-004: no such upload of mine */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'upload-edit', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    updateUpload: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UploadPatchRequest"];
            };
        };
        responses: {
            /** @description Changed */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Upload"];
                };
            };
            /** @description UPL-006: bad title; COM-400: malformed body */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-004: no such upload of mine */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'upload-edit', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    replaceUploadCover: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "multipart/form-data": {
                    /**
                     * Format: binary
                     * @description jpg, png or webp, at most 2 MB
                     */
                    cover: string;
                };
            };
        };
        responses: {
            /** @description Changed */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Upload"];
                };
            };
            /** @description UPL-007: not a jpg/png/webp of at most 2 MB; COM-400: no cover part */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-401: not logged in */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-004: no such upload of mine */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-003: the 200 MB quota would be exceeded */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 30 calls in 60 s (budget 'upload-edit', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description UPL-008: storage unavailable, try again */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    createVoiceToken: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The token and the URL to connect to */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["VoiceToken"];
                };
            };
            /** @description COM-401: not logged in, or the account no longer exists */
            401: {
                headers: {
                    /** @description pre-controller only for ACCESS missing/expired: SEC-901/SEC-903; safe requests may replay once after refresh */
                    "X-Loft-Auth-Failure"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-403: missing or wrong X-XSRF-TOKEN; IDN-004: onboarding is not complete */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 10 calls in 60 s (budget 'voice-token', per user); wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until a call is allowed again */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
    loginWithGoogle: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Redirect to Google */
            302: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description COM-429: rate limit exceeded; wait Retry-After seconds */
            429: {
                headers: {
                    /** @description Seconds until another attempt is allowed */
                    "Retry-After": number;
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
        };
    };
}
