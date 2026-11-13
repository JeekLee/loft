import { useState } from "react";
import { createRoot } from "react-dom/client";
import { FixtureReady } from "./fixture-ready";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { QueueAddDialog, PlaylistAddDialog } from "@/features/queue-add";
import { libraryApi } from "@/shared/api/library";
import { clientEnv } from "@/shared/config/client-env";
import { startLibraryFixtureMocks } from "./dev-mocks";
import "./styles.css";
const MODE = new URLSearchParams(window.location.search).has("admin") ? "admin" : "owner";
const STUDIO = "public-1";
if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
const params = new URLSearchParams(window.location.search);
const library = await startLibraryFixtureMocks();
await libraryApi.get();
const upload = library.state.items.find(item => item.uploadId === "my-mp3")!;
upload.folderIds = ["night"]; upload.folderAddedAt = { night: "2026-11-07T00:30:00Z" };
const track = library.state.items.find(item => item.id === "track")!;
track.folderIds = ["lofi"]; track.folderAddedAt = { lofi: "2026-11-07T00:30:00Z" };
const sample = { id: "seed", source: "SOUNDCLOUD" as const, sourceRef: "other", sourceUrl: null, title: "Existing", durationMs: 120000, thumbnailUrl: null, addedBy: { userId: "me", name: "Me" }, perform: false, hasCover: false };
if (params.has("partial")) library.playlist.queues.set(STUDIO, Array.from({ length: 4 }, (_, i) => ({ ...sample, id: `seed-${i}`, sourceRef: `other-${i}` })));
if (params.has("long")) for (let i = 1; i <= 40; i++) library.state.items.push({ ...track, id: `long-${i}`, trackId: `long-${i}`, title: `Long ${i}`, folderIds: [], folderAddedAt: {} });
Object.assign(window, { __multiSelectFixture: { requests: library.playlist.requests } });
function Fixture() {
  const [open, setOpen] = useState(true);
  return open ? params.has("playlist") ? <PlaylistAddDialog studioId={STUDIO} mode={MODE} onClose={() => setOpen(false)} /> : <QueueAddDialog studioId={STUDIO} onClose={() => setOpen(false)} /> : null;
}
createRoot(document.getElementById("root")!).render(<><MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><Fixture /></QueryClientProvider></MemoryRouter><FixtureReady /></>);
