# Launched features (ADR-0042)

Voice, perform, messages, studio events and studio neon are unconditional. LiveKit settings
are required at server startup. The former neon kill switch is retired; changing behavior
requires a code change and the normal reviewed deployment process.

Production compose retains all five `LOFT_FEATURES_*` variables solely for rollback images
30729f68, 1617c099 and 50366065. Keep them until those tags are pruned. New images ignore
them. Deploy and smoke no longer require emitted feature flag values.

See [LiveKit operations](livekit/README.md), [the decision](../docs/adr/0042-launched-feature-flags-removed.md)
and [database rollback](../docs/runbooks/db-backup-restore.md).
