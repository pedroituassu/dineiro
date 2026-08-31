// Wallets (S8 — FR01): list/create/edit/delete. Deletion surfaces the affected
// record count and forces the logical/physical choice (Domain 4.9.2, 4.9.5).
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import type { Account } from '../api/types';
import DeletionDialog, { type DeleteChoice } from '../components/DeletionDialog';

export default function Wallets() {
  const services = useServices();
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [includeInactive, setIncludeInactive] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // form state
  const [name, setName] = useState('');
  const [initialBalance, setInitialBalance] = useState('0.00');
  const [currency, setCurrency] = useState('BRL');
  const [color, setColor] = useState('');
  const [editing, setEditing] = useState<Account | null>(null);
  const [deleting, setDeleting] = useState<{ account: Account; affected: number } | null>(null);

  const load = () => {
    services.listAccounts(includeInactive).then((page) => setAccounts(page.items))
      .catch((e) => setError(errMsg(e)));
  };

  useEffect(() => { load(); }, [services, includeInactive]);

  const submit = async () => {
    setError(null);
    try {
      if (editing) {
        await services.updateAccount(editing.id, { name, initialBalance, currency, color: color || undefined });
      } else {
        await services.createAccount({ name, initialBalance, currency, color: color || undefined });
      }
      setName(''); setInitialBalance('0.00'); setCurrency('BRL'); setColor(''); setEditing(null);
      load();
    } catch (e) {
      setError(errMsg(e));
    }
  };

  const askDelete = async (account: Account) => {
    // affected count via the FR06 transaction filter (Domain 4.9: inform before
    // confirming) + referencing templates (physical delete cascades them, FR01.2)
    const page = await services.list({ accountId: account.id, size: 1 });
    const templates = await services.listTemplates().catch(() => []);
    const templateCount = templates.filter((t) => t.sourceAccountId === account.id
      || t.destinationAccountId === account.id).length;
    setDeleting({ account, affected: page.totalItems + templateCount });
  };

  const doDelete = async (choice: DeleteChoice) => {
    if (!deleting) return;
    await services.deleteAccount(deleting.account.id, choice);
    setDeleting(null);
    load();
  };

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Wallets</h1>
      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}

      <div className="bg-white rounded-lg shadow p-4 mb-6">
        <h2 className="font-semibold mb-3">{editing ? `Edit ${editing.name}` : 'New wallet'}</h2>
        <div className="grid md:grid-cols-5 gap-2">
          <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Name"
                 className="border rounded px-2 py-1.5" />
          <input value={initialBalance} onChange={(e) => setInitialBalance(e.target.value)} placeholder="Initial balance"
                 className="border rounded px-2 py-1.5" />
          <input value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} placeholder="BRL"
                 className="border rounded px-2 py-1.5" />
          <input value={color} onChange={(e) => setColor(e.target.value)} placeholder="#color"
                 className="border rounded px-2 py-1.5" />
          <button onClick={submit} className="bg-indigo-600 text-white rounded px-3 py-1.5 text-sm hover:bg-indigo-700">
            {editing ? 'Save' : 'Create'}
          </button>
        </div>
        {editing && (
          <button onClick={() => { setEditing(null); setName(''); setInitialBalance('0.00'); setCurrency('BRL'); setColor(''); }}
                  className="text-xs text-gray-500 mt-2 underline">
            Cancel edit
          </button>
        )}
      </div>

      <label className="text-sm flex items-center gap-2 mb-3">
        <input type="checkbox" checked={includeInactive} onChange={(e) => setIncludeInactive(e.target.checked)} />
        Include inactive (Domain 4.9.2)
      </label>

      <table className="w-full bg-white rounded-lg shadow text-sm">
        <thead>
          <tr className="text-left border-b">
            <th className="p-3">Name</th><th>Balance</th><th>Initial</th><th>Currency</th><th></th>
          </tr>
        </thead>
        <tbody>
          {accounts.map((a) => (
            <tr key={a.id} className={a.active ? '' : 'opacity-50'}>
              <td className="p-3">
                {a.name} {!a.active && <span className="text-xs text-gray-400">(inactive)</span>}
              </td>
              <td>{a.balance}</td><td>{a.initialBalance}</td><td>{a.currency}</td>
              <td className="text-right p-3 space-x-2">
                <button onClick={() => { setEditing(a); setName(a.name); setInitialBalance(a.initialBalance);
                  setCurrency(a.currency); setColor(a.color ?? ''); }}
                        className="text-indigo-600 hover:underline">Edit</button>
                <button onClick={() => askDelete(a)} className="text-red-600 hover:underline">Delete</button>
              </td>
            </tr>
          ))}
          {accounts.length === 0 && <tr><td colSpan={5} className="p-3 text-gray-400">No wallets yet.</td></tr>}
        </tbody>
      </table>

      {deleting && (
        <DeletionDialog
          title={`Delete wallet "${deleting.account.name}"?`}
          affected={deleting.affected}
          onConfirm={doDelete}
          onClose={() => setDeleting(null)}
        />
      )}
    </div>
  );
}
