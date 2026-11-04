/** The YouTube IFrame Player API script (loaded once, on the first YouTube song). */
export const YOUTUBE_API_SRC = "https://www.youtube.com/iframe_api";

/** The part of `YT.Player` the adapter uses (https://developers.google.com/youtube/iframe_api_reference). */
export type YTPlayer = {
  cueVideoById(args: { videoId: string; startSeconds: number }): void;
  playVideo(): void;
  seekTo(seconds: number, allowSeekAhead: boolean): void;
  getCurrentTime(): number;
  /** Seconds; 0 until the video's metadata is known (the add dialog's preview measures with it, P8). */
  getDuration(): number;
  getPlayerState(): number;
  setVolume(volume: number): void;
  stopVideo(): void;
  destroy(): void;
};

export type YTPlayerOptions = {
  host: string;
  width: string;
  height: string;
  /** Cue this video on creation (the add dialog's preview, P8). */
  videoId?: string;
  playerVars: Record<string, number>;
  events: {
    onReady: () => void;
    onStateChange?: (event: { data: number }) => void;
    onError: (event: { data: number }) => void;
  };
};

export type YTNamespace = { Player: new (element: HTMLElement, options: YTPlayerOptions) => YTPlayer };

type YTWindow = { YT?: Partial<YTNamespace>; onYouTubeIframeAPIReady?: () => void };

let loading: Promise<YTNamespace> | null = null;

/**
 * Loads the IFrame API once (a `YT` global that is already there — e.g. a test's fake — is used as is). Resolves when
 * YouTube calls `onYouTubeIframeAPIReady`; an earlier handler on the page is still called.
 */
export function loadYouTubeApi(): Promise<YTNamespace> {
  if (loading !== null) return loading;
  const w = window as unknown as YTWindow;
  if (w.YT?.Player) {
    loading = Promise.resolve(w.YT as YTNamespace);
    return loading;
  }
  loading = new Promise<YTNamespace>((resolve, reject) => {
    const previous = w.onYouTubeIframeAPIReady;
    w.onYouTubeIframeAPIReady = () => {
      previous?.();
      resolve(w.YT as YTNamespace);
    };
    const script = document.createElement("script");
    script.src = YOUTUBE_API_SRC;
    script.async = true;
    script.onerror = () => {
      loading = null;
      reject(new Error("youtube iframe api failed to load"));
    };
    document.head.append(script);
  });
  return loading;
}

/** Tests: forget the loaded API. */
export function resetYouTubeApiForTests(): void {
  loading = null;
}
