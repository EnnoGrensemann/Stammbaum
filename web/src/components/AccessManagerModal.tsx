import React, { useState } from 'react';
import { Trash2, UserPlus, X } from 'lucide-react';
import { FamilyMember, UserRole } from '../types';

interface AccessManagerModalProps {
  members: FamilyMember[];
  currentUserEmail: string;
  onClose: () => void;
  onUpsertMember: (email: string, role: UserRole) => Promise<void>;
  onRemoveMember: (email: string) => Promise<void>;
}

export const AccessManagerModal: React.FC<AccessManagerModalProps> = ({
  members,
  currentUserEmail,
  onClose,
  onUpsertMember,
  onRemoveMember,
}) => {
  const [email, setEmail] = useState('');
  const [role, setRole] = useState<UserRole>('viewer');
  const [busy, setBusy] = useState(false);

  const handleAdd = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = email.trim().toLowerCase();
    if (!cleaned) return;
    setBusy(true);
    try {
      await onUpsertMember(cleaned, role);
      setEmail('');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 12 }}>
          <h2 style={{ margin: 0, fontSize: 19 }}>Familien-Freigaben</h2>
          <button className="icon-btn" onClick={onClose}>
            <X size={20} />
          </button>
        </div>

        <p style={{ fontSize: 13, color: 'var(--text-muted)', marginTop: 0 }}>
          Lege fest, welche Google-Konten den Stammbaum im Browser oder in der App ansehen („Leser“) oder bearbeiten („Bearbeiter“) dürfen.
        </p>

        <form onSubmit={handleAdd} style={{ display: 'flex', gap: 8, marginBottom: 16 }}>
          <input
            type="email"
            placeholder="E-Mail-Adresse…"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required
            style={{
              flex: 1,
              padding: '10px 12px',
              borderRadius: 12,
              border: '1px solid var(--outline-variant)',
              background: 'var(--surface-high)',
              color: 'var(--text)',
            }}
          />
          <select
            value={role}
            onChange={(e) => setRole(e.target.value as UserRole)}
            style={{
              padding: '10px 10px',
              borderRadius: 12,
              border: '1px solid var(--outline-variant)',
              background: 'var(--surface-high)',
              color: 'var(--text)',
            }}
          >
            <option value="viewer">Leser</option>
            <option value="editor">Bearbeiter</option>
            <option value="admin">Admin</option>
          </select>
          <button type="submit" className="btn primary" disabled={busy}>
            <UserPlus size={16} />
          </button>
        </form>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {members.map((m) => (
            <div
              key={m.email}
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '10px 12px',
                borderRadius: 14,
                background: 'var(--surface-high)',
              }}
            >
              <div style={{ minWidth: 0, flex: 1 }}>
                <div style={{ fontWeight: 600, fontSize: 14, overflow: 'hidden', textOverflow: 'ellipsis' }}>{m.email}</div>
                <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                  {m.role === 'admin' ? 'Administrator' : m.role === 'editor' ? 'Bearbeiter' : 'Leser'}
                </div>
              </div>
              {m.email !== currentUserEmail.toLowerCase() && (
                <button className="icon-btn danger" onClick={() => onRemoveMember(m.email)}>
                  <Trash2 size={16} />
                </button>
              )}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
