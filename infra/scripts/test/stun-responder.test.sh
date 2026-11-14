#!/usr/bin/env bash
# Tests infra/scripts/lib/stun-responder.mjs (the live e2e's loopback STUN, ruling T25): a Binding request gets a
# success response with the same transaction id and the sender's own address in XOR-MAPPED-ADDRESS; anything else is
# ignored; the process exits on SIGTERM.
#   bash infra/scripts/test/stun-responder.test.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
responder="$here/../lib/stun-responder.mjs"
work="$(mktemp -d)"
pid=""
trap '[ -z "$pid" ] || kill "$pid" 2>/dev/null || true; rm -rf "$work"' EXIT

node "$responder" >"$work/port" &
pid=$!
for _ in $(seq 1 50); do [ -s "$work/port" ] && break; sleep 0.1; done
port="$(head -n 1 "$work/port")"
[ -n "$port" ] || { echo "FAIL: responder printed no port" >&2; exit 1; }

node --input-type=module - "$port" <<'JS'
import { createSocket } from "node:dgram";
const port = Number(process.argv[2]);
const MAGIC = 0x2112a442;
const socket = createSocket("udp4");
const fail = (why) => { console.error(`FAIL: ${why}`); process.exit(1); };
const request = (type) => {
  const b = Buffer.alloc(20);
  b.writeUInt16BE(type, 0); b.writeUInt16BE(0, 2); b.writeUInt32BE(MAGIC, 4);
  for (let i = 8; i < 20; i++) b[i] = i * 7;
  return b;
};
socket.bind(0, "127.0.0.1", () => {
  const me = socket.address();
  let answered = false;
  socket.on("message", (m) => {
    if (answered) fail("answered the non-Binding message too");
    answered = true;
    if (m.readUInt16BE(0) !== 0x0101) fail(`type ${m.readUInt16BE(0).toString(16)}`);
    if (m.readUInt32BE(4) !== MAGIC) fail("magic cookie");
    if (!m.subarray(8, 20).equals(request(1).subarray(8, 20))) fail("transaction id");
    if (m.readUInt16BE(20) !== 0x0020 || m.readUInt16BE(22) !== 8 || m.readUInt16BE(24) !== 1) fail("XOR-MAPPED-ADDRESS header");
    const mappedPort = m.readUInt16BE(26) ^ (MAGIC >>> 16);
    const a = (m.readUInt32BE(28) ^ MAGIC) >>> 0;
    const mapped = [a >>> 24, (a >>> 16) & 255, (a >>> 8) & 255, a & 255].join(".");
    if (mapped !== me.address || mappedPort !== me.port) fail(`mapped ${mapped}:${mappedPort}, sender ${me.address}:${me.port}`);
    console.log(`ok: Binding → ${mapped}:${mappedPort}`);
  });
  socket.send(Buffer.from("not stun at all, ignored"), port, "127.0.0.1");
  socket.send(request(0x0011), port, "127.0.0.1"); // an indication: ignored
  socket.send(request(0x0001), port, "127.0.0.1");
  setTimeout(() => { if (!answered) fail("no response"); socket.close(); console.log("ok: other messages ignored"); }, 1000);
});
JS

# bindingResponse directly: a LAN-sourced (high-octet) address, as browsers send from, and the rejections.
node --input-type=module - "$responder" <<'JS'
import { pathToFileURL } from "node:url";
const { bindingResponse } = await import(pathToFileURL(process.argv[2]).href);
const MAGIC = 0x2112a442;
const fail = (why) => { console.error(`FAIL: ${why}`); process.exit(1); };
const request = (length = 0) => {
  const b = Buffer.alloc(20 + length);
  b.writeUInt16BE(1, 0); b.writeUInt16BE(length, 2); b.writeUInt32BE(MAGIC, 4);
  for (let i = 8; i < 20; i++) b[i] = i;
  return b;
};
for (const [address, port] of [["192.168.21.62", 54321], ["255.255.255.255", 65535], ["172.17.0.1", 1]]) {
  const m = bindingResponse(request(), address, port);
  if (!m) fail(`no response for ${address}`);
  const a = (m.readUInt32BE(28) ^ MAGIC) >>> 0;
  const mapped = [a >>> 24, (a >>> 16) & 255, (a >>> 8) & 255, a & 255].join(".");
  const mappedPort = m.readUInt16BE(26) ^ (MAGIC >>> 16);
  if (mapped !== address || mappedPort !== port) fail(`${address}:${port} mapped to ${mapped}:${mappedPort}`);
}
console.log("ok: high-octet addresses round-trip");
const withAttribute = request(8);
if (!bindingResponse(withAttribute, "127.0.0.1", 1)) fail("well-formed request with an attribute rejected");
const wrongCookie = request(); wrongCookie.writeUInt32BE(0xdeadbeef, 4);
const lengthTooLong = request(4); lengthTooLong.writeUInt16BE(9, 2);
const lengthNotMultipleOf4 = Buffer.concat([request(), Buffer.alloc(2)]); lengthNotMultipleOf4.writeUInt16BE(2, 2);
const lengthMismatch = request(8); lengthMismatch.writeUInt16BE(4, 2);
for (const [name, buffer, address] of [["short buffer", Buffer.alloc(12), "127.0.0.1"], ["wrong cookie", wrongCookie, "127.0.0.1"],
  ["length 9 in 24 bytes", lengthTooLong, "127.0.0.1"], ["length not a multiple of 4", lengthNotMultipleOf4, "127.0.0.1"],
  ["length shorter than the buffer", lengthMismatch, "127.0.0.1"], ["IPv6 sender", request(), "::1"], ["bad octet", request(), "300.1.1.1"]]) {
  if (bindingResponse(buffer, address, 1) !== null) fail(`answered: ${name}`);
}
console.log("ok: malformed requests and non-IPv4 senders get no response");
JS

kill -TERM "$pid"
for _ in $(seq 1 50); do kill -0 "$pid" 2>/dev/null || break; sleep 0.1; done
if kill -0 "$pid" 2>/dev/null; then echo "FAIL: still running after SIGTERM" >&2; exit 1; fi
pid=""
echo "ok: exits on SIGTERM"
echo "stun-responder: all passed"
