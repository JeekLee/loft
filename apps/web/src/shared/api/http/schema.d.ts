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
        /** The logged-in user (nickname null = not onboarded yet) */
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
            /** @description Google account email */
            email: string;
            /** @description User id (UUID v7) */
            id: string;
            /** @description null until onboarding (no nickname yet) */
            nickname: components["schemas"]["ViewerNickname"] | null;
            /** @enum {string} */
            role: "USER" | "ADMIN";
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
        /** @description IDN-004: the account has no nickname yet; only GET /api/me, PUT /api/me/nickname, DELETE /api/me and POST /api/logout are allowed */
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
