import { Gender, Person, Relationship } from '../types';

export interface ResolvedRelation {
  person: Person;
  label: string;
  isDerived: boolean;
  relationship?: Relationship;
}

const PARTNERSHIP_LABELS: Record<string, { labelDe: string; isFormer: boolean }> = {
  MARRIED: { labelDe: 'Verheiratet', isFormer: false },
  PARTNERSHIP: { labelDe: 'Partnerschaft', isFormer: false },
  SEPARATED: { labelDe: 'Getrennt', isFormer: true },
  DIVORCED: { labelDe: 'Geschieden', isFormer: true },
  WIDOWED: { labelDe: 'Verwitwet', isFormer: false },
};

export function isFormerPartnership(subType?: string | null): boolean {
  return Boolean(subType && PARTNERSHIP_LABELS[subType]?.isFormer);
}

export function partnershipLabel(subType?: string | null): string {
  return (subType && PARTNERSHIP_LABELS[subType]?.labelDe) || 'Partnerschaft';
}

export function formatExtendedLabel(
  rel: Relationship,
  targetGender: Gender,
  isOtherTheDescribedTarget: boolean
): string {
  if (rel.customLabel?.trim()) return rel.customLabel.trim();
  const sub = rel.subType || 'CUSTOM';
  switch (sub) {
    case 'SIBLING':
      return targetGender === 'FEMALE' ? 'Schwester' : targetGender === 'MALE' ? 'Bruder' : 'Geschwister';
    case 'COUSIN':
      return targetGender === 'FEMALE' ? 'Cousine' : targetGender === 'MALE' ? 'Cousin' : 'Cousin/e';
    case 'AUNT_UNCLE':
      if (isOtherTheDescribedTarget) {
        return targetGender === 'FEMALE' ? 'Tante' : targetGender === 'MALE' ? 'Onkel' : 'Tante/Onkel';
      }
      return targetGender === 'FEMALE' ? 'Nichte' : targetGender === 'MALE' ? 'Neffe' : 'Nichte/Neffe';
    case 'NIECE_NEPHEW':
      if (isOtherTheDescribedTarget) {
        return targetGender === 'FEMALE' ? 'Nichte' : targetGender === 'MALE' ? 'Neffe' : 'Nichte/Neffe';
      }
      return targetGender === 'FEMALE' ? 'Tante' : targetGender === 'MALE' ? 'Onkel' : 'Tante/Onkel';
    case 'GRANDPARENT':
      if (isOtherTheDescribedTarget) {
        return targetGender === 'FEMALE' ? 'Großmutter' : targetGender === 'MALE' ? 'Großvater' : 'Großelternteil';
      }
      return targetGender === 'FEMALE' ? 'Enkelin' : targetGender === 'MALE' ? 'Enkel' : 'Enkelkind';
    default:
      return 'Verwandt';
  }
}

