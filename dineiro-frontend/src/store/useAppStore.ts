// Zustand store (S8 — §8.2): UI state only — NO business data is persisted in
// the browser (ADR-001, NFR05). Simulation selections live here and are sent to
// the back-end forecast as query params (display-only, Domain 4.5 invariant 5).
// ADR-013 (skip-only UX): occurrences are auto-confirmed; the user only skips.
import { create } from 'zustand';

export type SimulationAction = 'skip';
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
      // cycle: off -> skip -> off (ADR-013: skip-only — auto-confirm is implied)
      if (next[key] === 'skip') delete next[key];
      else next[key] = 'skip';
      return { simulations: next };
    }),
  clearSimulations: () => set({ simulations: {} }),
}));
