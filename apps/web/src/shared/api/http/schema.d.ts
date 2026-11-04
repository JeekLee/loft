/**
 * Generated from apps/server/runnable/server/openapi/loft-api.json by `corepack pnpm --filter @loft/web gen:api`.
 * Do not edit. Import through `@/shared/api/http`.
 */

export interface paths {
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
    "/api/logout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Log out: ends this session and clears the session cookie */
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
         * @description Irreversible. Ends this session (session cookie cleared) and every other session of the account (other tabs and browsers get 401 at once).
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
    "/api/reports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Report a user */
        post: operations["reportUser"];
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
            targetId: string;
            /** @description Target's nickname now (name#tag); null once the account is deleted */
            targetName: string | null;
        };
        AdminReportPage: {
            items: components["schemas"]["AdminReport"][];
            /** @description Pass as ?cursor= for the next page; null on the last page */
            nextCursor: string | null;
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
        NicknameRequest: {
            /**
             * @description Wanted name, 2-12 characters (Hangul syllables, Latin letters, digits, '_', inner spaces). Normalized by the server (NFC, trimmed, runs of spaces collapsed).
             * @example 루나
             */
            name: string;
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
        ReportRequest: {
            /** @description What happened, at most 500 characters; trimmed, blank = none. Required for OTHER. */
            detail?: string | null;
            /**
             * @description HARASSMENT (괴롭힘·욕설), SEXUAL (성적인 내용), SPAM (스팸·광고), OTHER (기타: detail required)
             * @enum {string}
             */
            reason: "HARASSMENT" | "SEXUAL" | "SPAM" | "OTHER";
            /** @description The reported user's id (UUID string) */
            targetUserId: string;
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
        /** @description IDN-004: onboarding is not complete (no nickname or no avatar yet); only GET /api/me, PUT /api/me/nickname, PUT /api/me/avatar, DELETE /api/me and POST /api/logout are allowed */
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
    logout: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Logged out (also when not logged in) */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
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
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Viewer"];
                };
            };
            /** @description COM-401: not logged in, or the account no longer exists */
            401: {
                headers: {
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
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Viewer"];
                };
            };
            /** @description IDN-006: an id is not an option of its axis in the manifest; COM-400: malformed body (an axis missing) */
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
            /** @description COM-409: concurrent change of the same account, try again */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ErrorResponse"];
                };
            };
            /** @description COM-429: more than 20 calls in 60 s (budget 'avatar', per user); wait Retry-After seconds */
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
            /** @description MOD-004: that is you; MOD-005: OTHER needs a detail; MOD-006: detail over 500 characters; COM-400: malformed body (no target, unknown reason, target not a UUID) */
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
        };
    };
}
