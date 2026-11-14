// Minimal loopback STUN server for the live e2e (M21 L2 fix1, ruling T25: external providers deterministic or opt-in).
// LiveKit hands its clients STUN servers; with none configured it hands out public ones (Twilio, Google), so every
// live run gathered a server-reflexive candidate over the internet. e2e-live.sh points `rtc.stun_servers` here instead.
// Answers well-formed RFC 5389 Binding requests with the sender's XOR-MAPPED-ADDRESS (on this host that is the browser's own host
// address, so the srflx candidate it yields is pruned as redundant) and ignores everything else.
//   node infra/scripts/lib/stun-responder.mjs      prints the bound 127.0.0.1 port on stdout, runs until killed
import { createSocket } from "node:dgram";
import { realpathSync } from "node:fs";
import { pathToFileURL } from "node:url";

const MAGIC = 0x2112a442;
const BINDING_REQUEST = 0x0001, BINDING_SUCCESS = 0x0101, XOR_MAPPED_ADDRESS = 0x0020;

/** The Binding success response for `request` from `address:port` (IPv4), or null if it is not a Binding request. */
export function bindingResponse(request, address, port) {
  // RFC 5389 §6/§7.3: a 20-byte header, the length field matching the attributes after it (a multiple of 4), the cookie.
  if (request.length < 20 || request.readUInt16BE(0) !== BINDING_REQUEST || request.readUInt32BE(4) !== MAGIC) return null;
  const length = request.readUInt16BE(2);
  if ((length & 3) !== 0 || length + 20 !== request.length) return null;
  const octets = address.split(".").map(Number);
  if (octets.length !== 4 || octets.some((o) => !Number.isInteger(o) || o < 0 || o > 255)) return null;
  const response = Buffer.alloc(32);
  response.writeUInt16BE(BINDING_SUCCESS, 0);
  response.writeUInt16BE(12, 2); // one attribute: 4-byte header + 8-byte IPv4 value
  response.writeUInt32BE(MAGIC, 4);
  request.copy(response, 8, 8, 20); // transaction id
  response.writeUInt16BE(XOR_MAPPED_ADDRESS, 20);
  response.writeUInt16BE(8, 22);
  response.writeUInt16BE(0x0001, 24); // reserved 0, family IPv4
  response.writeUInt16BE(port ^ (MAGIC >>> 16), 26);
  response.writeUInt32BE((((octets[0] << 24) | (octets[1] << 16) | (octets[2] << 8) | octets[3]) ^ MAGIC) >>> 0, 28);
  return response;
}

// Run as a program only when it is the entry script (importing it, e.g. from a test, starts nothing).
const isEntry = () => {
  try {
    return !!process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href;
  } catch {
    return false; // argv[1] is not a file (`node -` reading stdin, `node -e`)
  }
};

if (isEntry()) {
  const socket = createSocket("udp4");
  socket.on("message", (message, peer) => {
    const response = bindingResponse(message, peer.address, peer.port);
    if (response) socket.send(response, peer.port, peer.address);
  });
  socket.bind(0, "127.0.0.1", () => console.log(socket.address().port));
  for (const signal of ["SIGINT", "SIGTERM"]) process.on(signal, () => socket.close(() => process.exit(0)));
}
