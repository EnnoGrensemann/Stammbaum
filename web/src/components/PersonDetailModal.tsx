import React, { useMemo, useState } from 'react';
import { X, Edit2, Trash2, Crosshair, GitCommitHorizontal } from 'lucide-react';
import { resolveRelationsForPerson } from '../layout/relationshipResolver';
import { displayLifeSpan, fullNameOf, Person, Relationship, RelationshipType } from '../types';

interface PersonDetailModalProps {
  person: Person;
  persons: Person[];
  relationships: Relationship[];
  portrait?: string;
  canEdit: boolean;
  onClose: () => void;
  onEdit: (person: Person) => void;
  onDelete: (person: Person) => void;
  onSelectPerson: (personId: string) => void;
  onDeleteRelationship: (relId: string) => void;
  onFocusInMindmap: (personId: string) => void;
  onStartPathFrom: (personId: string) => void;
  onLinkMultiple: (
    targetIds: string[],
    type: RelationshipType,
    subType?: string,
    asParentOfExisting?: boolean
  ) => Promise<void>;
}

type QuickLinkMode = {
  title: string;
  type: RelationshipType;
  subType?: string;
  asParentOfExisting?: boolean;
};

const QUICK_MODES: QuickLinkMode[] = [
  { title: '+ Elternteil', type: 'PARENT_CHILD', asParentOfExisting: false },
  { title: '+ Kind', type: 'PARENT_CHILD', asParentOfExisting: true },
  { title: '+ Partner/in', type: 'PARTNERSHIP', subType: 'MARRIED' },
  { title: '+ Geschwister', type: 'EXTENDED', subType: 'SIBLING' },
  { title: '+ Cousin/e', type: 'EXTENDED', subType: 'COUSIN' },
];

