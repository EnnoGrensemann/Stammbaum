export type Gender = 'FEMALE' | 'MALE' | 'DIVERSE' | 'UNSPECIFIED';
export type RelationshipType = 'PARENT_CHILD' | 'PARTNERSHIP' | 'EXTENDED';
export type CanvasViewMode = 'TREE' | 'MINDMAP_FOCUS' | 'MINDMAP_NETWORK' | 'MINDMAP_HORIZONTAL';
export type UserRole = 'admin' | 'editor' | 'viewer';

export interface FlexibleDate {
  day?: number | null;
  month?: number | null;
  year?: number | null;
  isApproximate?: boolean;
}

export interface Person {
  id: string;
  firstName: string;
  lastName: string;
  birthName?: string | null;
  gender: Gender;
  birthDate?: FlexibleDate | null;
  deathDate?: FlexibleDate | null;
  notes?: string | null;
  hasPhoto?: boolean;
  updatedAt: number;
  updatedByUid?: string;
}

export interface PositionedPerson extends Person {
  posX: number;
  posY: number;
}

export interface Relationship {
  id: string;
  fromPersonId: string;
  toPersonId: string;
  type: RelationshipType;
  subType?: string | null;
  customLabel?: string | null;
  startDate?: FlexibleDate | null;
  endDate?: FlexibleDate | null;
  createdAt: number;
  updatedByUid?: string;
}

export interface FamilyMember {
  email: string;
  role: UserRole;
  displayName?: string;
  addedAt: number;
  addedByUid: string;
}

export function fullNameOf(p: Person): string {
  return [p.firstName?.trim(), p.lastName?.trim()].filter(Boolean).join(' ') || 'Unbekannt';
}

export function formatFlexibleDate(d?: FlexibleDate | null): string {
  if (!d || (d.day == null && d.month == null && d.year == null)) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  let core = '';
  if (d.day != null && d.month != null && d.year != null) {
    core = `${pad(d.day)}.${pad(d.month)}.${d.year}`;
  } else if (d.month != null && d.year != null) {
    core = `${pad(d.month)}.${d.year}`;
  } else if (d.year != null) {
    core = String(d.year);
  }
  return d.isApproximate && core ? `ca. ${core}` : core;
}

export function parseFlexibleDate(input: string): FlexibleDate | null {
  const trimmed = input.trim();
  if (!trimmed) return null;
  const approx = /^ca\.?/i.test(trimmed) || trimmed.startsWith('~');
  const cleaned = trimmed.replace(/^ca\.?\s*/i, '').replace(/^~\s*/, '').trim();
  const dmy = cleaned.match(/^(\d{1,2})\.(\d{1,2})\.(\d{3,4})$/);
  if (dmy) {
    return { day: Number(dmy[1]), month: Number(dmy[2]), year: Number(dmy[3]), isApproximate: approx };
  }
  const my = cleaned.match(/^(\d{1,2})\.(\d{3,4})$/);
  if (my) {
    return { day: null, month: Number(my[1]), year: Number(my[2]), isApproximate: approx };
  }
  const y = cleaned.match(/^(\d{3,4})$/);
  if (y) {
    return { day: null, month: null, year: Number(y[1]), isApproximate: approx };
  }
  return null;
}

export function displayLifeSpan(p: Person): string {
  const b = formatFlexibleDate(p.birthDate);
  const d = formatFlexibleDate(p.deathDate);
  if (b && d) return `* ${b}  † ${d}`;
  if (b) return `* ${b}`;
  if (d) return `† ${d}`;
  return '';
}
