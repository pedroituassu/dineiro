// Recurring templates (S8 — FR05): CRUD + scoped deletion (occurrence /
// series-from / all — Domain 4.9.4). The template form exposes the SAME
// source/destination structure as the transaction form (ADR-004): INCOME →
// destination wallet required + source (counterparty | free text); EXPENSE →
// source wallet required + destination (counterparty | free text); TRANSFER →
// both internal wallets, distinct. autoConfirm is IMPLIED (default true,
// ADR-013) — no checkbox, no manual confirm action (skip-only UX); the startup
// catch-up confirms due occurrences automatically. Duration flow (FR05.4):
// start date always asked, then X days/weeks/months/years (occurrenceCount) OR
// an exact end date OR infinite.
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import type { RecurringTemplate, RecurringTemplateRequest } from '../api/types';

type DurationMode = 'count' | 'end-date' | 'infinite';

export default function Templates() {
    const services = useServices();
    const [items, setItems] = useState<RecurringTemplate[]>([]);
    const [error, setError] = useState<string | null>(null);

    const [value, setValue] = useState('100.00');
    const [type, setType] = useState<RecurringTemplateRequest['type']>('EXPENSE');
    const [interval, setInterval] = useState<RecurringTemplateRequest['interval']>('MONTHLY');
    const [startDate, setStartDate] = useState(new Date().toISOString().slice(0, 10));
    const [durationMode, setDurationMode] = useState<DurationMode>('count');
    const [count, setCount] = useState(12);               // occurrenceCount ("12 months")
    const [endDate, setEndDate] = useState('');
    const [lastDay, setLastDay] = useState(false);
    const [formCurrency, setFormCurrency] = useState('');
    const [sourceWallet, setSourceWallet] = useState(''); // EXPENSE/TRANSFER
    const [destWallet, setDestWallet] = useState('');     // INCOME/TRANSFER
    const [formCounterparty, setFormCounterparty] = useState('');
    const [customText, setCustomText] = useState('');     // INCOME source / EXPENSE destination
    const [categoryId, setCategoryId] = useState('');
    const [accounts, setAccounts] = useState<{ id: string; name: string; currency: string }[]>([]);
    const [categories, setCategories] = useState<{ id: string; name: string }[]>([]);
    const [counterparties, setCounterparties] = useState<{ id: string; name: string }[]>([]);
    const [currencies, setCurrencies] = useState<string[]>([]);

    const load = () => {
        services.listTemplates().then(setItems).catch(() => undefined);
        services.listAccounts().then((p) => setAccounts(p.items)).catch(() => undefined);
        services.listCategories().then(setCategories).catch(() => undefined);
        services.listCounterparties().then(setCounterparties).catch(() => undefined);
        services.listCurrencies().then((cs) => setCurrencies(cs.map((c) => c.code))).catch(() => undefined);
    };
    useEffect(() => { load(); }, [services]);

    const isIncome = type === 'INCOME';
    const isTransfer = type === 'TRANSFER';

    const validate = (): string | null => {
        const amount = Number(value);
        if (!Number.isFinite(amount) || amount <= 0) return 'Value must be a positive number.';
        if (isIncome && !destWallet) return 'Income requires a destination wallet.';
        if (!isIncome && !sourceWallet) return 'This template requires a source wallet.';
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
        if (durationMode === 'count' && (!Number.isInteger(count) || count <= 0)) {
            return 'Duration (count) must be a positive integer.';
        }
        if (durationMode === 'end-date' && !endDate) return 'End date is required in end-date mode.';
        if (durationMode === 'end-date' && endDate < startDate) return 'End date must not be before the start date.';
        if (!categoryId) return 'Category is required.';
        return null;
    };

    const submit = async () => {
        setError(null);
        const problem = validate();
        if (problem) { setError(problem); return; }
        try {
            const body: RecurringTemplateRequest = {
                value, type, interval, startDate,
                occurrenceCount: durationMode === 'count' ? count : undefined,
                endDate: durationMode === 'end-date' ? endDate : undefined,
                lastDayOfMonth: lastDay,
                currency: formCurrency || undefined,
                // autoConfirm is omitted → defaults TRUE (ADR-013: implied automatic confirmation)
                categoryId,
                sourceAccountId: isIncome ? undefined : (sourceWallet || undefined),
                destinationAccountId: isIncome || isTransfer ? (destWallet || undefined) : undefined,
                counterpartyId: formCounterparty || undefined,
                sourceCustom: isIncome ? (customText || undefined) : undefined,
                destinationCustom: !isIncome && !isTransfer ? (customText || undefined) : undefined,
            };
            await services.createTemplate(body);
            setValue('100.00'); setSourceWallet(''); setDestWallet(''); setCustomText('');
            setFormCounterparty(''); setCategoryId(''); setFormCurrency('');
            load();
        } catch (e) { setError(errMsg(e)); }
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
                <p className="text-xs text-gray-500 mb-3">
                    Automatic confirmation is implied (ADR-013) — due occurrences are confirmed on startup; you only skip the ones you don&apos;t want.
                </p>
                <div className="grid md:grid-cols-8 gap-2 text-sm items-end">
                    <label className="flex flex-col gap-1">
                        <span className="text-xs text-gray-500">Type</span>
                        <select value={type} onChange={(e) => setType(e.target.value as RecurringTemplateRequest['type'])}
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
                        <span className="text-xs text-gray-500">Start date</span>
                        <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} className="border rounded px-2 py-1.5" />
                    </label>
                    <label className="flex flex-col gap-1">
                        <span className="text-xs text-gray-500">Interval</span>
                        <select value={interval} onChange={(e) => setInterval(e.target.value as RecurringTemplateRequest['interval'])}
                            className="border rounded px-2 py-1.5">
                            <option value="DAILY">Daily</option><option value="WEEKLY">Weekly</option>
                            <option value="MONTHLY">Monthly</option><option value="YEARLY">Yearly</option>
                        </select>
                    </label>
                    <label className="flex flex-col gap-1">
                        <span className="text-xs text-gray-500">Duration</span>
                        <select value={durationMode} onChange={(e) => setDurationMode(e.target.value as DurationMode)}
                            className="border rounded px-2 py-1.5">
                            <option value="count">X {interval.toLowerCase()}s</option>
                            <option value="end-date">Until end date</option>
                            <option value="infinite">Infinite</option>
                        </select>
                    </label>
                    {durationMode === 'count' && (
                        <label className="flex flex-col gap-1">
                            <span className="text-xs text-gray-500">How many</span>
                            <input type="number" min={1} value={count} onChange={(e) => setCount(Number(e.target.value))}
                                className="border rounded px-2 py-1.5" />
                        </label>
                    )}
                    {durationMode === 'end-date' && (
                        <label className="flex flex-col gap-1">
                            <span className="text-xs text-gray-500">End date (exclusive)</span>
                            <input type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} className="border rounded px-2 py-1.5" />
                        </label>
                    )}
                    <label className="flex flex-col gap-1">
                        <span className="text-xs text-gray-500">Currency (optional)</span>
                        <select value={formCurrency} onChange={(e) => setFormCurrency(e.target.value)} className="border rounded px-2 py-1.5">
                            <option value="">inherit wallet</option>
                            {[...new Set(accounts.map((a) => a.currency).concat(currencies))].sort().map((c) => <option key={c} value={c}>{c}</option>)}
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
                        <span className="text-xs text-gray-500">Category</span>
                        <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)} className="border rounded px-2 py-1.5">
                            <option value="">— category —</option>
                            {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                        </select>
                    </label>
                    <label className="flex items-center gap-1 text-xs"><input type="checkbox" checked={lastDay}
                        onChange={(e) => setLastDay(e.target.checked)} /> last day of month</label>
                    <button onClick={submit} className="bg-indigo-600 text-white rounded px-3 py-1.5 hover:bg-indigo-700">Create</button>
                </div>
            </div>

            <ul className="bg-white rounded-lg shadow divide-y">
                {items.map((t) => (
                    <li key={t.id} className="p-3 flex items-center justify-between text-sm">
                        <span>
                            {t.type} · {t.value} ·
                            {t.type == "INCOME" ? ` ${t.sourceCustom} · ` : ``}
                            {t.type == "EXPENSE" ? ` ${t.destinationCustom} · ` : ``}
                            {t.type == "TRANSFER" ?
                                ` ${accounts.find((a) => a.id === t.destinationAccountId)?.name} ·` +
                                ` ${accounts.find((a) => a.id === t.sourceAccountId)?.name} · ` : ``}
                            {t.interval}
                            {t.occurrenceCount != null ? ` · ${t.occurrenceCount}×` : t.endDate ? ` · until ${t.endDate}` : ' · infinite'}
                            <span className="text-gray-400 ml-2">start {t.startDate}</span>
                        </span>
                        <span className="space-x-3">
                            <button onClick={async () => {
                                const page = await services.list({ templateId: t.id, size: 1 });
                                setAffected(page.totalItems); // Domain 4.9: inform affected records
                                setScopeTarget(t); setScope('occurrence');
                            }}
                                className="text-red-600 hover:underline">Skip/delete occurrence…</button>
                        </span>
                    </li>
                ))}
                {items.length === 0 && <li className="p-3 text-gray-400">No templates yet.</li>}
            </ul>

            {scopeTarget && (
                <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
                    <div className="bg-white rounded-lg shadow-xl p-6 w-full max-w-md">
                        <h3 className="text-lg font-semibold mb-2">Skip/delete occurrences (Domain 4.9.4)</h3>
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
