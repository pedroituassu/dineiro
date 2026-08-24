// Categories (S8 — FR04): unlimited categories; the default "Other" is
// protected server-side (Domain 4.9.1).
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import type { Category } from '../api/types';

export default function Categories() {
  const services = useServices();
  const [items, setItems] = useState<Category[]>([]);
  const [name, setName] = useState('');
  const [color, setColor] = useState('');
  const [error, setError] = useState<string | null>(null);

  const load = () => services.listCategories().then(setItems).catch(() => undefined);
  useEffect(() => { load(); }, [services]);

  const submit = async () => {
    setError(null);
    try {
      await services.createCategory({ name, color: color || undefined });
      setName(''); setColor(''); load();
    } catch (e) { setError(errMsg(e)); }
  };

  const remove = async (id: string) => {
    try { await services.deleteCategory(id); load(); }
    catch (e) { setError(errMsg(e)); }
  };

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Categories</h1>
      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}
      <div className="bg-white rounded-lg shadow p-4 mb-4 flex gap-2">
        <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Name"
               className="border rounded px-2 py-1.5 flex-1" />
        <input value={color} onChange={(e) => setColor(e.target.value)} placeholder="#color"
               className="border rounded px-2 py-1.5 w-32" />
        <button onClick={submit} className="bg-indigo-600 text-white rounded px-3 py-1.5 text-sm hover:bg-indigo-700">
          Create
        </button>
      </div>
      <ul className="bg-white rounded-lg shadow divide-y">
        {items.map((c) => (
          <li key={c.id} className="p-3 flex items-center justify-between text-sm">
            <span className="flex items-center gap-2">
              <span className="inline-block w-3 h-3 rounded-full" style={{ background: c.color ?? '#ccc' }} />
              {c.name}
            </span>
            <button onClick={() => remove(c.id)} className="text-red-600 hover:underline">Delete</button>
          </li>
        ))}
      </ul>
    </div>
  );
}
