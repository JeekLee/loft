import type { components } from '@/shared/api/http';
export type Gathering = components['schemas']['GatheringItem'];
export type GatheringPage = components['schemas']['GatheringPage'];
export type GatheringCreate = components['schemas']['CreateGatheringRequest'];
export type GatheringEdit = components['schemas']['EditGatheringRequest'];
export type GatheringFormValue = components['schemas']['GatheringForm'];
export type GatheringVenueCounts = components['schemas']['AdminGatheringVenues'];
export type GatheringDetail = Gathering | components['schemas']['GatheringTakenDown'];
