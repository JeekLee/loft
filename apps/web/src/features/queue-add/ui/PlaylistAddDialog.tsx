import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useCallback, useId, useRef, useState, type KeyboardEvent } from "react";
import { playbackErrorKey, type PlaybackErrorKey } from "@/entities/playback";
import { playlistApi, playlistQueryKey, type AddToPlaylistRequest } from "@/shared/api/playback";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";
import { tokens } from "@/shared/ui/tokens";
import { BagMultiSelect } from "./BagMultiSelect";
import { SoundCloudTab } from "./SoundCloudTab";
import type { LoadSoundCloudPreviewApi } from "../model/soundcloud-preview";
import "./queue-add.css";

const TABS = ["bag", "link"] as const;

export function PlaylistAddDialog(props: { studioId: string; mode: "owner" | "admin"; onClose: () => void; loadSoundCloudApi?: LoadSoundCloudPreviewApi }) {
  return features.studioPlaylist ? <PlaylistAddContent {...props} /> : null;
}
function PlaylistAddContent({ studioId, onClose, loadSoundCloudApi }: { studioId: string; mode: "owner" | "admin"; onClose: () => void; loadSoundCloudApi?: LoadSoundCloudPreviewApi }) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const [tab, setTab] = useState<"bag" | "link">("bag");
  const [problem, setProblem] = useState<PlaybackErrorKey | null>(null);
  const id = useId();
  const refs = useRef<Record<"bag" | "link", HTMLButtonElement | null>>({ bag: null, link: null });
  const resolve = useCallback((url: string, signal?: AbortSignal) => playlistApi.resolveSoundCloud(studioId, url, signal), [studioId]);
  const add = useMutation({ mutationFn: (body: AddToPlaylistRequest) => playlistApi.add(studioId, body), onMutate: () => setProblem(null), onSuccess: () => { void client.invalidateQueries({ queryKey: playlistQueryKey(studioId) }); onClose(); }, onError: error => setProblem(playbackErrorKey(error)) });
  const select = (next: "bag" | "link") => { setTab(next); setProblem(null); };
  const keyboard = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    event.preventDefault(); const next = tab === "bag" ? "link" : "bag"; select(next); refs.current[next]?.focus();
  };
  return <Modal height={tokens.layout.window.height} title={t("playback.multiAdd.playlistTitle")} onClose={onClose} closeInHeader maxWidth={tokens.layout.window.height}>
    <div data-queue-bag-dialog data-multi-add-dialog className="flex min-h-0 flex-col gap-4">
      <div role="tablist" aria-label={t("playback.add.tabs")} className="flex border-b border-border">
        {TABS.map(key => <button key={key} ref={node => { refs.current[key] = node; }} type="button" role="tab" id={`${id}-${key}`} aria-controls={`${id}-${key}-panel`} aria-selected={tab === key} tabIndex={tab === key ? 0 : -1} onClick={() => select(key)} onKeyDown={keyboard} className={`min-h-12 border-b-2 px-3 text-sm ${tab === key ? "border-primary font-semibold text-text" : "border-transparent text-text-muted hover:text-text"}`}>{t(key === "bag" ? "playback.add.bagTab" : "playback.add.linkTab")}</button>)}
      </div>
      <div hidden={tab !== "bag"} role="tabpanel" id={`${id}-bag-panel`} aria-labelledby={`${id}-bag`}><BagMultiSelect studioId={studioId} target="PLAYLIST" onClose={onClose} /></div>
      <div hidden={tab !== "link"} role="tabpanel" id={`${id}-link-panel`} aria-labelledby={`${id}-link`}>
        {loadSoundCloudApi ? <SoundCloudTab resolve={resolve} loadApi={loadSoundCloudApi} pending={add.isPending} problem={problem} onAdd={body => { if (body.source === "SOUNDCLOUD") add.mutate(body); }} clearProblem={() => setProblem(null)} /> : <p role="alert">{t("playback.soundcloud.previewFailed")}</p>}
        <p className="mt-3 text-xs text-text-muted">{t("playback.multiAdd.playlistHint")}</p>
      </div>
    </div>
  </Modal>;
}
