// Forecast dashboard (S8 — FR07): line chart of the total balance in the base
// currency + MISSING_EXCHANGE_RATE warnings + confirm/skip SIMULATION of
// recurring occurrences. The simulation sends query params to the back-end and
// changes ONLY the displayed result (Domain 4.5 invariant 5) — nothing persists.
import { useEffect, useMemo, useState } from 'react';
import { LineChart, Line, XAxis, YAxis, Tooltip, ResponsiveContainer, CartesianGrid } from 'recharts';
import { useServices } from '../context/ServicesContext';
import { useAppStore } from '../store/useAppStore';
import { errMsg } from '../utils/error';
import type { Forecast, RecurringTemplate } from '../api/types';

export default function Dashboard() {
  const services = useServices();
  const simulations = useAppStore((s) => s.simulations);
  const toggleSimulation = useAppStore((s) => s.toggleSimulation);
  const setBaseCurrency = useAppStore((s) => s.setBaseCurrency);

  const [forecast, setForecast] = useState<Forecast | null>(null);
  const [templates, setTemplates] = useState<RecurringTemplate[]>([]);
  const [days, setDays] = useState(90);
  const [error, setError] = useState<string | null>(null);

  const fmt = (d: Date) => d.toISOString().slice(0, 10);

  useEffect(() => {
    services.getSettings().then((s) => setBaseCurrency(s.baseCurrency)).catch(() => undefined);
    services.listTemplates().then(setTemplates).catch(() => undefined);
  }, [services, setBaseCurrency]);

  useEffect(() => {
    // Horizon is FORWARD: [today, today + days] (Domain 4.5 / FR07)
    const start = new Date();
    const end = new Date();
    end.setDate(start.getDate() + days);
    const confirm = Object.entries(simulations)
      .filter(([, v]) => v === 'confirm').map(([k]) => k);
    const skip = Object.entries(simulations)
      .filter(([, v]) => v === 'skip').map(([k]) => k);
    services.forecast(fmt(start), fmt(end), confirm, skip)
      .then(setForecast)
      .catch((e) => setError(errMsg(e)));
  }, [services, days, simulations]);

  const chartData = useMemo(
    () => (forecast?.points ?? []).map((p) => ({ date: p.date, total: Number(p.totalBalance) })),
    [forecast],
  );

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Forecast dashboard</h1>
      <div className="flex items-center gap-4 mb-4 text-sm">
        <label>
          Horizon:{' '}
          <select value={days} onChange={(e) => setDays(Number(e.target.value))}
                  className="border rounded px-2 py-1">
            <option value={30}>30 days</option>
            <option value={90}>90 days</option>
            <option value={365}>1 year</option>
          </select>
        </label>
        <span>
          Base currency: <strong>{forecast?.baseCurrency ?? '…'}</strong>
        </span>
      </div>

      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}

      {forecast?.warnings?.map((w) => (
        <p key={w.currency} className="text-amber-700 text-sm mb-1">
          ⚠ Currency {w.currency} without a defined conversion rate — 1:1 fallback applied.
        </p>
      ))}

      <div className="bg-white rounded-lg shadow p-4 mb-6">
        <ResponsiveContainer width="100%" height={320}>
          <LineChart data={chartData} margin={{ top: 5, right: 20, bottom: 5, left: 20 }}>
            <CartesianGrid strokeDasharray="3 3" />
            <XAxis dataKey="date" tick={{ fontSize: 11 }} minTickGap={40} />
            <YAxis tick={{ fontSize: 11 }} />
            <Tooltip />
            <Line type="monotone" dataKey="total" stroke="#4f46e5" dot={false} strokeWidth={2} />
          </LineChart>
        </ResponsiveContainer>
      </div>

      <h2 className="text-lg font-semibold mb-2">Confirm/skip simulation</h2>
      <p className="text-sm text-gray-600 mb-3">
        Toggle occurrences — the curve above changes instantly; <strong>nothing is persisted</strong>.
      </p>
      <div className="grid md:grid-cols-2 gap-3">
        {templates.map((t) => (
          <OccurrenceCard key={t.id} template={t} start={fmt(new Date())}
                          end={fmt(new Date(Date.now() + days * 86400000))}
                          simulations={simulations} onToggle={toggleSimulation} />
        ))}
        {templates.length === 0 && <p className="text-sm text-gray-500">No recurring templates yet.</p>}
      </div>
    </div>
  );
}

function OccurrenceCard({ template, start, end, simulations, onToggle }: {
  template: RecurringTemplate;
  start: string;
  end: string;
  simulations: Record<string, 'confirm' | 'skip'>;
  onToggle: (key: string) => void;
}) {
  const services = useServices();
  const [occurrences, setOccurrences] = useState<string[]>([]);

  useEffect(() => {
    services.templateOccurrences(template.id, start, end)
      .then((r) => setOccurrences(r.occurrences))
      .catch(() => setOccurrences([]));
  }, [services, template.id, start, end]);

  const future = occurrences.filter((d) => d >= new Date().toISOString().slice(0, 10));

  return (
    <div className="bg-white rounded-lg shadow p-4">
      <div className="flex justify-between">
        <span className="font-medium">{template.type} · {template.value} {template.currency ?? ''}</span>
        <span className="text-xs text-gray-500">{template.interval}{template.autoConfirm ? ' · auto' : ''}</span>
      </div>
      {future.length === 0 ? (
        <p className="text-xs text-gray-400 mt-2">No upcoming occurrences in this window.</p>
      ) : (
        <div className="flex flex-wrap gap-1.5 mt-2">
          {future.slice(0, 12).map((d) => {
            const key = `${template.id}:${d}`;
            const active = simulations[key];
            return (
              <button
                key={key}
                onClick={() => onToggle(key)}
                className={`px-2 py-0.5 rounded text-xs border ${
                  active === 'confirm'
                    ? 'bg-green-100 border-green-400 text-green-800'
                    : active === 'skip'
                      ? 'bg-red-100 border-red-400 text-red-800 line-through'
                      : 'bg-gray-50 border-gray-300 text-gray-700 hover:bg-gray-100'
                }`}
                title={active === 'confirm' ? 'Simulate confirm (tap to undo)' : 'Simulate skip'}
              >
                {d}
              </button>
            );
          })}
          {future.length > 12 && <span className="text-xs text-gray-400 self-center">+{future.length - 12} more</span>}
        </div>
      )}
    </div>
  );
}
