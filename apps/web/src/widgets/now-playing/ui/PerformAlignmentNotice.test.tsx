// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { createPerform, PerformProvider } from "@/entities/perform";
import { PlaybackProvider, type PlaybackSession } from "@/entities/playback";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";
import { t } from "@/shared/lib/i18n";
import { PerformAlignmentNotice } from "./PerformAlignmentNotice";

beforeEach(stubChromiumCapabilities);
afterEach(() => { cleanup(); vi.unstubAllGlobals(); });
const item = { itemId: "song", perform: true } as const;
it.each([false, true])("shows runtime and precise fallback and clears recovered/item state (mini=%s)", (mini) => {
  const perform = createPerform(); perform.setPlaying("song");
  const store = createStore(() => ({ preciseFallback: false, presentedNowPlaying: { item } }));
  render(<PerformProvider perform={perform}><PlaybackProvider playback={{ store, mountSoundCloud: vi.fn() } as unknown as PlaybackSession}>
    <PerformAlignmentNotice item={item as never} mini={mini} />
  </PlaybackProvider></PerformProvider>);
  const notice = () => screen.queryByText(t("browserSupport.performListenUnavailable"));
  expect(notice()).toBeNull();
  act(() => perform.store.setState({ listenerAlignment: "fallback" })); expect(notice()).toBeTruthy();
  act(() => perform.store.setState({ listenerAlignment: "aligned" })); expect(notice()).toBeNull();
  act(() => store.setState({ preciseFallback: true })); expect(notice()).toBeTruthy();
  act(() => store.setState({ preciseFallback: false })); expect(notice()).toBeNull();
  act(() => { perform.store.setState({ listenerAlignment: "fallback" }); perform.setPlaying("next"); });
  expect(notice()).toBeNull();
});
it("keeps the approved static-capability notice", () => {
  vi.stubGlobal("AudioDecoder", undefined);
  render(<PerformAlignmentNotice item={item as never} />);
  expect(screen.getByRole("status").textContent).toBe(t("browserSupport.performListenUnavailable"));
});
