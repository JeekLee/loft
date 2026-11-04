/**
 * Generated from apps/server/runnable/server/openapi/loft-api.json by `corepack pnpm --filter @loft/web gen:api`.
 * Do not edit. Import through `@/shared/api/http`.
 */

export interface paths {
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
