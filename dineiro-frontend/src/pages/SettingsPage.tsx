// Settings (S8 — Domain 4.4, ADR-015): the base currency is a PERSISTENT
// back-end configuration; switching recalculates all rates and is refused (400)
// when the new base has no defined rate. The base currency's own rate is always
// 1 (fixed, not editable, not deletable — ADR-015); non-base rates can be saved
// and deleted here.
import { useEffect, useState } from 'react';
import { useServices } from '../context/ServicesContext';
import { errMsg } from '../utils/error';
import { useAppStore } from '../store/useAppStore';
import type { Currency, Settings } from '../api/types';

export default function SettingsPage() {
  const services = useServices();
  const setBaseCurrency = useAppStore((s) => s.setBaseCurrency);
  const [settings, setSettings] = useState<Settings | null>(null);
  const [currencies, setCurrencies] = useState<Currency[]>([]);
  const [newBase, setNewBase] = useState('');
  const [rateInput, setRateInput] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);

  const load = () => {
    services.getSettings().then((s) => { setSettings(s); setBaseCurrency(s.baseCurrency); setNewBase(s.baseCurrency); })
      .catch(() => undefined);
    services.listCurrencies().then(setCurrencies).catch(() => undefined);
  };
  useEffect(() => { load(); }, [services, setBaseCurrency]);

  const switchBase = async () => {
    setError(null); setOk(null);
    try {
      const s = await services.setBaseCurrency(newBase);
      setSettings(s); setBaseCurrency(s.baseCurrency);
      setOk(`Base currency switched to ${s.baseCurrency}; all rates recalculated.`);
      load();
    } catch (e) { setError(errMsg(e)); }
  };

  const setRate = async (code: string) => {
    setError(null); setOk(null);
    try {
      await services.setCurrencyRate(code, rateInput[code] ?? '');
      setOk(`Rate for ${code} saved.`);
      load();
    } catch (e) { setError(errMsg(e)); }
  };

  const deleteRate = async (code: string) => {
    setError(null); setOk(null);
    try {
      await services.deleteCurrencyRate(code);
      setOk(`Rate for ${code} deleted — 1:1 fallback/alert return until redefined.`);
      load();
    } catch (e) { setError(errMsg(e)); }
  };

  const base = settings?.baseCurrency;

  return (
    <div>
      <h1 className="text-2xl font-bold mb-4">Settings</h1>
      {error && <p className="text-red-600 text-sm mb-2">{error}</p>}
      {ok && <p className="text-green-700 text-sm mb-2">{ok}</p>}

      <div className="bg-white rounded-lg shadow p-4 mb-6">
        <h2 className="font-semibold mb-3">Base currency</h2>
        <p className="text-sm text-gray-600 mb-3">
          Current base: <strong>{base ?? '…'}</strong>. Switching recalculates every
          exchange rate; the new base must have a defined rate. The base currency&apos;s own
          rate is always <strong>1</strong> (ADR-015).
        </p>
        <div className="flex gap-2">
          <input value={newBase} onChange={(e) => setNewBase(e.target.value.toUpperCase())}
                 className="border rounded px-2 py-1.5 w-32" />
          <button onClick={switchBase} className="bg-indigo-600 text-white rounded px-3 py-1.5 text-sm hover:bg-indigo-700">
            Switch base
          </button>
        </div>
      </div>

      <div className="bg-white rounded-lg shadow p-4">
        <h2 className="font-semibold mb-3">Exchange rates (relative to base)</h2>
        <table className="w-full text-sm">
          <thead><tr className="text-left border-b"><th className="py-2">Currency</th><th>Rate</th><th></th></tr></thead>
          <tbody>
            {currencies.map((c) => {
              const isBase = c.code === base;
              return (
                <tr key={c.code} className="border-b last:border-0">
                  <td className="py-2">
                    {c.code}
                    {isBase && <span className="text-xs text-gray-400 ml-1">(base — rate fixed at 1)</span>}
                  </td>
                  <td>
                    {isBase ? (
                      <span className="text-gray-700">1</span>
                    ) : (
                      <input
                        value={rateInput[c.code] ?? c.exchangeRateToBase ?? ''}
                        placeholder="undefined rate — 1:1 fallback in forecast"
                        onChange={(e) => setRateInput((r) => ({ ...r, [c.code]: e.target.value }))}
                        className="border rounded px-2 py-1 w-48"
                      />
                    )}
                  </td>
                  <td className="text-right">
                    {!isBase && (
                      <>
                        <button onClick={() => setRate(c.code)}
                                className="text-indigo-600 hover:underline text-sm mr-3">Save rate</button>
                        <button onClick={() => deleteRate(c.code)}
                                className="text-red-600 hover:underline text-sm">Delete rate</button>
                      </>
                    )}
                  </td>
                </tr>
              );
            })}
            {currencies.length === 0 && <tr><td className="py-2 text-gray-400">No currencies yet (created on first use).</td></tr>}
          </tbody>
        </table>
      </div>
    </div>
  );
}
