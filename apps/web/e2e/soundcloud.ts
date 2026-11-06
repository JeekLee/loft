import type { Page } from "@playwright/test";
/** Hermetic Widget API: echoes commands so listener-lock loops fail visibly. Frame requests never leave the test. */
export const FAKE_SOUNDCLOUD = `
window.__scWidgets = [];
window.SC = { Widget: Object.assign(function(frame) {
  const listeners = {};
  let position = 0, at = Date.now(), playing = false;
  const dispatch = (name, data) => (listeners[name] || []).forEach(cb => cb(data));
  // External events alter output before notifying the adapter, just like the real widget.
  const emit = (name, data) => {
    if (name === 'PAUSE') { if (playing) position += Date.now()-at; playing = false; }
    if (name === 'SEEK') { position = data.currentPosition; at = Date.now(); }
    dispatch(name, data);
  };
  const widget = {
    frame, url: new URL(frame.src).searchParams.get("url"), emit, get playing() { return playing; },
    bind(name, cb) { (listeners[name] ||= []).push(cb); if(name === 'READY') setTimeout(cb, 30); },
    unbind(name) { delete listeners[name]; },
    load(url, options) { this.url = url; position = 0; playing = false; setTimeout(() => options.callback?.(), 30); },
    play() { playing = true; at = Date.now(); dispatch('PLAY'); },
    pause() { if(playing) position += Date.now()-at; playing = false; dispatch('PAUSE'); },
    seekTo(ms) { position = ms; at = Date.now(); dispatch('SEEK', { currentPosition: ms }); }, setVolume() {},
    getPosition(cb) { cb(position + (playing ? Date.now()-at : 0)); },
    getDuration(cb) { cb(213000); },
    getCurrentSound(cb) { cb({ title:'Hermetic SoundCloud', duration:213000, full_duration:213000, policy:'ALLOW' }); }
  };
  window.__scWidgets.push(widget);
  return widget;
}, { Events: Object.fromEntries(['READY','PLAY','PAUSE','SEEK','FINISH','ERROR','PLAY_PROGRESS'].map(x=>[x,x])) }) };
`;
export async function mockSoundCloud(page: Page) {
  await page.route("**/api/**/soundcloud/resolve?*", route => {
    const input = new URL(route.request().url()).searchParams.get("input") ?? "";
    const url = input.startsWith("https://on.soundcloud.com/") ? "https://soundcloud.com/forss/flickermood" : input;
    return route.fulfill({ json: { url, title: "Hermetic SoundCloud", artworkUrl: null } });
  });
  // Catch every other provider request before registering the two allowed local responses.
  await page.route(/^https?:\/\/([^/]+\.)?soundcloud\.com\//, route => route.abort("blockedbyclient"));
  await page.route("https://w.soundcloud.com/player/api.js", route => route.fulfill({ contentType: "text/javascript", body: FAKE_SOUNDCLOUD }));
  await page.route("https://w.soundcloud.com/player/?*", route => route.fulfill({ contentType: "text/html; charset=utf-8", body: '<html lang="en"><body style="margin:0;background:#eee;color:#222;font:16px sans-serif;padding:20px">SoundCloud · Hermetic track</body></html>' }));
}
