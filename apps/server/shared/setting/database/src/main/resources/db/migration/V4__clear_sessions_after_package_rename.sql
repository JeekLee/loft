-- One-off session wipe (ADR-0011, KI-004). The package root moved from dev.jeeklee.loft to com.jeeklee.loft, so
-- the JDK-serialized security principal (LoftOidcUser) stored in every existing session can no longer be
-- deserialized: such a session would answer 500 (even on logout) until it expired. Flyway runs before the server
-- serves traffic, so no old session is ever read; everyone simply logs in again.
-- spring_session_attributes rows go with their session (ON DELETE CASCADE, V3).
DELETE FROM spring_session;
