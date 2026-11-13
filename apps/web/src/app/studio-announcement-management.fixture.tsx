import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { StudioKind } from '@loft/protocol';
import { createRoot } from 'react-dom/client';
import { FixtureReady } from './fixture-ready';
import { MemoryRouter } from 'react-router';

import { createWorld, WorldProvider } from '@/entities/world';
import { openComputer } from '@/features/game-shell';
import { AdminPage } from '@/pages/admin';
import { clientEnv } from '@/shared/config/client-env';
import { StudioComputer } from '@/widgets/studio-computer';

import { studioAnnouncementFixtureMocks, startStudioPlaylistFixtureWorker, announcementAdminListFixtureHandler } from './dev-mocks';
import './styles.css';

if (!clientEnv.isDev) throw new Error('Test fixture is dev-only');
const { createStudioAnnouncementMock, createStudioMock, createPlaybackMock, createIdentityMock, mockViewers, worldMessages: m } = studioAnnouncementFixtureMocks;
const mode = new URLSearchParams(location.search).get('view') ?? 'owner';
const viewer = mockViewers.onboarded();
const id = 'studio-1';
const today = new Date(new Date().getTime() + 9 * 3_600_000).toISOString().slice(0, 10);
const date = (days: number) => new Date(Date.parse(today) + days * 86_400_000).toISOString().slice(0, 10);
const mock = createStudioAnnouncementMock({ studioId: id, today, publicStudios: [{ studioId: 'public-1', name: '공개 작업실 1' }, { studioId: 'public-2', name: '공개 작업실 2' }], items: [
  { id: 'live', title: '오늘 밤 9시 라이브', body: '새로 만든 곡 세 곡 처음 들려드려요. 늦게 오셔도 괜찮아요!', startDate: today, endDate: date(1), pinned: true, state: 'ACTIVE', version: 1, endedAt: null },
  { id: 'lofi', title: '이번 주는 로파이 위주로 틀어요', body: '작업하면서 듣기 좋은 곡 위주예요.\n추천 곡은 큐에 넣어 주세요.', startDate: today, endDate: date(5), pinned: false, state: 'ACTIVE', version: 0, endedAt: null },
  { id: 'mic', title: '녹음할 땐 마이크 꺼 주세요', body: '부스에 불 켜져 있으면 녹음 중이에요.', startDate: today, endDate: null, pinned: false, state: 'ACTIVE', version: 0, endedAt: null },
  { id: 'scheduled', title: '토요일 오후 합주 모집', body: '같이 하실 분 큐에 합주 곡 넣어 주세요.', startDate: date(3), endDate: date(3), pinned: false, state: 'SCHEDULED', version: 0, endedAt: null },
  { id: 'ended', title: '지난 감상회', body: '다시 만나요.', startDate: date(-3), endDate: date(-1), pinned: false, state: 'ENDED', version: 0, endedAt: `${date(-1)}T15:00:00Z` },
] });
mock.get('public-1').push({ ...mock.get(id)[0]!, id: 'public', title: '금요일 밤 공개 감상회', body: '관리자가 고른 곡으로 같이 들어요.' });
const studio = createStudioMock({ self: { userId: viewer.id, name: '새벽', tag: '1234' }, studio: { name: '새벽작업실', floor: 2, slot: 1 } });
const adminList = announcementAdminListFixtureHandler(() => [{ id, kind: 'ALLOCATED', name: '새벽작업실', floor: 2, slot: 1, locked: false, owner: null, allocatedAt: null, doorPhotoVersion: 0, announcementCount: mock.get(id).filter(item => item.state !== 'ENDED').length }]);
await startStudioPlaylistFixtureWorker(adminList, ...mock.handlers, ...studio.handlers, ...createPlaybackMock().handlers, ...createIdentityMock({ viewer }).handlers);
const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } });
client.setQueryData(['admin', 'studio-applications'], []);
const world = createWorld({ now: () => 0 });
world.connected(() => {});
world.receive(m.snapshot({ selfUserId: viewer.id, presences: [{ userId: viewer.id, displayName: '새벽' }], studio: { studioId: id, name: '새벽작업실', ownerUserId: viewer.id, kind: StudioKind.ALLOCATED, floorId: '2', slot: 1 } }));
openComputer();
createRoot(document.getElementById('root')!).render(<><MemoryRouter><QueryClientProvider client={client}><WorldProvider world={world}>{mode === 'admin' ? <AdminPage /> : <StudioComputer />}</WorldProvider></QueryClientProvider></MemoryRouter><FixtureReady /></>);
