# ADR-0052: Realtime transport and envelope registry

## Status

Accepted — 2026-11-27. Implements realtime design PR 2; wire and behaviour are unchanged.

## Decision

`shared/support/realtime` owns the single `/ws` binary protobuf transport. `packages/protocol`
remains the wire contract; there is no `shared/protocol-socket` module. ADR-0043 explicitly
permits this support module's dependency on the existing protocol Java module.

Support collects all RealtimeRouteRegistrar handler beans and creates one immutable `RealtimeRoutes` using `builder().register(BodyCase,
BiConsumer<WebSocketSession, ClientMessage>).build()`. BC API handler beans implement RealtimeRouteRegistrar and contribute
their handlers through the same builder contract. Duplicate registration or a missing known BodyCase fails startup. Ping and BODY_NOT_SET cannot be registered: Ping/Pong belong to transport, and an
unknown/unset protobuf body receives the existing seq-zero COM-400 Error, keeping the
socket open. Decoding still follows admission; text and malformed frames have the same reply.
The existing runnable WorldGateway and PlaybackRequests implement the registrar and register their own callbacks exactly once.

`RealtimeLifecycle` supplies admission/open/close callbacks; world policy stays in its adapter.
`RealtimeLoginValidator` rechecks the login after registration and during the sweep.
`RealtimeHandshakePolicy` owns authentication/onboarding decisions and their existing HTTP error
responses; the transport runs that hook after origin validation. Session attributes and connection
revocation use String user/session ids. Identity types are converted only by runnable's adapters.
`RealtimeSendQueue` owns the generic FIFO and serialized executor drain. WorldOutbound retains
NORMAL/BEHIND/AWAITING_SNAPSHOT, drop/baseline/overflow policy and its existing bounds; writes
remain outside the queue lock, and room baseline appends remain atomic.
World sequence generation and business routing stay in runnable for later BC PRs.

The 64 KiB container buffers, send budgets/timeouts, single framing, wire tags/FQNs/enums,
seq values, throttling, overflow and close codes do not change. No new BC internal-call interface
is introduced. All handwritten production packages carry `@NullMarked`.

## Runtime composition and enforcement

Every API → own infra `runtimeOnly` edge is removed. Runnable wires all ten infra modules
directly using `runtimeOnly`; API tests do not require infra and retain no infra edge. Gradle's
`verifyProjectDependencyCycles` checks strongly connected components in the union of declared
project edges from all configurations (including tests/runtime/custom configurations). Only
java-test-fixtures' automatic own-main/own-fixture edges are excluded; arbitrary self edges fail.
It is attached to `check`. `scripts/test-realtime-boundaries.sh` proves both the support → BC
ban and a runtime-only project cycle fail using the real build conventions.

ArchUnit includes realtime among independent technical shared packages, excludes it from
the framework-free kernel, and permits BC API/infra/runnable callers. Negative fixtures prove
a realtime → BC class reference fails. The existing
`COMPOSITION_ROOT_USES_BC_INTERNALS_ONLY_IN_REALTIME` remains: BC adapters still live in
`api.realtime`; no exception is widened to support.


## Removal cause across close callbacks

The transport registry can record a generic server-owned `CloseCause.SUBJECT_REMOVED` before
scheduling user socket closure. The cause is held in the private registered socket, cannot be supplied
by a peer close code/reason or attributes, survives ordinary revocation attempts, and is captured
before the registry entry is removed. The optional lifecycle overload carries it to BC adapters.
Identity infra uses it only for deleted accounts. Ordinary logout, expiry and other close paths keep
the unspecified cause and their existing behavior; close codes and messages are unchanged.

World maps subject removal to its existing `Leave` command (REMOVED), rather than a revoked
`Disconnect` (DISCONNECTED). The legacy world deletion listener still emits `Leave`; either order
therefore removes the member once, and subsequent Leave/Disconnect callbacks do nothing. This
avoids ordering the outbox against the legacy Spring event and does not migrate world cleanup.
