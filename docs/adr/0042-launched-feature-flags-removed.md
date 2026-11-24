# ADR-0042: Launched feature flags removed

## Status

Accepted — 2026-11-25.

## Context

Parallel rule 11 kept milestone features default-off until LAUNCH. Voice, perform, messages,
studio-events and studio-neon have all launched, and production runs all five enabled. Their
off paths now add dead wiring, conditional controllers and test-only alternatives.

## Decision

Remove `loft.features.{voice,perform,messages,studio-events,studio-neon}` and
`VITE_FEATURE_{VOICE,PERFORM,MESSAGES,STUDIO_EVENTS,STUDIO_NEON}`. All five features,
including moderation, blocks, invitation fanout, notifications, audible sets and neon pushes,
are unconditional. Browser capability checks, user preferences and development/e2e profiles
remain in force.

Retire R17 (voice launch gate) and R24 (bare jar without LiveKit). Every full application
context now requires valid `loft.voice.livekit.{url,api-key,api-secret}` at startup; tests
supply placeholders when they do not use a real LiveKit instance. `VoiceService` is a regular
`@Service` with Lombok constructor injection. Remove its ADR-0041 stereotype exception and
ADR-0040's root `*Feature` constants allowance.

Keep all five `LOFT_FEATURES_*` variables in production compose solely for rollback images
30729f68, 1617c099 and 50366065, which still read them. Remove the variables when those tags
are pruned. New images ignore them; deploy/smoke checks validate shipped clients rather
than embedded flag values. No production deployment is part of this change.

## Consequences

Production behavior, HTTP/JSON, the enabled OpenAPI document, generated TypeScript schema,
protobuf, database schema and error codes remain unchanged. No migration is added. Remove
off-only tests and keep enabled behavior assertions; combined tests lose only their disabled
sections. Historical milestone plans remain historical. Future milestones may still use
rule 11 until their own LAUNCH, but these five switches must not return.
