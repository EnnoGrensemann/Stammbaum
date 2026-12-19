import React, { useState } from 'react';
import { X } from 'lucide-react';
import {
  formatFlexibleDate,
  fullNameOf,
  Gender,
  parseFlexibleDate,
  Person,
  Relationship,
  RelationshipType,
} from '../types';

interface PersonEditorModalProps {
  existing?: Person | null;
  allPersons: Person[];
  onClose: () => void;
  onSave: (
    person: Omit<Person, 'updatedAt'>,
    photoDataUrl?: string | null,
    newRelation?: { targetId: string; type: RelationshipType; subType?: string; asParentOfExisting?: boolean }
  ) => Promise<void>;
}

async function compressImageToDataUrl(file: File): Promise<string> {
  const img = await new Promise<HTMLImageElement>((resolve, reject) => {
    const el = new Image();
    el.onload = () => resolve(el);
    el.onerror = reject;
    el.src = URL.createObjectURL(file);
  });
  const size = 256;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;
  const minSide = Math.min(img.width, img.height);
  const sx = (img.width - minSide) / 2;
  const sy = (img.height - minSide) / 2;
  ctx.drawImage(img, sx, sy, minSide, minSide, 0, 0, size, size);
  URL.revokeObjectURL(img.src);
  return canvas.toDataURL('image/jpeg', 0.82);
}

export const PersonEditorModal: React.FC<PersonEditorModalProps> = ({
  existing,
  allPersons,
  onClose,
  onSave,
}) => {
  const [firstName, setFirstName] = useState(existing?.firstName ?? '');
  const [lastName, setLastName] = useState(existing?.lastName ?? '');
  const [birthName, setBirthName] = useState(existing?.birthName ?? '');
  const [gender, setGender] = useState<Gender>(existing?.gender ?? 'UNSPECIFIED');
  const [birthStr, setBirthStr] = useState(formatFlexibleDate(existing?.birthDate));
  const [deathStr, setDeathStr] = useState(formatFlexibleDate(existing?.deathDate));
  const [notes, setNotes] = useState(existing?.notes ?? '');
  const [photoDataUrl, setPhotoDataUrl] = useState<string | null | undefined>(undefined);
  const [relTargetId, setRelTargetId] = useState('');
  const [relMode, setRelMode] = useState<'NONE' | 'CHILD_OF' | 'PARENT_OF' | 'MARRIED' | 'PARTNERSHIP' | 'COUSIN' | 'CUSTOM'>('NONE');
  const [saving, setSaving] = useState(false);

  const handleFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const dataUrl = await compressImageToDataUrl(file);
    setPhotoDataUrl(dataUrl);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!firstName.trim()) return;
    setSaving(true);
    try {
      const id = existing?.id ?? crypto.randomUUID();
      let newRel: { targetId: string; type: RelationshipType; subType?: string; asParentOfExisting?: boolean } | undefined;
      if (relMode !== 'NONE' && relTargetId) {
        if (relMode === 'CHILD_OF') newRel = { targetId: relTargetId, type: 'PARENT_CHILD', asParentOfExisting: false };
        else if (relMode === 'PARENT_OF') newRel = { targetId: relTargetId, type: 'PARENT_CHILD', asParentOfExisting: true };
        else if (relMode === 'MARRIED') newRel = { targetId: relTargetId, type: 'PARTNERSHIP', subType: 'MARRIED' };
        else if (relMode === 'PARTNERSHIP') newRel = { targetId: relTargetId, type: 'PARTNERSHIP', subType: 'PARTNERSHIP' };
        else if (relMode === 'COUSIN') newRel = { targetId: relTargetId, type: 'EXTENDED', subType: 'COUSIN' };
        else newRel = { targetId: relTargetId, type: 'EXTENDED', subType: 'CUSTOM' };
      }

      await onSave(
        {
          id,
          firstName: firstName.trim(),
          lastName: lastName.trim(),
          birthName: birthName.trim() || null,
          gender,
          birthDate: parseFlexibleDate(birthStr),
          deathDate: parseFlexibleDate(deathStr),
          notes: notes.trim() || null,
          hasPhoto: photoDataUrl === null ? false : Boolean(photoDataUrl || existing?.hasPhoto),
        },
        photoDataUrl,
        newRel
      );
      onClose();
    } finally {
      setSaving(false);
    }
  };

  const otherPersons = allPersons.filter((p) => p.id !== existing?.id);

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form className="modal-card" onClick={(e) => e.stopPropagation()} onSubmit={handleSubmit}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 14 }}>
          <h2 style={{ margin: 0, fontSize: 19 }}>{existing ? 'Person bearbeiten' : 'Neue Person'}</h2>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={20} />
          </button>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
          <div className="field">
            <label>Vorname *</label>
            <input value={firstName} onChange={(e) => setFirstName(e.target.value)} required maxLength={120} />
          </div>
          <div className="field">
            <label>Nachname</label>
            <input value={lastName} onChange={(e) => setLastName(e.target.value)} maxLength={120} />
          </div>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
          <div className="field">
            <label>Geburtsname</label>
            <input value={birthName} onChange={(e) => setBirthName(e.target.value)} maxLength={120} />
          </div>
          <div className="field">
            <label>Geschlecht</label>
            <select value={gender} onChange={(e) => setGender(e.target.value as Gender)}>
              <option value="UNSPECIFIED">Keine Angabe</option>
              <option value="FEMALE">Weiblich</option>
              <option value="MALE">Männlich</option>
              <option value="DIVERSE">Divers</option>
            </select>
          </div>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
          <div className="field">
            <label>Geburtstag (z. B. 12.05.1990)</label>
            <input value={birthStr} onChange={(e) => setBirthStr(e.target.value)} placeholder="TT.MM.JJJJ" />
          </div>
          <div className="field">
            <label>Todestag</label>
            <input value={deathStr} onChange={(e) => setDeathStr(e.target.value)} placeholder="TT.MM.JJJJ" />
          </div>
        </div>

        <div className="field">
          <label>Bild (optional)</label>
          <input type="file" accept="image/*" onChange={handleFile} />
        </div>

        {otherPersons.length > 0 && (
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <div className="field">
              <label>Verknüpfung hinzufügen</label>
              <select value={relMode} onChange={(e) => setRelMode(e.target.value as typeof relMode)}>
                <option value="NONE">Keine</option>
                <option value="CHILD_OF">Ist Kind von…</option>
                <option value="PARENT_OF">Ist Elternteil von…</option>
                <option value="MARRIED">Verheiratet mit…</option>
                <option value="PARTNERSHIP">Partnerschaft mit…</option>
                <option value="COUSIN">Cousin/e von…</option>
                <option value="CUSTOM">Entfernt verwandt mit…</option>
              </select>
            </div>
            {relMode !== 'NONE' && (
              <div className="field">
                <label>Person auswählen</label>
                <select value={relTargetId} onChange={(e) => setRelTargetId(e.target.value)}>
                  <option value="">— Auswählen —</option>
                  {otherPersons.map((p) => (
                    <option key={p.id} value={p.id}>
                      {fullNameOf(p)}
                    </option>
                  ))}
                </select>
              </div>
            )}
          </div>
        )}

        <div className="field">
          <label>Notizen</label>
          <textarea rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={2000} />
        </div>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 12 }}>
          <button type="button" className="btn" onClick={onClose}>
            Abbrechen
          </button>
          <button type="submit" className="btn primary" disabled={saving}>
            {saving ? 'Speichern…' : 'Speichern'}
          </button>
        </div>
      </form>
    </div>
  );
};
