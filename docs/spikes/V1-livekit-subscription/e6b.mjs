import { client, svc, sleep, done } from "./harness.mjs";
const R = "e6b-" + Date.now();
const A = await client(R, "A"); const L = await client(R, "L"); const S = await client(R, "S");
await A.mic(); await sleep(1000); await S.sub("A", true);
for (let i = 0; i < 3; i++) { await sleep(1500); await A.ev(() => window.room.localParticipant.setMicrophoneEnabled(false)); await sleep(1000); await A.ev(() => window.room.localParticipant.setMicrophoneEnabled(true)); }
await sleep(1500);
const aSid = await A.ev(() => window.room.localParticipant.sid);
console.log("A sid", aSid);
console.log("L raw (unsubscribed):", JSON.stringify(await L.ev(() => window.state.raw)));
console.log("S raw (subscribed):", JSON.stringify((await S.ev(() => window.state.raw)).slice(0, 6)));
await done();