export const PersonDetailModal: React.FC<PersonDetailModalProps> = ({
  person,
  persons,
  relationships,
  portrait,
  canEdit,
  onClose,
  onEdit,
  onDelete,
  onSelectPerson,
  onDeleteRelationship,
  onFocusInMindmap,
  onStartPathFrom,
  onLinkMultiple,
}) => {
  const relations = resolveRelationsForPerson(person.id, persons, relationships);
  const life = displayLifeSpan(person);

  const [linkMode, setLinkMode] = useState<QuickLinkMode | null>(null);
  const [linkQuery, setLinkQuery] = useState('');
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [savingLinks, setSavingLinks] = useState(false);

  const candidates = useMemo(() => {
    const q = linkQuery.trim().toLowerCase();
    return persons
      .filter((p) => p.id !== person.id)
      .filter(
        (p) =>
          !q ||
          fullNameOf(p).toLowerCase().includes(q) ||
          (p.birthName ?? '').toLowerCase().includes(q)
      );
  }, [persons, person.id, linkQuery]);

  const toggleId = (id: string) => {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const handleConfirmLinks = async () => {
    if (!linkMode || selectedIds.size === 0) return;
    setSavingLinks(true);
    try {
      await onLinkMultiple(
        Array.from(selectedIds),
        linkMode.type,
        linkMode.subType,
        linkMode.asParentOfExisting
      );
      setLinkMode(null);
      setSelectedIds(new Set());
      setLinkQuery('');
    } finally {
      setSavingLinks(false);
    }
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
          <div
            style={{
              width: 60,
              height: 60,
              borderRadius: '50%',
              background: 'var(--primary-container)',
              color: 'var(--on-primary-container)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              fontWeight: 700,
              fontSize: 22,
              overflow: 'hidden',
              flexShrink: 0,
            }}
          >
            {portrait ? (
              <img src={portrait} alt={fullNameOf(person)} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
            ) : (
              `${person.firstName[0] ?? ''}${person.lastName[0] ?? ''}`.toUpperCase()
            )}
          </div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <h2 style={{ margin: 0, fontSize: 20 }}>{fullNameOf(person)}</h2>
            {person.birthName && (
              <div style={{ fontSize: 13, color: 'var(--text-muted)' }}>geb. {person.birthName}</div>
            )}
            {life && <div style={{ fontSize: 13, color: 'var(--text-muted)', marginTop: 2 }}>{life}</div>}
          </div>
          {canEdit && (
            <>
              <button className="icon-btn" title="Bearbeiten" onClick={() => onEdit(person)}>
                <Edit2 size={18} />
              </button>
              <button className="icon-btn" title="Löschen" onClick={() => onDelete(person)} style={{ color: 'var(--error)' }}>
                <Trash2 size={18} />
              </button>
            </>
          )}
          <button className="icon-btn" onClick={onClose}>
            <X size={20} />
          </button>
        </div>

        {person.notes && (
          <p style={{ marginTop: 14, fontSize: 14, color: 'var(--text-muted)', whiteSpace: 'pre-wrap' }}>
            {person.notes}
          </p>
        )}

        <div style={{ display: 'flex', gap: 8, marginTop: 16 }}>
          <button className="btn" style={{ flex: 1 }} onClick={() => onFocusInMindmap(person.id)}>
            <Crosshair size={16} /> Mindmap-Fokus
          </button>
          <button className="btn" style={{ flex: 1 }} onClick={() => onStartPathFrom(person.id)}>
            <GitCommitHorizontal size={16} /> Weg zu…
          </button>
        </div>

        {canEdit && (
          <div style={{ marginTop: 16 }}>
            <div style={{ fontSize: 13, fontWeight: 600, color: 'var(--primary)', marginBottom: 8 }}>
              Schnell verknüpfen (mehrere auswählbar)
            </div>
            <div className="chip-row">
              {QUICK_MODES.map((m) => (
                <button
                  key={m.title}
                  className={`chip ${linkMode?.title === m.title ? 'active' : ''}`}
                  onClick={() => {
                    if (linkMode?.title === m.title) {
                      setLinkMode(null);
                    } else {
                      setLinkMode(m);
                      setSelectedIds(new Set());
                      setLinkQuery('');
                    }
                  }}
                >
                  {m.title}
                </button>
              ))}
            </div>

            {linkMode && (
              <div
                style={{
                  marginTop: 12,
                  padding: 12,
                  borderRadius: 16,
                  background: 'var(--surface-high)',
                  border: '1px solid var(--outline-variant)',
                }}
              >
                <input
                  placeholder="Vorhandene Personen suchen…"
                  value={linkQuery}
                  onChange={(e) => setLinkQuery(e.target.value)}
                  style={{
                    width: '100%',
                    padding: '8px 12px',
                    borderRadius: 10,
                    border: '1px solid var(--outline-variant)',
                    background: 'var(--surface)',
                    color: 'var(--text)',
                    marginBottom: 8,
                  }}
                />
                <div style={{ maxHeight: 200, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 6 }}>
                  {candidates.map((c) => {
                    const checked = selectedIds.has(c.id);
                    return (
                      <label
                        key={c.id}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'space-between',
                          padding: '8px 10px',
                          borderRadius: 10,
                          background: checked ? 'var(--primary-container)' : 'var(--surface)',
                          color: checked ? 'var(--on-primary-container)' : 'var(--text)',
                          cursor: 'pointer',
                          fontSize: 14,
                          fontWeight: 500,
                        }}
                      >
                        <span>{fullNameOf(c)}</span>
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() => toggleId(c.id)}
                          style={{ width: 18, height: 18 }}
                        />
                      </label>
                    );
                  })}
                </div>
                <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
                  <button className="btn" onClick={() => setLinkMode(null)}>
                    Abbrechen
                  </button>
                  <button
                    className="btn primary"
                    disabled={selectedIds.size === 0 || savingLinks}
                    onClick={handleConfirmLinks}
                  >
                    {savingLinks
                      ? 'Speichern…'
                      : selectedIds.size === 0
                      ? 'Personen anhaken'
                      : `${selectedIds.size} ${selectedIds.size === 1 ? 'Person' : 'Personen'} verknüpfen`}
                  </button>
                </div>
              </div>
            )}
          </div>
        )}

        <h3 style={{ marginTop: 20, marginBottom: 8, fontSize: 14, color: 'var(--primary)' }}>
          Beziehungen ({relations.length})
        </h3>
        {relations.length === 0 ? (
          <div style={{ fontSize: 13, color: 'var(--text-muted)' }}>Noch keine Beziehungen hinterlegt.</div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            {relations.map((r, i) => (
              <div
                key={`${r.person.id}-${i}`}
                onClick={() => onSelectPerson(r.person.id)}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  padding: '10px 12px',
                  borderRadius: 14,
                  background: 'var(--surface-high)',
                  cursor: 'pointer',
                }}
              >
                <div>
                  <div style={{ fontWeight: 600, fontSize: 14 }}>{fullNameOf(r.person)}</div>
                  <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                    {r.label}
                    {r.isDerived ? ' (abgeleitet)' : ''}
                  </div>
                </div>
                {canEdit && r.relationship && (
                  <button
                    className="icon-btn"
                    title="Verknüpfung entfernen"
                    onClick={(e) => {
                      e.stopPropagation();
                      onDeleteRelationship(r.relationship!.id);
                    }}
                    style={{ color: 'var(--error)' }}
                  >
                    <Trash2 size={15} />
                  </button>
                )}
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};
