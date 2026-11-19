import { createRoot } from "react-dom/client";
import { createStore } from "zustand/vanilla";
import { VoiceProvider, type Voice, type VoiceState } from "@/entities/voice";
// eslint-disable-next-line boundaries/entry-point -- Dev-only browser fixture supplies the SFU boundary.
import { createMicReleaseFixture } from "@/entities/voice/api/mic-release.fixture";
import { createWorld, WorldProvider } from "@/entities/world";
import { MicButton } from "@/features/mic-toggle";
import { clientEnv } from "@/shared/config/client-env";
import { WorldLayout } from "@/widgets/world-layout";
import "./styles.css";
if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
const capture = createMicReleaseFixture();
const preview = new URLSearchParams(location.search).has("preview");
const store = createStore<VoiceState>()(() => ({ status: "connected", mic: "off", inputDevices: [], selectedInputId: null,
  canPlaybackAudio: true, participants: {}, muted: {}, subscribed: [], audible: [] }));
const voice = { store,
  async enableMic() { if (!preview) await capture.enable(); store.setState({ mic: "on" }); return "on"; },
  async disableMic() { if (!preview) await capture.disable(); store.setState({ mic: "off" }); },
} as unknown as Voice;
const world = createWorld({ now: Date.now });
Object.assign(window, { __micRelease: { states: capture.states, enable: () => voice.enableMic() } });
createRoot(document.getElementById("root")!).render(<WorldProvider world={world}><VoiceProvider voice={voice}>
  <WorldLayout map={<div className="h-full bg-bg" />} controls={<MicButton />} panel={null} />
</VoiceProvider></WorldProvider>);
