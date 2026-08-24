// Services DI context (S8 — §8.6): the single RemoteTransactionService is
// provided through React Context; components depend on the concrete service
// (the ITransactionService interface is the DI contract for transactions).
import { createContext, useContext, type ReactNode } from 'react';
import { RemoteTransactionService } from '../api/RemoteTransactionService';

const ServicesContext = createContext<RemoteTransactionService | null>(null);

export function ServicesProvider({ children }: { children: ReactNode }) {
  // One instance in BOTH modes (local/remote) — only the base URL and the
  // JWT interceptor differ (client.ts). No browser database (ADR-001).
  const service = new RemoteTransactionService();
  return <ServicesContext.Provider value={service}>{children}</ServicesContext.Provider>;
}

export function useServices(): RemoteTransactionService {
  const services = useContext(ServicesContext);
  if (!services) throw new Error('useServices must be used within ServicesProvider');
  return services;
}
