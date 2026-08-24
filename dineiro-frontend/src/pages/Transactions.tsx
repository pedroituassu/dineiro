// Transactions (S8 — FR03/FR06): list with filters + create. All flows go
// through the API (NFR06/ADR-001); free text and saved counterparties are both
// supported (Domain 4.1 filling rule).
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import type { Account, Category, Counterparty, Transaction, TransactionRequest } from '../api/types';

export default function Transactions() {
  const services = useServices();
  const [items, setItems] = useState<Transaction[]>([]);
  const [totalItems, setTotalItems] = useState(0);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [counterparties, setCounterparties] = useState<Counterparty[]>([]);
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
  const [formAccount, setFormAccount] = useState('');
  const [formCategory, setFormCategory] = useState('');
  const [formCounterparty, setFormCounterparty] = useState('');
  const [customText, setCustomText] = useState('');

  const loadRefs = () => {
    services.listAccounts().then((p) => setAccounts(p.items)).catch(() => undefined);
    services.listCategories().then(setCategories).catch(() => undefined);
    services.listCounterparties().then(setCounterparties).catch(() => undefined);
  };

  const load = () => {
    services.list({ q: q || undefined, accountId: accountId || undefined,
      categoryId: categoryId || undefined, dateFrom: dateFrom || undefined, dateTo: dateTo || undefined, size: 50 })
      .then((page) => { setItems(page.items); setTotalItems(page.totalItems); })
      .catch((e) => setError(errMsg(e)));
  };

  useEffect(loadRefs, [services]);
  useEffect(() => { load(); }, [services, q, accountId, categoryId, dateFrom, dateTo]);

  const submit = async () => {
    setError(null);
    try {
      const isIncome = type === 'INCOME';
      const isTransfer = type === 'TRANSFER';
      const body: TransactionRequest = {
        type, value, date, categoryId: formCategory,
        sourceAccountId: !isIncome ? (formAccount || undefined) : undefined,
        destinationAccountId: isIncome || isTransfer ? (formAccount || undefined) : undefined,
        counterpartyId: formCounterparty || undefined,
        sourceCustom: !isIncome ? (customText || undefined) : undefined,
        destinationCustom: isIncome ? (customText || undefined) : undefined,
      };
      await services.create(body);
      setValue('10.00'); setFormAccount(''); setCustomText(''); setFormCounterparty('');
      load();
    } catch (e) {
      setError(errMsg(e));
    }
  };

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Transactions</h1>
      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}

      <div className="bg-white rounded-lg shadow p-4 mb-4">
        <h2 className="font-semibold mb-3">New transaction</h2>
        <div className="grid md:grid-cols-8 gap-2 text-sm">
          <select value={type} onChange={(e) => setType(e.target.value as TransactionRequest['type'])}
                  className="border rounded px-2 py-1.5">
            <option value="EXPENSE">Expense</option><option value="INCOME">Income</option>
            <option value="TRANSFER">Transfer</option>
          </select>
          <input value={value} onChange={(e) => setValue(e.target.value)} className="border rounded px-2 py-1.5" />
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="border rounded px-2 py-1.5" />
          <select value={formAccount} onChange={(e) => setFormAccount(e.target.value)} className="border rounded px-2 py-1.5">
            <option value="">— wallet —</option>
            {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
          </select>
          <select value={formCategory} onChange={(e) => setFormCategory(e.target.value)} className="border rounded px-2 py-1.5">
            <option value="">— category —</option>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
          <select value={formCounterparty} onChange={(e) => setFormCounterparty(e.target.value)} className="border rounded px-2 py-1.5">
            <option value="">— counterparty —</option>
            {counterparties.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
          <input value={customText} onChange={(e) => setCustomText(e.target.value)} placeholder="or free text"
                 className="border rounded px-2 py-1.5" />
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
            <th className="p-3">Date</th><th>Type</th><th>Value</th><th>Source</th><th>Destination</th><th>Category</th>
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
              <td>{categories.find((c) => c.id === t.categoryId)?.name ?? '—'}</td>
            </tr>
          ))}
          {items.length === 0 && <tr><td colSpan={6} className="p-3 text-gray-400">No transactions.</td></tr>}
        </tbody>
      </table>
    </div>
  );
}
