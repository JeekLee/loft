import { HALL_CHANNEL, usePlaybackState } from "@/entities/playback";
import { features } from "@/shared/config/features";
import { HallMusicBar } from "@/widgets/hall-music-bar";
import { NowPlaying } from "@/widgets/now-playing";
import { PeoplePanel } from "@/widgets/people-panel";
import { HomePanelTabs } from "./HomePanelTabs";

/** R12: outside studios, hall music retains its position above the people / friends tabs. */
export function FloorPanel({ friendsSignal }: { friendsSignal?: number }) {
  const hallPlaying = usePlaybackState((state) => state.channelId === HALL_CHANNEL && state.presentedNowPlaying !== null);
  const people = features.friends ? <HomePanelTabs friendsSignal={friendsSignal} /> : <PeoplePanel />;
  if (!features.playback) return people;
  return <div data-floor-panel className="flex h-full min-h-0 flex-col">
    {hallPlaying ? <NowPlaying hall /> : null}
    <HallMusicBar withMetadata={false} />
    <div className="min-h-0 flex-1">{people}</div>
  </div>;
}
