// ITransactionService — front-end Dependency Injection contract (S8 — §8.6).
// Single implementation: RemoteTransactionService (Axios → Spring Boot API).
import type { Transaction, TransactionRequest, PageResponse } from './types';

export interface TransactionFilters {
  page?: number;
  size?: number;
  dateFrom?: string;
  dateTo?: string;
  categoryId?: string;
  accountId?: string;
  counterpartyId?: string;
  templateId?: string;
  q?: string;
}

export interface ITransactionService {
  create(data: TransactionRequest): Promise<Transaction>;
  list(filters?: TransactionFilters): Promise<PageResponse<Transaction>>;
}
