// Recurring templates (S8 — FR05): CRUD + on-demand confirm + scoped deletion
// (occurrence / series-from / all — Domain 4.9.4).
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import type { RecurringTemplate, RecurringTemplateRequest } from '../api/types';

export default function Templates() {
  const services = useServices();
  const [items, setItems] = useState<RecurringTemplate[]>([]);
  const [error, setError] = useState<string | null>(null);

  const [value, setValue] = useState('100.00');
  const [type, setType] = useState<RecurringTemplateRequest['type']>('EXPENSE');
  const [interval, setInterval] = useState<RecurringTemplateRequest['interval']>('MONTHLY');
  const [startDate, setStartDate] = useState(new Date().toISOString().slice(0, 10));
  const [autoConfirm, setAutoConfirm] = useState(false);
  const [lastDay, setLastDay] = useState(false);
  const [accountId, setAccountId] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [accounts, setAccounts] = useState<{ id: string; name: string }[]>([]);
  const [categories, setCategories] = useState<{ id: string; name: string }[]>([]);

  const load = () => {
    services.listTemplates().then(setItems).catch(() => undefined);
    services.listAccounts().then((p) => setAccounts(p.items)).catch(() => undefined);
    services.listCategories().then(setCategories).catch(() => undefined);
  };
  useEffect(() => { load(); }, [services]);

  const submit = async () => {
    setError(null);
    try {
      await services.createTemplate({
        value, type, interval, startDate, autoConfirm, lastDayOfMonth: lastDay,
        categoryId, sourceAccountId: accountId || undefined,
      });
      setValue('100.00'); setAccountId(''); load();
    } catch (e) { setError(errMsg(e)); }
  };

  const confirm = async (id: string) => {
    try { await services.confirmTemplate(id); load(); }
    catch (e) { setError(errMsg(e)); }
  };

  const [scopeTarget, setScopeTarget] = useState<RecurringTemplate | null>(null);
  const [scope, setScope] = useState<'occurrence' | 'series-from' | 'all'>('occurrence');
  const [scopeDate, setScopeDate] = useState(new Date().toISOString().slice(0, 10));
  const [affected, setAffected] = useState(0);

  const doDelete = async () => {
    if (!scopeTarget) return;
    try {
      await services.deleteTemplate(scopeTarget.id, scope, scope === 'all' ? undefined : scopeDate);
      setScopeTarget(null); load();
    } catch (e) { setError(errMsg(e)); }
  };

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Recurring transactions</h1>
      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}

      <div className="bg-white rounded-lg shadow p-4 mb-4">
        <h2 className="font-semibold mb-3">New template</h2>
        <div className="grid md:grid-cols-9 gap-2 text-sm">
          <select value={type} onChange={(e) => setType(e.target.value as RecurringTemplateRequest['type'])}
                  className="border rounded px-2 py-1.5">
            <option value="EXPENSE">Expense</option><option value="INCOME">Income</option>
            <option value="TRANSFER">Transfer</option>
          </select>
          <input value={value} onChange={(e) => setValue(e.target.value)} className="border rounded px-2 py-1.5" />
          <select value={interval} onChange={(e) => setInterval(e.target.value as RecurringTemplateRequest['interval'])}
                  className="border rounded px-2 py-1.5">
            <option value="DAILY">Daily</option><option value="WEEKLY">Weekly</option>
            <option value="MONTHLY">Monthly</option><option value="YEARLY">Yearly</option>
          </select>
          <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} className="border rounded px-2 py-1.5" />
          <select value={accountId} onChange={(e) => setAccountId(e.target.value)} className="border rounded px-2 py-1.5">
            <option value="">— wallet —</option>
            {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
          </select>
          <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)} className="border rounded px-2 py-1.5">
            <option value="">— category —</option>
            {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
          <label className="flex items-center gap-1"><input type="checkbox" checked={autoConfirm}
                 onChange={(e) => setAutoConfirm(e.target.checked)} /> auto</label>
          <label className="flex items-center gap-1"><input type="checkbox" checked={lastDay}
                 onChange={(e) => setLastDay(e.target.checked)} /> last day</label>
          <button onClick={submit} className="bg-indigo-600 text-white rounded px-3 py-1.5 hover:bg-indigo-700">Create</button>
        </div>
      </div>

      <ul className="bg-white rounded-lg shadow divide-y">
        {items.map((t) => (
          <li key={t.id} className="p-3 flex items-center justify-between text-sm">
            <span>
              {t.type} · {t.value} · {t.interval}
              {t.autoConfirm ? ' · autoConfirm' : ''}
              {t.lastDayOfMonth ? ' · lastDay' : ''}
              <span className="text-gray-400 ml-2">start {t.startDate}</span>
            </span>
            <span className="space-x-3">
              <button onClick={() => confirm(t.id)} className="text-indigo-600 hover:underline">Confirm due</button>
              <button onClick={async () => {
                  const page = await services.list({ templateId: t.id, size: 1 });
                  setAffected(page.totalItems); // Domain 4.9: inform affected records
                  setScopeTarget(t); setScope('occurrence');
                }}
                      className="text-red-600 hover:underline">Delete…</button>
            </span>
          </li>
        ))}
        {items.length === 0 && <li className="p-3 text-gray-400">No templates yet.</li>}
      </ul>

      {scopeTarget && (
        <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
          <div className="bg-white rounded-lg shadow-xl p-6 w-full max-w-md">
            <h3 className="text-lg font-semibold mb-2">Delete occurrences (Domain 4.9.4)</h3>
            <p className="text-sm text-gray-600 mb-3">
              {affected} confirmed transaction(s) generated by this template.
            </p>
            <label className="block text-sm mb-2">
              <input type="radio" checked={scope === 'occurrence'} onChange={() => setScope('occurrence')} className="mr-2" />
              Only this occurrence (recorded as skipped — never regenerated/confirmed)
            </label>
            <label className="block text-sm mb-2">
              <input type="radio" checked={scope === 'series-from'} onChange={() => setScope('series-from')} className="mr-2" />
              This and future ones (series terminated)
            </label>
            <label className="block text-sm mb-3">
              <input type="radio" checked={scope === 'all'} onChange={() => setScope('all')} className="mr-2" />
              All in the series (template + generated transactions)
            </label>
            {scope !== 'all' && (
              <input type="date" value={scopeDate} onChange={(e) => setScopeDate(e.target.value)}
                     className="border rounded px-2 py-1.5 text-sm mb-3" />
            )}
            <div className="flex justify-end gap-2">
              <button onClick={() => setScopeTarget(null)} className="px-3 py-1.5 rounded text-sm bg-gray-200">Cancel</button>
              <button onClick={doDelete} className="px-3 py-1.5 rounded text-sm bg-red-600 text-white">Delete</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
