import { createContext, type ReactNode, useContext } from "react";
import { useStore } from "zustand";

import { createPerform, type Perform, type PerformView } from "../model/perform";

const context = createContext<Perform | null>(null);
const inert = createPerform();
export function PerformProvider({ perform, children }: { perform: Perform | null; children: ReactNode }) {
  return <context.Provider value={perform}>{children}</context.Provider>;
}
export const usePerform = () => useContext(context);
export const usePerformState = <T,>(selector: (state: PerformView) => T) =>
  useStore(usePerform()?.store ?? inert.store, selector);
