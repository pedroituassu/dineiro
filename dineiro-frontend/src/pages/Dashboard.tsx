// Forecast dashboard (S8 — FR07): line chart of the total balance in the base
// currency + ONE LINE PER WALLET (colored with ACCOUNT.color — FR01/FR07.4,
// ADR-014) + selectable start/end dates (defaults today / today+X — FR07.2/7.3)
// + current balance per wallet and combined (FR07.5) + skip-only simulation of
// recurring occurrences (ADR-013: auto-confirm is implied). The simulation
// sends query params to the back-end and changes ONLY the displayed result
// (Domain 4.5 invariant 5) — nothing persists.
import { useEffect, useMemo, useState } from 'react';
import { LineChart, Line, XAxis, YAxis, Tooltip, ResponsiveContainer, CartesianGrid, Legend } from 'recharts';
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
    const [startDate, setStartDate] = useState(new Date().toISOString().slice(0, 10));
    const [days, setDays] = useState(90);
    const [error, setError] = useState<string | null>(null);

    const fmt = (d: Date) => d.toISOString().slice(0, 10);
    const endDate = useMemo(() => {
        const end = new Date(startDate + 'T00:00:00');
        end.setDate(end.getDate() + days);
        return fmt(end);
    }, [startDate, days]);

    useEffect(() => {
        services.getSettings().then((s) => setBaseCurrency(s.baseCurrency)).catch(() => undefined);
        services.listTemplates().then(setTemplates).catch(() => undefined);
    }, [services, setBaseCurrency]);

    useEffect(() => {
        // FR07.2/7.3: selectable window — default [today, today + days].
        // Skip-only simulation (ADR-013): only skips are sent; nothing is confirmed manually.
        const skip = Object.entries(simulations)
            .filter(([, v]) => v === 'skip').map(([k]) => k);
        services.forecast(startDate, endDate, [], skip)
            .then(setForecast)
            .catch((e) => setError(errMsg(e)));
    }, [services, startDate, endDate, simulations]);

    // combined line (points[].totalBalance) + one line per wallet (series, ADR-014)
    const chartData = useMemo(() => {
        const points = forecast?.points ?? [];
        const series = forecast?.series ?? [];
        return points.map((p, i) => {
            const row: Record<string, string | number> = { date: p.date, total: Number(p.totalBalance).toFixed(2) };
            for (const s of series) {
                row[s.accountId] = Number(s.points[i]?.balance ?? 0);
            }
            return row;
        });
    }, [forecast]);

    const seriesMeta = useMemo(
        () => (forecast?.series ?? []).map((s) => ({
            accountId: s.accountId,
            name: s.name,
            color: s.color || '#94a3b8',
        })),
        [forecast],
    );

    // FR07.5: current balance per wallet + combined, as of the start date (backend-computed)
    const balancesAtStart = useMemo(() => {
        if (!forecast) return null;
        const combined = forecast.points[0]?.totalBalance;
        const rows = (forecast.series ?? []).map((s) => ({
            name: s.name,
            color: s.color || '#94a3b8',
            balance: s.points[0]?.balance ?? '0',
            currency: s.currency,
        }));
        return { combined, rows };
    }, [forecast]);

    return (
        <div>
            <h1 className="text-2xl font-bold mb-4">Forecast dashboard</h1>
            <div className="flex items-end gap-4 mb-4 text-sm">
                <label className="flex flex-col gap-1">
                    <span className="text-xs text-gray-500">Start date (default today)</span>
                    <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)}
                        className="border rounded px-2 py-1" />
                </label>
                <label className="flex flex-col gap-1">
                    <span className="text-xs text-gray-500">End date</span>
                    <input type="date" value={endDate} onChange={(e) => {
                        const diff = Math.round((new Date(e.target.value).getTime() - new Date(startDate).getTime()) / 86400000);
                        setDays(Math.max(0, diff));
                    }} className="border rounded px-2 py-1" />
                </label>
                <label className="flex flex-col gap-1">
                    <span className="text-xs text-gray-500">Horizon</span>
                    <select value={days} onChange={(e) => setDays(Number(e.target.value))}
                        className="border rounded px-2 py-1">
                        <option value={30}>+30 days</option>
                        <option value={90}>+90 days</option>
                        <option value={365}>+1 year</option>
                    </select>
                </label>
                <span className="pb-1">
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
                        <Legend />
                        {/* combined line (FR07.4) */}
                        <Line type="monotone" dataKey="total" name="Total" stroke="#4f46e5" dot={false} strokeWidth={2.5} />
                        {/* one line per wallet, colored with ACCOUNT.color (FR01/FR07.1/FR07.4) */}
                        {seriesMeta.map((s) => (
                            <Line key={s.accountId} type="monotone" dataKey={s.accountId} name={s.name}
                                stroke={s.color} dot={false} strokeWidth={1.5} />
                        ))}
                    </LineChart>
                </ResponsiveContainer>
            </div>

            {balancesAtStart && (
                <div className="bg-white rounded-lg shadow p-4 mb-6 text-sm">
                    <h2 className="font-semibold mb-2">Current balances (as of {forecast?.startDate})</h2>
                    <ul className="space-y-1">
                        {balancesAtStart.rows.map((r) => (
                            <li key={r.name} className="flex justify-between">
                                <span className="flex items-center gap-2">
                                    <span className="inline-block w-3 h-3 rounded-full" style={{ backgroundColor: r.color }} />
                                    {r.name}
                                </span>
                                <span>{r.balance} {r.currency}</span>
                            </li>
                        ))}
                        <li className="flex justify-between font-semibold border-t pt-1 mt-1">
                            <span>Total (consolidated)</span>
                            <span>{Number(balancesAtStart.combined).toFixed(2)} {forecast?.baseCurrency}</span>
                        </li>
                    </ul>
                </div>
            )}

            <h2 className="text-lg font-semibold mb-2">Skip simulation (auto-confirm is implied)</h2>
            <p className="text-sm text-gray-600 mb-3">
                Click an occurrence to simulate SKIPPING it — the curve above changes instantly;
                <strong> nothing is persisted</strong>. Occurrences are confirmed automatically on startup
                (ADR-013), so there is nothing to confirm manually.
            </p>
            <div className="grid md:grid-cols-2 gap-3">
                {templates.map((t) => (
                    <OccurrenceCard key={t.id} template={t} start={startDate}
                        end={endDate}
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
    simulations: Record<string, 'skip'>;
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
                <span className="text-xs text-gray-500">
                    {template.interval}
                    {template.occurrenceCount != null ? ` · ${template.occurrenceCount}×` : template.endDate ? ` · until ${template.endDate}` : ''}
                </span>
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
                                className={`px-2 py-0.5 rounded text-xs border ${active === 'skip'
                                    ? 'bg-red-100 border-red-400 text-red-800 line-through'
                                    : 'bg-gray-50 border-gray-300 text-gray-700 hover:bg-gray-100'
                                    }`}
                                title={active === 'skip' ? 'Simulate skip (tap to undo)' : 'Simulate skip'}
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
