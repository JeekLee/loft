import { createContext, type ReactNode, useContext } from "react";

const PanelDisclosure = createContext(true);

/** Disclosure metadata for a preserved panel subtree; media stays mounted while the drawer is closed. */
export function PanelDisclosureProvider({ open, children }: { open: boolean; children: ReactNode }) {
  return <PanelDisclosure value={open}>{children}</PanelDisclosure>;
}

export const usePanelOpen = () => useContext(PanelDisclosure);
