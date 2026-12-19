import React from 'react';
import { X, Edit2, Trash2, Crosshair, GitCommitHorizontal } from 'lucide-react';
import { resolveRelationsForPerson } from '../layout/relationshipResolver';
import { displayLifeSpan, fullNameOf, Person, Relationship } from '../types';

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
}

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
}) => {
  const relations = resolveRelationsForPerson(person.id, persons, relationships);
  const life = displayLifeSpan(person);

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
