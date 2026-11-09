import { useStore } from "zustand";
import { createStore } from "zustand/vanilla";

/** Derived badge metadata only; the snapshot itself belongs to TanStack Query. */
export const friendRequestStore = createStore<{ receivedCount: number }>()(() => ({ receivedCount: 0 }));
export const setReceivedRequestCount = (receivedCount: number) => friendRequestStore.setState({ receivedCount });
export const useReceivedRequestCount = () => useStore(friendRequestStore, (state) => state.receivedCount);
