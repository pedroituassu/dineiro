// Shared deletion dialog (S8 — Domain 4.9.5): the user ALWAYS chooses the
// logical/physical mode (or occurrence scope) explicitly — never silent deletion.
import { useState } from 'react';

export type DeleteChoice = 'logical' | 'physical';

interface Props {
  title: string;
  affected: number; // affected-record count shown before confirming (Domain 4.9)
  onConfirm: (choice: DeleteChoice) => Promise<void>;
  onClose: () => void;
}

export default function DeletionDialog({ title, affected, onConfirm, onClose }: Props) {
  const [choice, setChoice] = useState<DeleteChoice>('logical');
  const [busy, setBusy] = useState(false);

  return (
    <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
      <div className="bg-white rounded-lg shadow-xl p-6 w-full max-w-md">
        <h3 className="text-lg font-semibold mb-2">{title}</h3>
        <p className="text-sm text-gray-600 mb-4">
          This entity has <span className="font-semibold">{affected}</span> affected
          record(s). Choose how to delete it:
        </p>
        <label className="block mb-2 text-sm">
          <input type="radio" checked={choice === 'logical'} onChange={() => setChoice('logical')} className="mr-2" />
          <strong>Logical</strong> — disappears from lists/charts/forecast; data and history are kept.
        </label>
        <label className="block mb-4 text-sm">
          <input type="radio" checked={choice === 'physical'} onChange={() => setChoice('physical')} className="mr-2" />
          <strong>Physical</strong> — truly removes the entity and its related records (balances recalculated).
        </label>
        <div className="flex justify-end gap-2">
          <button onClick={onClose} className="px-3 py-1.5 rounded text-sm bg-gray-200 hover:bg-gray-300">
            Cancel
          </button>
          <button
            disabled={busy}
            onClick={async () => { setBusy(true); await onConfirm(choice); onClose(); }}
            className="px-3 py-1.5 rounded text-sm bg-red-600 text-white hover:bg-red-700 disabled:opacity-50"
          >
            {busy ? 'Deleting…' : 'Delete'}
          </button>
        </div>
      </div>
    </div>
  );
}
