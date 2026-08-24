// Counterparties (S8 — FR02): CRUD; deletion surfaces the affected count and
// the logical/physical choice (Domain 4.9.3, 4.9.5). No INTERNAL/EXTERNAL type
// (ADR-006).
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import type { Counterparty } from '../api/types';
import DeletionDialog, { type DeleteChoice } from '../components/DeletionDialog';

export default function Counterparties() {
  const services = useServices();
  const [items, setItems] = useState<Counterparty[]>([]);
  const [includeInactive, setIncludeInactive] = useState(false);
  const [name, setName] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [deleting, setDeleting] = useState<{ cp: Counterparty; affected: number } | null>(null);

  const load = () => services.listCounterparties(includeInactive).then(setItems).catch(() => undefined);
  useEffect(() => { load(); }, [services, includeInactive]);

  const submit = async () => {
    setError(null);
    try {
      await services.createCounterparty({ name });
      setName(''); load();
    } catch (e) { setError(errMsg(e)); }
  };

  const askDelete = async (cp: Counterparty) => {
    const page = await services.list({ counterpartyId: cp.id, size: 1 });
    setDeleting({ cp, affected: page.totalItems });
  };

  const doDelete = async (choice: DeleteChoice) => {
    if (!deleting) return;
    await services.deleteCounterparty(deleting.cp.id, choice);
    setDeleting(null);
    load();
  };

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Counterparties</h1>
      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}
      <div className="bg-white rounded-lg shadow p-4 mb-4 flex gap-2">
        <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Name (e.g. XP Company)"
               className="border rounded px-2 py-1.5 flex-1" />
        <button onClick={submit} className="bg-indigo-600 text-white rounded px-3 py-1.5 text-sm hover:bg-indigo-700">
          Create
        </button>
      </div>
      <label className="text-sm flex items-center gap-2 mb-3">
        <input type="checkbox" checked={includeInactive} onChange={(e) => setIncludeInactive(e.target.checked)} />
        Include inactive (Domain 4.9.3)
      </label>
      <ul className="bg-white rounded-lg shadow divide-y">
        {items.map((cp) => (
          <li key={cp.id} className={`p-3 flex items-center justify-between text-sm ${cp.active ? '' : 'opacity-50'}`}>
            <span>{cp.name} {!cp.active && <span className="text-xs text-gray-400">(inactive)</span>}</span>
            <button onClick={() => askDelete(cp)} className="text-red-600 hover:underline">Delete</button>
          </li>
        ))}
      </ul>
      {deleting && (
        <DeletionDialog
          title={`Delete counterparty "${deleting.cp.name}"?`}
          affected={deleting.affected}
          onConfirm={doDelete}
          onClose={() => setDeleting(null)}
        />
      )}
    </div>
  );
}