export function resolveRelationsForPerson(
  personId: string,
  persons: Person[],
  relationships: Relationship[]
): ResolvedRelation[] {
  const personMap = new Map(persons.map((p) => [p.id, p]));
  const result: ResolvedRelation[] = [];
  const seen = new Set<string>();

  const parentsOf = new Map<string, string[]>();
  const childrenOf = new Map<string, string[]>();
  for (const rel of relationships) {
    if (rel.type === 'PARENT_CHILD') {
      parentsOf.set(rel.toPersonId, [...(parentsOf.get(rel.toPersonId) ?? []), rel.fromPersonId]);
      childrenOf.set(rel.fromPersonId, [...(childrenOf.get(rel.fromPersonId) ?? []), rel.toPersonId]);
    }
  }

  for (const rel of relationships) {
    if (rel.fromPersonId === personId) {
      const other = personMap.get(rel.toPersonId);
      if (!other) continue;
      let label = '';
      if (rel.type === 'PARENT_CHILD') {
        label = other.gender === 'FEMALE' ? 'Tochter' : other.gender === 'MALE' ? 'Sohn' : 'Kind';
      } else if (rel.type === 'PARTNERSHIP') {
        label = partnershipLabel(rel.subType);
      } else {
        label = formatExtendedLabel(rel, other.gender, true);
      }
      result.push({ person: other, label, isDerived: false, relationship: rel });
      seen.add(other.id);
    } else if (rel.toPersonId === personId) {
      const other = personMap.get(rel.fromPersonId);
      if (!other) continue;
      let label = '';
      if (rel.type === 'PARENT_CHILD') {
        label = other.gender === 'FEMALE' ? 'Mutter' : other.gender === 'MALE' ? 'Vater' : 'Elternteil';
      } else if (rel.type === 'PARTNERSHIP') {
        label = partnershipLabel(rel.subType);
      } else {
        label = formatExtendedLabel(rel, other.gender, false);
      }
      result.push({ person: other, label, isDerived: false, relationship: rel });
      seen.add(other.id);
    }
  }

  // Derived siblings
  const myParents = parentsOf.get(personId) ?? [];
  for (const pId of myParents) {
    for (const sibId of childrenOf.get(pId) ?? []) {
      if (sibId !== personId && !seen.has(sibId)) {
        const sib = personMap.get(sibId);
        if (sib) {
          const label = sib.gender === 'FEMALE' ? 'Schwester' : sib.gender === 'MALE' ? 'Bruder' : 'Geschwister';
          result.push({ person: sib, label, isDerived: true });
          seen.add(sibId);
        }
      }
    }
  }

  // Derived grandparents
  for (const pId of myParents) {
    for (const gpId of parentsOf.get(pId) ?? []) {
      if (gpId !== personId && !seen.has(gpId)) {
        const gp = personMap.get(gpId);
        if (gp) {
          const label = gp.gender === 'FEMALE' ? 'Großmutter' : gp.gender === 'MALE' ? 'Großvater' : 'Großelternteil';
          result.push({ person: gp, label, isDerived: true });
          seen.add(gpId);
        }
      }
    }
  }

  // Derived grandchildren
  for (const cId of childrenOf.get(personId) ?? []) {
    for (const gcId of childrenOf.get(cId) ?? []) {
      if (gcId !== personId && !seen.has(gcId)) {
        const gc = personMap.get(gcId);
        if (gc) {
          const label = gc.gender === 'FEMALE' ? 'Enkelin' : gc.gender === 'MALE' ? 'Enkel' : 'Enkelkind';
          result.push({ person: gc, label, isDerived: true });
          seen.add(gcId);
        }
      }
    }
  }

  return result;
}

export function findRedundantExtendedRelationshipIds(relationships: Relationship[]): string[] {
  const parentsOf = new Map<string, Set<string>>();
  const childrenOf = new Map<string, Set<string>>();
  for (const rel of relationships) {
    if (rel.type === 'PARENT_CHILD') {
      if (!parentsOf.has(rel.toPersonId)) parentsOf.set(rel.toPersonId, new Set());
      parentsOf.get(rel.toPersonId)!.add(rel.fromPersonId);
      if (!childrenOf.has(rel.fromPersonId)) childrenOf.set(rel.fromPersonId, new Set());
      childrenOf.get(rel.fromPersonId)!.add(rel.toPersonId);
    }
  }

  const sharesParent = (a: string, b: string) => {
    const pa = parentsOf.get(a);
    const pb = parentsOf.get(b);
    if (!pa || !pb) return false;
    for (const p of pa) if (pb.has(p)) return true;
    return false;
  };

  const isGrandparent = (gp: string, gc: string) => {
    for (const p of parentsOf.get(gc) ?? []) {
      if (parentsOf.get(p)?.has(gp)) return true;
    }
    return false;
  };

  const isAuntUncle = (au: string, nn: string) => {
    for (const p of parentsOf.get(nn) ?? []) {
      if (sharesParent(au, p)) return true;
    }
    return false;
  };

  const redundant: string[] = [];
  for (const rel of relationships) {
    if (rel.type !== 'EXTENDED') continue;
    const a = rel.fromPersonId;
    const b = rel.toPersonId;
    if (sharesParent(a, b) || isGrandparent(a, b) || isGrandparent(b, a) || isAuntUncle(a, b) || isAuntUncle(b, a)) {
      redundant.push(rel.id);
    }
  }
  return redundant;
}
