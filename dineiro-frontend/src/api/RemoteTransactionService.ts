// RemoteTransactionService (S8 — §8.6): the SINGLE implementation of
// ITransactionService, used in local AND remote mode. There is NO browser
// database (ADR-001, NFR06) — every read/write goes through this Axios client.
import { apiClient } from './client';
import type { ITransactionService, TransactionFilters } from './ITransactionService';
import type {
  Account, AccountRequest, Category, ConfirmResponse, Counterparty,
  Currency, Forecast, OccurrencesResponse, PageResponse, RecurringTemplate,
  RecurringTemplateRequest, Settings, Transaction, TransactionRequest,
} from './types';

export class RemoteTransactionService implements ITransactionService {
  async create(data: TransactionRequest): Promise<Transaction> {
    const res = await apiClient.post<Transaction>('/transactions', data);
    return res.data;
  }

  async list(filters: TransactionFilters = {}): Promise<PageResponse<Transaction>> {
    const res = await apiClient.get<PageResponse<Transaction>>('/transactions', { params: filters });
    return res.data;
  }

  async updateTransaction(id: string, data: TransactionRequest): Promise<Transaction> {
    const res = await apiClient.put<Transaction>(`/transactions/${id}`, data);
    return res.data;
  }

  async deleteTransaction(id: string): Promise<void> {
    await apiClient.delete(`/transactions/${id}`);
  }

  // --- accounts (FR01) ---
  async listAccounts(includeInactive = false): Promise<PageResponse<Account>> {
    const res = await apiClient.get<PageResponse<Account>>('/accounts', {
      params: { size: 100, includeInactive },
    });
    return res.data;
  }

  async createAccount(data: AccountRequest): Promise<Account> {
    const res = await apiClient.post<Account>('/accounts', data);
    return res.data;
  }

  async updateAccount(id: string, data: AccountRequest): Promise<Account> {
    const res = await apiClient.put<Account>(`/accounts/${id}`, data);
    return res.data;
  }

  /** Domain 4.9.2: deletion needs an explicit logical|physical choice when there is history. */
  async deleteAccount(id: string, mode?: 'logical' | 'physical'): Promise<void> {
    await apiClient.delete(`/accounts/${id}`, { params: { mode } });
  }

  // --- categories (FR04) ---
  async listCategories(): Promise<Category[]> {
    const res = await apiClient.get<Category[]>('/categories');
    return res.data;
  }

  async createCategory(data: { name: string; color?: string }): Promise<Category> {
    const res = await apiClient.post<Category>('/categories', data);
    return res.data;
  }

  async updateCategory(id: string, data: { name: string; color?: string }): Promise<Category> {
    const res = await apiClient.put<Category>(`/categories/${id}`, data);
    return res.data;
  }

  async deleteCategory(id: string): Promise<void> {
    await apiClient.delete(`/categories/${id}`);
  }

  // --- counterparties (FR02) ---
  async listCounterparties(includeInactive = false): Promise<Counterparty[]> {
    const res = await apiClient.get<Counterparty[]>('/counterparties', { params: { includeInactive } });
    return res.data;
  }

  async createCounterparty(data: { name: string }): Promise<Counterparty> {
    const res = await apiClient.post<Counterparty>('/counterparties', data);
    return res.data;
  }

  async updateCounterparty(id: string, data: { name: string }): Promise<Counterparty> {
    const res = await apiClient.put<Counterparty>(`/counterparties/${id}`, data);
    return res.data;
  }

  /** Domain 4.9.3: deletion needs an explicit logical|physical choice when in use. */
  async deleteCounterparty(id: string, mode?: 'logical' | 'physical'): Promise<void> {
    await apiClient.delete(`/counterparties/${id}`, { params: { mode } });
  }

  // --- recurring templates (FR05) ---
  async listTemplates(): Promise<RecurringTemplate[]> {
    const res = await apiClient.get<RecurringTemplate[]>('/recurring-templates');
    return res.data;
  }

  async createTemplate(data: RecurringTemplateRequest): Promise<RecurringTemplate> {
    const res = await apiClient.post<RecurringTemplate>('/recurring-templates', data);
    return res.data;
  }

  async updateTemplate(id: string, data: RecurringTemplateRequest): Promise<RecurringTemplate> {
    const res = await apiClient.put<RecurringTemplate>(`/recurring-templates/${id}`, data);
    return res.data;
  }

  async confirmTemplate(id: string, occurrenceDate?: string): Promise<ConfirmResponse> {
    const res = await apiClient.post<ConfirmResponse>(`/recurring-templates/${id}/confirm`,
      occurrenceDate ? { occurrenceDate } : undefined);
    return res.data;
  }

  /** Domain 4.9.4: scoped deletion — occurrence|series-from|all (+ date). */
  async deleteTemplate(id: string, scope: 'occurrence' | 'series-from' | 'all', date?: string): Promise<void> {
    await apiClient.delete(`/recurring-templates/${id}`, { params: { scope, date } });
  }

  /** Additive (S8): occurrence dates of a template within a window — powers the simulation UI. */
  async templateOccurrences(id: string, startDate: string, endDate: string): Promise<OccurrencesResponse> {
    const res = await apiClient.get<OccurrencesResponse>(`/recurring-templates/${id}/occurrences`, {
      params: { startDate, endDate },
    });
    return res.data;
  }

  // --- currencies & settings (Domain 4.4) ---
  async listCurrencies(): Promise<Currency[]> {
    const res = await apiClient.get<Currency[]>('/currencies');
    return res.data;
  }

  async setCurrencyRate(code: string, exchangeRateToBase: string): Promise<Currency> {
    const res = await apiClient.put<Currency>(`/currencies/${code}`, { exchangeRateToBase });
    return res.data;
  }

  /** ADR-015: delete a non-base currency's rate (the base rate is fixed at 1). */
  async deleteCurrencyRate(code: string): Promise<void> {
    await apiClient.delete(`/currencies/${code}/rate`);
  }

  async getSettings(): Promise<Settings> {
    const res = await apiClient.get<Settings>('/settings');
    return res.data;
  }

  async setBaseCurrency(baseCurrency: string): Promise<Settings> {
    const res = await apiClient.put<Settings>('/settings', { baseCurrency });
    return res.data;
  }

  // --- forecast (FR07) ---
  async forecast(startDate: string, endDate: string,
                 simulateConfirm: string[] = [], simulateSkip: string[] = []): Promise<Forecast> {
    const res = await apiClient.get<Forecast>('/forecast', {
      params: {
        startDate, endDate,
        simulateConfirm: simulateConfirm.length ? simulateConfirm : undefined,
        simulateSkip: simulateSkip.length ? simulateSkip : undefined,
      },
    });
    return res.data;
  }
}

/** DI factory (§8.6): one service instance in BOTH modes — the difference is only
 *  the base URL and whether the JWT interceptor attaches a token. */
export const transactionService: ITransactionService = new RemoteTransactionService();
