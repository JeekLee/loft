import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { createRoot } from 'react-dom/client';
import { MemoryRouter } from 'react-router';
import { bindWorldSession, createWorld, WorldProvider } from '@/entities/world';
import { bindGatheringsSession, type GatheringPage } from '@/entities/gathering';
import { openComputer, openGatheringBoard } from '@/features/game-shell';
import { createSocketClient } from '@/shared/api/realtime';
import { features } from '@/shared/config/features';
import { clientEnv } from '@/shared/config/client-env';
import { BoardWindow } from '@/widgets/board-window';
import { StudioComputer } from '@/widgets/studio-computer';
import { FixtureReady } from './fixture-ready';
import './styles.css';
if (!clientEnv.isDev) throw new Error('Test fixture is dev-only');
const params = new URLSearchParams(location.search);
// Dedicated flag-off fixture: same production flag object, before any component or session reads it.
if (params.get('flag') === 'off') Object.assign(features, { studioEvents: false });
if (params.get('messages') === 'off') Object.assign(features, { messages: false });
const { AdminPage } = await import('@/pages/admin');
const view = params.get('view') ?? 'owner';
const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity }, mutations: { retry: false } } });
// Observable cache readiness for paused-clock tests: a completed HTTP response precedes React Query's
// timer-based observer notification. Tests wait for this commit before flushing that notification tick.
client.getQueryCache().subscribe(event => {
  if (event.query.queryKey.length !== 1 || event.query.queryKey[0] !== 'gatherings') return;
  const data = event.query.state.data as GatheringPage | undefined;
  if (data) document.documentElement.dataset.gatheringServerNow = data.serverNow;
});
const world = createWorld({ now: () => new Date().getTime() });
const socket = createSocketClient({ url: clientEnv.wsUrl, now: () => new Date().getTime(), random: () => 0.5 });
bindWorldSession(world, socket);
if (features.studioEvents) bindGatheringsSession(client, socket);
world.store.subscribe((state, previous) => {
  if (state.status !== 'joined' || previous.status === 'joined') return;
  if (view === 'board') openGatheringBoard(params.get('focus') ?? 'live-friend');
  else if (view === 'owner') openComputer();
});
socket.connect();
createRoot(document.getElementById('root')!).render(<><MemoryRouter><QueryClientProvider client={client}><WorldProvider world={world}>{view === 'admin' ? <AdminPage /> : view === 'board' ? <BoardWindow /> : <StudioComputer />}</WorldProvider></QueryClientProvider></MemoryRouter><FixtureReady /></>);
