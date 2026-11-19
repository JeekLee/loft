# Live e2e (`e2e/live`)

Playwright against the real server (Spring profile `e2e`), a throwaway PostgreSQL, a throwaway LiveKit and Vite.
Hermetic scenarios (`e2e/*.spec.ts`, stubbed `/api` and `/ws`) are a separate suite.

## Run

From the repo root (Docker, Java 21, Node 24):

```sh
corepack pnpm e2e:live                         # the whole suite
corepack pnpm e2e:live perform.spec.ts         # spec names or Playwright args, no `--`
CHOKIDAR_USEPOLLING=true corepack pnpm e2e:live  # hosts with few inotify watches
```

`infra/scripts/e2e-live.sh` starts the containers, builds the server jar and runs `playwright.live.config.ts`
(one worker: one server, one database). The run starts and stops Docker containers, which makes Chromium abort
requests with `net::ERR_NETWORK_CHANGED` in other browser runs on this host (N1, M21 INV-report). Run it under the
same heavy lock as the full hermetic suite. A full live run holds both of the milestone's heavy and slow4 locks, heavy
first (M21: `/tmp/loft-m21-heavy.lock` and `/tmp/loft-m21-slow4.lock`, rulings T18/T19; the locks live in the
milestone ledger's scripts, not in this repo): the perform measurements need audio-thread headroom, and the run alone
uses about half of this 20-core host (Chromium pages 7–8 cores, the Firefox listener 1–2).

## Defaults: the shipped configuration

A plain run tests what production ships, with no external service:

| what | default | where |
|---|---|---|
| voice | on (`VITE_FEATURE_VOICE=true`, `e2e` profile turns the server flag on) | `playwright.live.config.ts` |
| perform | on (`VITE_FEATURE_PERFORM=true`; production since M20b). `perform.spec.ts` and `perform-ending.spec.ts` always run | `playwright.live.config.ts` |
| SoundCloud lookups | the in-process fake provider (`soundcloud-provider.ts`): oEmbed and one `on.soundcloud.com` short link, wired through the server's own `loft.playback.soundcloud.*` transport overrides, so the server code path is the production one. `library.spec.ts` runs; `queue-library`/`library-save` save the fake's fixture track | `support/live-env.ts` |
| browser GPU | none: Chromium renders WebGL with SwiftShader; the Firefox that perform.spec launches itself runs Mesa llvmpipe (`SOFTWARE_GL_ENV`) with a test-env CPU budget: `LP_NUM_THREADS=2` and `layout.frame_rate=30` (perform audio does not run on rAF, so what is asserted is unchanged; `firefoxLaunchOptions`). On this host a GPU-memory shortage (unified memory shared with other workloads) killed a GPU-using Firefox mid-test (L1, ruling T16) | `support/live-env.ts` |
| SoundCloud widget | stubbed in the page (`mockSoundCloud`, `w.soundcloud.com` routed) | the specs |
| ICE servers | the run's loopback STUN responder (`infra/scripts/lib/stun-responder.mjs`) as LiveKit's only `rtc.stun_servers`, so no browser contacts public STUN. Without it LiveKit hands its clients Twilio/Google STUN (ruling T25: external providers deterministic or opt-in; there is no opt-in back to public STUN, production uses its own TURN/STUN config). The manual LiveKit load tool `corepack pnpm voice:smoke` (`infra/scripts/voice-smoke.sh`, not a gate) still uses LiveKit's default public STUN | `infra/scripts/e2e-live.sh` |

## Opt-ins

Nothing below runs by default. Each has a reason and what covers it in a default run.

| opt-in | runs | why not by default | covered by default by |
|---|---|---|---|
| `LOFT_E2E_SOUNDCLOUD_REAL=1` (older spelling `LOFT_E2E_SOUNDCLOUD_FAKE=false`) | `queue-library.spec.ts` and `library-save.spec.ts` against the real soundcloud.com oEmbed with a public track; `library.spec.ts` is skipped (it needs the fake's fixture short link) | external service: rate limits and 4xx outside our control (M18 LAUNCH-1 failed on a real-provider 400, INV L2). Use it as a release check of the provider contract | the same specs with the fake provider (same server path); the server's SoundCloud unit tests |
| `LOFT_PERFORM_LOAD=true` | `perform-load.spec.ts` (2 tests): 42 bots + two browsers for three minutes, server on `dev,e2e` for local metrics | a capacity measurement, not a correctness gate; adds 3+ minutes | `perform.spec.ts` (correctness and the alignment thresholds); `corepack pnpm load:smoke:playback` (`docs/load-smoke.md`) |
| `LOFT_PERFORM_DIAGNOSTICS=true` | perform specs with sender/decoder/ring-placement events and a render-hole counter in the ring worklet (`perform-trace.json` attachment) | instrumentation: it changes what runs in the page, so its measurements are a separate experiment (M18 DBG-report) | failure-time diagnostics below (no instrumentation) |
| `LOFT_PERFORM_STANDARD_ENGINE=chromium` | the script-transform perform cases in Chromium instead of Firefox | investigation only | the Firefox script-transform cases |
| `LOFT_PERFORM_RECEIVER_TIMING=late` | the standard receiver installs its transform late | investigation only | – |
| `LOFT_E2E_SERVER_LOGS=1` | also prints the Spring log | noise | `test-results/live/server/server.log` (always written) |

Hermetic, for reference: `LOFT_SC_REAL_WIDGET=1` runs `e2e/soundcloud-hidden.spec.ts` against the real widget.

## When a test fails

Specs import `test`/`expect` from `support/diagnostics.ts`. Nothing is retried; it only records:

- The server log is always written to `test-results/live/server/server.log` (Spring Boot file logging, rolling,
  capped at 10 MB per file and 40 MB in all); `LOFT_E2E_SERVER_LOGS=1` additionally prints it.
- N1: each page's `ERR_NETWORK_CHANGED` console lines and failed requests are counted; a test that saw any gets an
  `N1 ERR_NETWORK_CHANGED` annotation and an `N1 ERR_NETWORK_CHANGED …` line in the run output, passed or failed.
- `live-failure-diagnostics.json` in the test's output directory (`test-results/live/<test>/`): the test's start and
  collection times (ISO, to line up with the server log, journalctl or docker events), page/context/browser
  close/crash/disconnect times, host load (`loadavg`, `/proc/pressure/{cpu,io}`), the server log's last 256 KB, the
  server's playback state of the studio (`onFailureServerPlayback`), each
  perform/playback participant's Node-side wire buffer (decoded `ServerMessage`s, state bodies kept) and sent client
  messages, every gap sample of the test (`worstGap`), the kernel's GPU-OOM/OOM-killer/crash lines since the test started, a self-launched Firefox's stderr, then each page's own view (perform sender/receiver, voice,
  playback, media elements, recent client events). Node-side evidence is collected and written first; the page
  evaluations run last, in parallel and bounded to 10 s, because a stalled page can hang `evaluate` (M18 DBG-report).
- `perform-measurement.json` (on disk): every perform measurement before its assertions: beats, clock anomalies,
  the anchor moves (`window.__loftAnchorMoves`, dev builds) and the skipped beats.
- WebRTC (M21 L2, row L11): every perform participant's pages record an ICE trace (`watchIce`, the about:webrtc
  equivalent): per RTCPeerConnection its configuration, local and remote candidates, each ICE/connection/gathering
  state change with a `getStats` snapshot of the candidate pairs, candidate errors and a 1 Hz pair sample (last 120).
  The diagnostics also carry the LiveKit container's log since the test started (debug level under `--dev`, last
  3000 lines, the run's API key and secret redacted). A page that logs Firefox's `WebRTC: ICE failed` gets an
  `ICE failed` annotation and run-output line, and the diagnostics are written even if the test passed. The
  open flake they serve (L11 ICE failure) is `docs/KNOWN_ISSUES.md` KI-064.
