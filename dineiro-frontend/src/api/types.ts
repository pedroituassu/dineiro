// Dineiro API types (S8 — mirror of the §6 contract; monetary values are strings)

export type TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER';
export type RecurrenceInterval = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY';

export interface Account {
  id: string;
  name: string;
  balance: string;
  initialBalance: string;
  currency: string;
  color?: string;
  active: boolean;
  createdAt: string;
}

export interface AccountRequest {
  name: string;
  initialBalance: string;
  currency: string;
  color?: string;
}

export interface Currency {
  code: string;
  exchangeRateToBase?: string;
  updatedAt: string;
}

export interface Category {
  id: string;
  name: string;
  color?: string;
}

export interface Counterparty {
  id: string;
  name: string;
  active: boolean;
}

export interface Transaction {
  id: string;
  type: TransactionType;
  value: string;
  currency?: string;
  destinationValue?: string;
  destinationCurrency?: string;
  date: string;
  sourceAccountId?: string;
  destinationAccountId?: string;
  sourceCustom?: string;
  destinationCustom?: string;
  categoryId?: string;
  counterpartyId?: string;
  isConfirmed: boolean;
  createdAt: string;
}

export interface TransactionRequest {
  type: TransactionType;
  value: string;
  currency?: string;
  date: string;
  categoryId: string;
  counterpartyId?: string;
  sourceAccountId?: string;
  destinationAccountId?: string;
  sourceCustom?: string;
  destinationCustom?: string;
}

export interface RecurringTemplate {
  id: string;
  value: string;
  type: TransactionType;
  startDate: string;
  endDate?: string;
  interval: RecurrenceInterval;
  autoConfirm: boolean;
  lastDayOfMonth: boolean;
  currency?: string;
  sourceAccountId?: string;
  destinationAccountId?: string;
  sourceCustom?: string;
  destinationCustom?: string;
  categoryId?: string;
  counterpartyId?: string;
}

export interface RecurringTemplateRequest {
  value: string;
  type: TransactionType;
  startDate: string;
  endDate?: string;
  interval: RecurrenceInterval;
  autoConfirm?: boolean;
  lastDayOfMonth?: boolean;
  currency?: string;
  sourceAccountId?: string;
  destinationAccountId?: string;
  categoryId: string;
  counterpartyId?: string;
  sourceCustom?: string;
  destinationCustom?: string;
}

export interface OccurrencesResponse {
  occurrences: string[];
  willBeAutoConfirmed: boolean;
}

export interface Settings {
  baseCurrency: string;
  updatedAt: string;
}

export interface ForecastPoint {
  date: string;
  totalBalance: string;
}

export interface ForecastWarning {
  code: string;
  currency: string;
}

export interface Forecast {
  baseCurrency: string;
  startDate: string;
  endDate: string;
  points: ForecastPoint[];
  warnings: ForecastWarning[];
}

export interface ConfirmResponse {
  confirmed: number;
  transactionIds: string[];
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface ApiError {
  error: string;
  code: string;
  field?: string;
}
