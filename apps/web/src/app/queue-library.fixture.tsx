import { createRoot } from "react-dom/client";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { QueueAddDialog } from "@/features/queue-add";
import { UploadForm } from "@/features/my-uploads";
import { libraryApi } from "@/shared/api/library";
import { clientEnv } from "@/shared/config/client-env";
import { startLibraryFixtureMocks } from "./dev-mocks";
import "./styles.css";
const STUDIO = "public-1";
if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
const library = await startLibraryFixtureMocks();
await libraryApi.get();
const upload = library.state.items.find(item => item.uploadId === "my-mp3");
if (upload) { upload.folderIds = ["lofi"]; upload.folderAddedAt = { lofi: "2026-11-07T00:30:00Z" }; }
const track = library.state.items.find(item => item.id === "track");
if (track) library.state.items.push({ ...track, id: "rain-track", trackId: "3", url: "https://soundcloud.com/hollow-bloom/rain-on-glass", title: "Rain on Glass", artist: "hollow bloom", durationMs: 168000, folderIds: ["lofi"], folderAddedAt: { lofi: "2026-11-07T00:15:00Z" }, addedAt: "2026-11-07T00:15:00Z" });
Object.assign(window, { __queueLibraryFixture: { failNext: () => { library.playlist.queues.set(STUDIO, Array.from({ length: 5 }, (_, i) => ({ id: `cap-${i}`, source: "UPLOAD" as const, sourceRef: `cap-${i}`, sourceUrl: null, title: "cap", durationMs: 1000, thumbnailUrl: null, addedBy: { userId: "me", name: "Me" }, perform: false, hasCover: false }))); } } });
createRoot(document.getElementById("root")!).render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><QueueAddDialog studioId={STUDIO} onClose={() => {}} renderUploadForm={props => <UploadForm {...props} />} /></QueryClientProvider></MemoryRouter>);
