# Production neon kill switch (M23)

Under the deployment lock, set `LOFT_FEATURES_STUDIO_NEON=false` in the VM's `/opt/loft/.env.prod` (for example, `ssh -t prod-app-01 'sudoedit /opt/loft/.env.prod'`). Keep the same value in the build host's `infra/.env.prod` so the next deploy preserves it. Leave `LOFT_FEATURES_STUDIO_EVENTS` unset or true.

Recreate only the server with its currently configured image:

```sh
ssh prod-app-01 'env -u COMPOSE_PROFILES docker compose -p loft -f /opt/loft/compose.prod.yml --env-file /opt/loft/.env.prod up -d --no-build --no-deps --force-recreate server'
bash infra/scripts/deploy.sh --status
bash infra/scripts/smoke.sh https://loft.jeeklee.com
```

The restart disconnects sessions briefly; clients reconnect. Status must show `LOFT_FEATURES_STUDIO_NEON=false`; deploy validation and smoke permit it. The server emits no neon updates and snapshots contain no neons, so the web draws no signs. Existing tests cover this contract: `WorldActorNeonTest.disabledFlagLeavesSnapshotsEmptyAndEmitsNothing` and `StudioNeonDisabledIT.disabledFeedCannotBroadcastOrPopulateSnapshot`.

`VITE_FEATURE_STUDIO_NEON` is a build-time flag. Keep its production Dockerfile ARG at true for this runtime kill switch. If the web flag itself must be false, change the Dockerfile ARG in a new commit and build/deploy that new SHA; editing `.env.production` or rebuilding an already shipped SHA does not replace the remote image. Events stay on independently.

To restore signs, set the server flag true (or delete its override) in both env files and run the same server recreation and checks.
