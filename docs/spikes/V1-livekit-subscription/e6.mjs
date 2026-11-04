// E6: ActiveSpeakersChanged / audioLevel for publishers the listener is NOT subscribed to (incl. denied, canSubscribe=false)
import { client, svc, sleep, done } from "./harness.mjs";
const R = "e6-" + Date.now();
const A = await client(R, "A");
const L = await client(R, "L");            // never subscribes
const M = await client(R, "M");            // denied by A
const N = await client(R, "N");            // canSubscribe=false (server)
const S = await client(R, "S");            // subscribes to A (control)
await svc.updateParticipant(R, "N", { permission: { canSubscribe: false, canPublish: true } });
await A.ev(() => window.perms(false, [{ participantIdentity: "S", allowAll: true }, { participantIdentity: "L", allowAll: true }]));
await sleep(1000);
for (const c of [L, M, N, S]) await c.ev(() => (window.state.speakers = []));
await A.mic(); await sleep(1500); await S.sub("A", true); await M.sub("A", true);
const samples = { L: [], M: [], N: [], S: [] };
for (let i = 0; i < 8; i++) {
  await sleep(500);
  for (const c of [L, M, N, S]) samples[c.identity].push((await c.subs()).find((p) => p.id === "A")?.level?.toFixed(2));
  if (i === 3) await A.ev(() => window.room.localParticipant.setMicrophoneEnabled(false));
  if (i === 5) await A.ev(() => window.room.localParticipant.setMicrophoneEnabled(true));
}
await sleep(1500);
for (const c of [L, M, N, S]) console.log(c.identity, "speakers events:", JSON.stringify(await c.ev(() => window.state.speakers)), "A.audioLevel samples:", samples[c.identity].join(" "));
await done();
