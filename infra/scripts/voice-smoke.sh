#!/usr/bin/env bash
# Voice smoke (M3 V9, docs/load-smoke.md "음성"). From the repo root:
#   corepack pnpm voice:smoke
# Starts a throwaway LiveKit (livekit-server v1.13.11 --dev, the same image as production, host networking bound
# to 127.0.0.1 on free ports, a key/secret generated for this run and never printed, removed on exit), then runs
# `lk load-test` (livekit/livekit-cli, in Docker) with VOICE_SMOKE_TALKERS audio publishers (20) and as many
# subscribers (layout 5x5: each subscribes to up to 25 tracks, so to every talker) for VOICE_SMOKE_SECONDS (75), sampling the LiveKit container's CPU and memory with `docker stats`.
# Prints the load-test summary and the CPU/memory numbers measured after VOICE_SMOKE_WARMUP seconds (15).
# Not part of `pnpm test`: run it by hand when LiveKit, its config or the voice topology changes (like TD-006).
# Needs Docker and Node 24 (free ports only). Touches neither `pnpm dev` nor production.
set -euo pipefail

talkers="${VOICE_SMOKE_TALKERS:-20}"
subscribers="${VOICE_SMOKE_SUBSCRIBERS:-$talkers}"
seconds="${VOICE_SMOKE_SECONDS:-75}"
warmup="${VOICE_SMOKE_WARMUP:-15}"
livekit_image="livekit/livekit-server:v1.13.11"
cli_image="livekit/livekit-cli:v2.19.3"

livekit="loft-voice-smoke-livekit-$$"
loadtest="loft-voice-smoke-lk-$$"
work="$(mktemp -d)"
cleanup() {
  docker rm -f "$livekit" "$loadtest" >/dev/null 2>&1 || true
  [ -n "${sampler:-}" ] && kill "$sampler" 2>/dev/null || true
  rm -rf "$work"
}
trap cleanup EXIT

free_port() { node -e 'const s=require("node:net").createServer().listen(0,"127.0.0.1",()=>{console.log(s.address().port);s.close()})'; }
free_udp_port() { node -e 'const s=require("node:dgram").createSocket("udp4");s.bind(0,"127.0.0.1",()=>{console.log(s.address().port);s.close()})'; }
port="$(free_port)"; udp_port="$(free_udp_port)"
cat >"$work/livekit.yaml" <<YAML
port: $port
bind_addresses: ["127.0.0.1"]
rtc:
  # ICE/TCP off: LiveKit binds it on every address (rtc.interfaces does not apply to it).
  tcp_port: 0
  udp_port: $udp_port
  node_ip: 127.0.0.1
  use_external_ip: false
  # UDP mux on the loopback interface only (without these it binds every non-loopback interface: LAN, docker
  # bridges). Checked with ss -lnu / ss -lnt: signal 127.0.0.1:<port>, UDP 127.0.0.1:<udp>, no TCP.
  enable_loopback_candidate: true
  interfaces:
    includes: [lo]
YAML
chmod 0644 "$work/livekit.yaml"

LIVEKIT_API_KEY="smoke$(od -An -N8 -tx1 /dev/urandom | tr -d ' \n')"
LIVEKIT_API_SECRET="$(od -An -N32 -tx1 /dev/urandom | tr -d ' \n')"
export LIVEKIT_API_KEY LIVEKIT_API_SECRET
export LIVEKIT_KEYS="$LIVEKIT_API_KEY: $LIVEKIT_API_SECRET"
export LIVEKIT_URL="ws://127.0.0.1:$port"

echo "voice-smoke: starting LiveKit ($livekit_image, :$port udp $udp_port)..."
docker run -d --rm --name "$livekit" --network host -e LIVEKIT_KEYS \
  -v "$work/livekit.yaml:/etc/livekit.yaml:ro" "$livekit_image" --dev --config /etc/livekit.yaml >/dev/null
for _ in $(seq 1 60); do curl -fsS "http://127.0.0.1:$port/" >/dev/null 2>&1 && break; sleep 0.5; done
curl -fsS "http://127.0.0.1:$port/" >/dev/null 2>&1 || { echo "voice-smoke: LiveKit did not start" >&2; docker logs "$livekit" 2>&1 | tail -n 20 >&2; exit 1; }

# docker stats back to back (each --no-stream call takes ~1–2 s): "<epoch> <cpu%> <mem used>" (CPU% of one core = 100).
samples="$work/stats.txt"
(
  while docker inspect "$livekit" >/dev/null 2>&1; do
    line="$(docker stats --no-stream --format '{{.CPUPerc}} {{.MemUsage}}' "$livekit" 2>/dev/null || true)"
    [ -n "$line" ] && echo "$(date +%s) $line" >>"$samples"
  done
) &
sampler=$!

echo "voice-smoke: $talkers audio publishers + $subscribers subscribers for ${seconds}s ($cli_image)..."
start="$(date +%s)"
docker run --rm --name "$loadtest" --network host -e LIVEKIT_URL -e LIVEKIT_API_KEY -e LIVEKIT_API_SECRET "$cli_image" \
  load-test --room voice-smoke --audio-publishers "$talkers" --subscribers "$subscribers" \
  --layout 5x5 --num-per-second 10 --duration "${seconds}s" 2>&1 | tail -n "$((subscribers + 6))"
kill "$sampler" 2>/dev/null || true
sampler=""

# LiveKit's own warnings and errors, grouped by message (the run is healthy when this is empty or only teardown).
echo "voice-smoke: LiveKit WARN/ERROR lines by message:"
docker logs "$livekit" 2>&1 | grep -E $'\t(WARN|ERROR)\t' | awk -F'\t' '{print $2" "$4" "$5}' | sort | uniq -c | sort -rn | head -n 10 || true

node - "$samples" "$start" "$warmup" "$talkers" "$subscribers" <<'NODE'
const [file, start, warmup, talkers, subscribers] = process.argv.slice(2);
const fs = require("node:fs");
const toMiB = (s) => {
  const m = /^([\d.]+)\s*([KMG]i?B)$/u.exec(s.trim());
  if (!m) return NaN;
  const f = { KiB: 1 / 1024, KB: 1 / 1024, MiB: 1, MB: 1, GiB: 1024, GB: 1024 }[m[2]];
  return Number(m[1]) * f;
};
const rows = fs.readFileSync(file, "utf8").trim().split("\n").map((l) => {
  const [t, cpu, mem] = l.split(" ");
  return { t: Number(t), cpu: Number.parseFloat(cpu), mem: toMiB(mem) };
}).filter((r) => r.t >= Number(start) + Number(warmup) && Number.isFinite(r.cpu));
if (rows.length === 0) { console.error("voice-smoke: no docker stats samples after the warm-up"); process.exit(1); }
const cpus = rows.map((r) => r.cpu).sort((a, b) => a - b);
const q = (p) => cpus[Math.min(cpus.length - 1, Math.floor(p * cpus.length))];
const avg = cpus.reduce((a, b) => a + b, 0) / cpus.length;
const mem = Math.max(...rows.map((r) => r.mem));
console.log(`voice-smoke: ${talkers} talkers, ${subscribers} subscribers, ${rows.length} samples over ${rows.at(-1).t - rows[0].t}s after a ${warmup}s warm-up`);
console.log(`voice-smoke: LiveKit CPU % of one core avg ${avg.toFixed(1)}  p50 ${q(0.5).toFixed(1)}  p95 ${q(0.95).toFixed(1)}  max ${cpus.at(-1).toFixed(1)}`);
console.log(`voice-smoke: LiveKit memory max ${mem.toFixed(1)} MiB`);
NODE
