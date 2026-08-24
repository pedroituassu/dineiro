// Zustand store (S8 — §8.2): UI state only — NO business data is persisted in
// the browser (ADR-001, NFR06). Simulation selections live here and are sent to
// the back-end forecast as query params (display-only, Domain 4.5 invariant 5).
import { create } from 'zustand';

export type SimulationAction = 'confirm' | 'skip';
export type SimulationKey = string; // `${templateId}:${date}`

interface AppState {
  baseCurrency: string;
  setBaseCurrency: (code: string) => void;
  simulations: Record<SimulationKey, SimulationAction>;
  toggleSimulation: (key: SimulationKey) => void;
  clearSimulations: () => void;
}

export const useAppStore = create<AppState>((set) => ({
  baseCurrency: 'BRL',
  setBaseCurrency: (code) => set({ baseCurrency: code }),
  simulations: {},
  toggleSimulation: (key) =>
    set((state) => {
      const next = { ...state.simulations };
      // cycle: off -> confirm -> skip -> off (FR07: simulate confirm AND skip)
      if (next[key] === 'confirm') next[key] = 'skip';
      else if (next[key] === 'skip') delete next[key];
      else next[key] = 'confirm';
      return { simulations: next };
    }),
  clearSimulations: () => set({ simulations: {} }),
}));
