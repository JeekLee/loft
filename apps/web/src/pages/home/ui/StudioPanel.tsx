import { usePerformState } from "@/entities/perform";
import { usePlaybackState } from "@/entities/playback";
import { useWorldState } from "@/entities/world";
import { features } from "@/shared/config/features";
import { NowPlaying } from "@/widgets/now-playing";
import { PerformTalkback } from "@/widgets/perform-stage";
import { HomePanelTabs } from "./HomePanelTabs";

/** Media stays above the common queue / people / friends tab bar. */
export function StudioPanel({ friendsSignal }: { friendsSignal?: number }) {
  const stage = usePerformState((s) => s.active);
  const self = useWorldState((s) => s.selfUserId);
  const performing = features.perform && stage !== null && stage.performerUserId === self;
  const playing = usePlaybackState((s) => s.presentedNowPlaying !== null);
  return <div data-studio-panel className="flex h-full min-h-0 flex-col" style={{ height: "auto", minHeight: "100%" }}>
    {playing || performing ? <NowPlaying /> : null}
    {performing ? <PerformTalkback /> : null}
    <div className="min-h-0 flex-1"><HomePanelTabs friendsSignal={friendsSignal} withQueue /></div>
  </div>;
}
