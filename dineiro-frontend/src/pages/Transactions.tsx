// Transactions (S8 — FR03/FR06): list with filters + create + delete. All flows
// go through the API (NFR05/ADR-001). Per-type source/destination semantics
// (Domain 4.1): INCOME → destination wallet required + source (counterparty |
// free text); EXPENSE → source wallet required + destination (counterparty |
// free text); TRANSFER → both internal wallets, distinct. Value must be
// positive (the type encodes direction); currency optional (inherits the wallet
// when empty); description optional (ADR-012). Deletion confirms the affected
// count first (Domain 4.9.5 — never silent).
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import type { Account, Category, Counterparty, Currency, Transaction, TransactionRequest } from '../api/types';

export default function Transactions() {
  const services = useServices();
  const [items, setItems] = useState<Transaction[]>([]);
  const [totalItems, setTotalItems] = useState(0);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [counterparties, setCounterparties] = useState<Counterparty[]>([]);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [error, setError] = useState<string | null>(null);

  // filters
  const [q, setQ] = useState('');
  const [accountId, setAccountId] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');

  // form
  const [type, setType] = useState<TransactionRequest['type']>('EXPENSE');
  const [value, setValue] = useState('10.00');
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [formCurrency, setFormCurrency] = useState('');
  const [sourceWallet, setSourceWallet] = useState('');   // EXPENSE / TRANSFER
  const [destWallet, setDestWallet] = useState('');       // INCOME / TRANSFER
  const [formCategory, setFormCategory] = useState('');
  const [formCounterparty, setFormCounterparty] = useState('');
  const [customText, setCustomText] = useState('');       // INCOME source / EXPENSE destination
  const [description, setDescription] = useState('');

  // delete confirmation (Domain 4.9.5: never silent — show affected count)
  const [deleting, setDeleting] = useState<Transaction | null>(null);

  const loadRefs = () => {
    services.listAccounts().then((p) => setAccounts(p.items)).catch(() => undefined);
    services.listCategories().then(setCategories).catch(() => undefined);
    services.listCounterparties().then(setCounterparties).catch(() => undefined);
    services.listCurrencies().then(setCurrencies).catch(() => undefined);
  };

  const load = () => {
    services.list({ q: q || undefined, accountId: accountId || undefined,
      categoryId: categoryId || undefined, dateFrom: dateFrom || undefined, dateTo: dateTo || undefined, size: 50 })
      .then((page) => { setItems(page.items); setTotalItems(page.totalItems); })
      .catch((e) => setError(errMsg(e)));
  };

  useEffect(loadRefs, [services]);
  useEffect(() => { load(); }, [services, q, accountId, categoryId, dateFrom, dateTo]);

  const isIncome = type === 'INCOME';
  const isTransfer = type === 'TRANSFER';

  const validate = (): string | null => {
    const amount = Number(value);
    if (!Number.isFinite(amount) || amount <= 0) {
      return 'Value must be a positive number.';
    }
    if (isIncome && !destWallet) return 'Income requires a destination wallet.';
    if (!isIncome && !sourceWallet) return 'This transaction requires a source wallet.';
    if (isTransfer) {
      if (!destWallet) return 'Transfer requires a destination wallet.';
      if (destWallet === sourceWallet) return 'Transfer source and destination must be different wallets.';
    }
    if (isIncome && !customText.trim() && !formCounterparty) {
      return 'Income requires a source (counterparty or free text).';
    }
    if (!isIncome && !isTransfer && !customText.trim() && !formCounterparty) {
      return 'Expense requires a destination (counterparty or free text).';
    }
    if (!formCategory) return 'Category is required.';
    return null;
  };

  const submit = async () => {
    setError(null);
    const problem = validate();
    if (problem) { setError(problem); return; }
    try {
      const body: TransactionRequest = {
        type, value, date,
        currency: formCurrency || undefined,
        categoryId: formCategory,
        sourceAccountId: isIncome ? undefined : (sourceWallet || undefined),
        destinationAccountId: isIncome || isTransfer ? (destWallet || undefined) : undefined,
        counterpartyId: formCounterparty || undefined,
        sourceCustom: isIncome ? (customText || undefined) : undefined,
        destinationCustom: !isIncome && !isTransfer ? (customText || undefined) : undefined,
        description: description || undefined,
      };
      await services.create(body);
      setValue('10.00'); setSourceWallet(''); setDestWallet(''); setCustomText('');
      setFormCounterparty(''); setFormCurrency(''); setDescription(''); setFormCategory('');
      load();
    } catch (e) {
      setError(errMsg(e));
    }
  };

  const doDelete = async () => {
    if (!deleting) return;
    setError(null);
    try {
      await services.deleteTransaction(deleting.id);
      setDeleting(null);
      load();
    } catch (e) {
      setError(errMsg(e));
    }
  };

  const currencyOptions = [...new Set(accounts.map((a) => a.currency).concat(currencies.map((c) => c.code)))].sort();

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Transactions</h1>
      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}

      <div className="bg-white rounded-lg shadow p-4 mb-4">
        <h2 className="font-semibold mb-3">New transaction</h2>
        <div className="grid md:grid-cols-8 gap-2 text-sm items-end">
          <label className="flex flex-col gap-1">
            <span className="text-xs text-gray-500">Type</span>
            <select value={type} onChange={(e) => setType(e.target.value as TransactionRequest['type'])}
                    className="border rounded px-2 py-1.5">
              <option value="EXPENSE">Expense</option><option value="INCOME">Income</option>
              <option value="TRANSFER">Transfer</option>
            </select>
          </label>
          <label className="flex flex-col gap-1">
            <span className="text-xs text-gray-500">Value</span>
            <input value={value} onChange={(e) => setValue(e.target.value)} className="border rounded px-2 py-1.5" />
          </label>
          <label className="flex flex-col gap-1">
            <span className="text-xs text-gray-500">Date</span>
            <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="border rounded px-2 py-1.5" />
          </label>
          <label className="flex flex-col gap-1">
            <span className="text-xs text-gray-500">Currency (optional)</span>
            <select value={formCurrency} onChange={(e) => setFormCurrency(e.target.value)} className="border rounded px-2 py-1.5">
              <option value="">inherit wallet</option>
              {currencyOptions.map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
          </label>

          {/* Wallet side (per type): INCOME → destination; EXPENSE/TRANSFER → source */}
          <label className="flex flex-col gap-1">
            <span className="text-xs text-gray-500">
              {isIncome ? 'Destination (wallet, required)' : 'Source (wallet, required)'}
            </span>
            <select
              value={isIncome ? destWallet : sourceWallet}
              onChange={(e) => (isIncome ? setDestWallet(e.target.value) : setSourceWallet(e.target.value))}
              className="border rounded px-2 py-1.5"
            >
              <option value="">— wallet —</option>
              {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
            </select>
          </label>

          {isTransfer && (
            <label className="flex flex-col gap-1">
              <span className="text-xs text-gray-500">Destination (wallet, required)</span>
              <select value={destWallet} onChange={(e) => setDestWallet(e.target.value)} className="border rounded px-2 py-1.5">
                <option value="">— wallet —</option>
                {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
              </select>
            </label>
          )}

          {!isTransfer && (
            <>
              <label className="flex flex-col gap-1">
                <span className="text-xs text-gray-500">
                  {isIncome ? 'Source (counterparty | free text)' : 'Destination (counterparty | free text)'}
                </span>
                <select value={formCounterparty} onChange={(e) => setFormCounterparty(e.target.value)} className="border rounded px-2 py-1.5">
                  <option value="">— counterparty —</option>
                  {counterparties.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </label>
              <label className="flex flex-col gap-1">
                <span className="text-xs text-gray-500">or free text</span>
                <input value={customText} onChange={(e) => setCustomText(e.target.value)}
                       placeholder={isIncome ? 'Source text' : 'Destination text'}
                       className="border rounded px-2 py-1.5" />
              </label>
            </>
          )}

          <label className="flex flex-col gap-1">
            <span className="text-xs text-gray-500">Description (optional)</span>
            <input value={description} onChange={(e) => setDescription(e.target.value)} placeholder="e.g. August bill"
                   className="border rounded px-2 py-1.5" />
          </label>
          <label className="flex flex-col gap-1">
            <span className="text-xs text-gray-500">Category</span>
            <select value={formCategory} onChange={(e) => setFormCategory(e.target.value)} className="border rounded px-2 py-1.5">
              <option value="">— category —</option>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </label>
          <button onClick={submit} className="bg-indigo-600 text-white rounded px-3 py-1.5 hover:bg-indigo-700">
            Add
          </button>
        </div>
      </div>

      <div className="bg-white rounded-lg shadow p-4 mb-4 text-sm grid md:grid-cols-5 gap-2">
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search text…"
               className="border rounded px-2 py-1.5" />
        <select value={accountId} onChange={(e) => setAccountId(e.target.value)} className="border rounded px-2 py-1.5">
          <option value="">all wallets</option>
          {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
        </select>
        <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)} className="border rounded px-2 py-1.5">
          <option value="">all categories</option>
          {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
        </select>
        <input type="date" value={dateFrom} onChange={(e) => setDateFrom(e.target.value)} className="border rounded px-2 py-1.5" />
        <input type="date" value={dateTo} onChange={(e) => setDateTo(e.target.value)} className="border rounded px-2 py-1.5" />
      </div>

      <p className="text-sm text-gray-500 mb-2">{totalItems} transaction(s)</p>
      <table className="w-full bg-white rounded-lg shadow text-sm">
        <thead>
          <tr className="text-left border-b">
            <th className="p-3">Date</th><th>Type</th><th>Value</th><th>Source</th><th>Destination</th>
            <th>Description</th><th>Category</th><th></th>
          </tr>
        </thead>
        <tbody>
          {items.map((t) => (
            <tr key={t.id} className="border-b last:border-0">
              <td className="p-3">{t.date}</td>
              <td>{t.type}</td>
              <td>{t.value} {t.currency ?? ''}</td>
              <td>{t.sourceCustom ?? ((t.sourceAccountId ? accounts.find((a) => a.id === t.sourceAccountId)?.name : '') || '—')}</td>
              <td>{t.destinationCustom ?? ((t.destinationAccountId ? accounts.find((a) => a.id === t.destinationAccountId)?.name : '') || '—')}</td>
              <td className="text-gray-600">{t.description ?? '—'}</td>
              <td>{categories.find((c) => c.id === t.categoryId)?.name ?? '—'}</td>
              <td className="text-right pr-3">
                <button onClick={() => setDeleting(t)} className="text-red-600 hover:underline">Delete</button>
              </td>
            </tr>
          ))}
          {items.length === 0 && <tr><td colSpan={8} className="p-3 text-gray-400">No transactions.</td></tr>}
        </tbody>
      </table>

      {deleting && (
        <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
          <div className="bg-white rounded-lg shadow-xl p-6 w-full max-w-md">
            <h3 className="text-lg font-semibold mb-2">Delete transaction?</h3>
            <p className="text-sm text-gray-600 mb-4">
              <span className="font-semibold">{deleting.type} {deleting.value} {deleting.currency ?? ''} · {deleting.date}</span>
              <br />This permanently removes <span className="font-semibold">1</span> transaction and
              recalculates the affected wallet balances. (Domain 4.9.5 — never silent.)
            </p>
            <div className="flex justify-end gap-2">
              <button onClick={() => setDeleting(null)} className="px-3 py-1.5 rounded text-sm bg-gray-200 hover:bg-gray-300">Cancel</button>
              <button onClick={doDelete} className="px-3 py-1.5 rounded text-sm bg-red-600 text-white hover:bg-red-700">Delete</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
