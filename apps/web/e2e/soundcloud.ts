import type { Page } from "@playwright/test";
/** Hermetic Widget API: echoes commands so listener-lock loops fail visibly. Frame requests never leave the test. */
export const FAKE_SOUNDCLOUD = `
window.__scWidgets = [];
window.SC = { Widget: Object.assign(function(frame) {
  const listeners = {};
  let position = 0, at = Date.now(), playing = false;
  const emit = (name, data) => (listeners[name] || []).forEach(cb => cb(data));
  const widget = {
    frame, emit, get playing() { return playing; },
    bind(name, cb) { (listeners[name] ||= []).push(cb); if(name === 'READY') setTimeout(cb, 30); },
    unbind(name) { delete listeners[name]; }, load() {},
    play() { playing = true; at = Date.now(); emit('PLAY'); },
    pause() { if(playing) position += Date.now()-at; playing = false; emit('PAUSE'); },
    seekTo(ms) { position = ms; at = Date.now(); emit('SEEK', { currentPosition: ms }); }, setVolume() {},
    getPosition(cb) { cb(position + (playing ? Date.now()-at : 0)); },
    getDuration(cb) { cb(213000); },
    getCurrentSound(cb) { cb({ title:'Hermetic SoundCloud', duration:213000, full_duration:213000, policy:'ALLOW' }); }
  };
  window.__scWidgets.push(widget);
  return widget;
}, { Events: Object.fromEntries(['READY','PLAY','PAUSE','SEEK','FINISH','ERROR','PLAY_PROGRESS'].map(x=>[x,x])) }) };
`;
export async function mockSoundCloud(page: Page) {
  await page.route("https://w.soundcloud.com/player/api.js", route => route.fulfill({ contentType: "text/javascript", body: FAKE_SOUNDCLOUD }));
  await page.route("https://w.soundcloud.com/player/?*", route => route.fulfill({ contentType: "text/html", body: '<html lang="en"><body style="margin:0;background:#eee;color:#222;font:16px sans-serif;padding:20px">SoundCloud · Hermetic track</body></html>' }));
}