- A Firefox listener page that stops answering for 3 s gets a dated per-thread sample of its Firefox processes
  (`watchResponsiveness`; ptrace-free `/proc`): state, CPU, kernel wait channel and syscall per thread, and each
  process's main thread (`mainThreads`). The F2 stall this was built for was a Firefox audio deadlock (KI-066).

### Native stacks of a frozen Firefox

The `/proc` sample says which thread waits, not on what. For that, build the shim in `support/firefox-ptracer.c`
(its header has the command) and set `LOFT_E2E_FIREFOX_PTRACER=<path to the .so>`. The Firefox that perform.spec
launches then preloads it, and a page that stays unanswered for 6 s gets `gdb thread apply all bt 40` of every Firefox
process once, one file per process under the test's `stacks/` output directory (needs `gdb`; no root). Playwright's
Firefox has no symbols: libxul frames are bare addresses. The FX4 report (KI-066) shows how they were attributed
(the load base solved from return addresses, then breakpoints at those offsets).

## Perform measurement model

Each beat is judged against the song anchor in force when it played (ADR-0017: the product re-anchors when its mapping
drifts more than 20 ms, and the backing and voice ring both follow). A beat may be incomplete only if a recorded
forward re-anchor of more than 20 ms swept over its click (the backing restarts its decoder there and is audible again
within one 100 ms pump); at most one such beat per browser. Every complete beat's click must keep the run's median
offset from the anchor in force within ±10 ms (a backing that ignored a move sits a whole move off; the absolute offset
is not judged, the recorder's labels can start whole 512-frame blocks off). The beep−click thresholds are unchanged
(p95 ≤ 30 ms, dropout ≤ 2 %, no capture gaps).

The late-join perform listener boots its page and hall map before the finite song starts. Its real voice-token
request stays pending until the initial listener has received over 50 decoded chunks; only then does it connect
to the SFU and enter the studio. This keeps voice/receiver creation genuinely late while excluding variable cold
page/map boot from the beat-measurement window. Token requests and responses pass through unchanged.

## Writing a live spec

- Wait on observable state: the map hook (`world-page.ts` `mapView`), the decoded wire (`recordWire`), the
  playback/perform hooks (`playback-page.ts`, `perform-page.ts`), the DOM, or a console event read from the Node
  side. No fixed sleeps for readiness. The remaining timers are pacing, not readiness: `live-client.ts` walks at
  100 px/s and spaces actor barriers 500 ms apart (the server's rate limit), and `worstGap` samples 400 ms apart.
- Voice: the shared helpers (fake-tone joins, the in-page inbound/outbound audio byte counter, `__loftVoice` readers,
  hostile `forceSubscribe`) live in `voice-page.ts`. `voice-world-drop.spec.ts` cuts, silences and restores only the
  world `/ws` with `routeWebSocket` (LiveKit untouched) to prove KI-024's fail-closed rules live.
- Contexts you open: `track(page)` and `test.afterEach(closeOpened)` (it also collects the failure diagnostics
  before the pages close).

## M23 gathering clock (R30)

Only the `e2e` profile registers `E2eGatheringClock` and
`POST /api/admin/e2e/gathering-clock { advanceMs, reset }`. The route requires the normal
current-admin session, CSRF and a loopback peer. `advanceMs` must be nonnegative; reset restores
zero offset for teardown. Only gathering constructors select this clock; the primary system
clock still drives playback, world, messages and announcements. A jump invalidates gathering
queries through the real GatheringsChanged transport. Board/computer clients derive their time
from their real serverNow envelopes; do not shift browser Date or world Pong time. Tests reset
the offset before setup and after cleanup. The default gatheringClock bean delegates to the
selected global clock (including existing test replacements and primary test fixtures) and has neither the mutable clock nor the control endpoint, verified by
GatheringClockProfileTest.
`prepareGatherings` resets and advances to one second into the next gathering minute for
current-minute creation scenarios, avoiding a rollover race without waiting on wall time.
Teardown uses `resetGatherings` alone, restoring zero offset.

The qualified clock is a Spring fallback candidate: unqualified playback/world/message clocks keep
the ordinary global clock. The e2e clock delegates to that source and adds only its own offset,
so existing e2e-profile integration tests can still replace the source with @TestBean.
