-- V24 already copied recent unacknowledged results to notification.
-- Destructive: rollback requires the pre-deploy backup (ADR-0029).
DROP TABLE studio_notice;
