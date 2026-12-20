import { CanvasViewMode, Person, PositionedPerson, Relationship } from '../types';
import { DEFAULT_TREE_RULES, EMPTY_MANUAL_ORDER, ManualLayoutOrder, TreeRules } from '../types/treeRules';
import { CARD_WIDTH, computeFirstDegreeComponents, layoutTree } from './autoLayout';
import { formatExtendedLabel, isFormerPartnership, partnershipLabel, resolveRelationsForPerson } from './relationshipResolver';

export interface MindmapEdge {
  fromId: string;
  toId: string;
  label?: string;
  isDashed: boolean;
  relationshipId?: string;
  typeLabel: string;
  dateInfo?: string;
}

export interface MindmapLayoutResult {
  persons: PositionedPerson[];
  edges: MindmapEdge[];
  focusId: string | null;
}

export interface PathHighlightResult {
  nodeIds: string[];
  edgePairs: Set<string>;
}

export function edgeKey(a: string, b: string): string {
  return `${a}__${b}`;
}

function describeRelationship(rel: Relationship, personMap: Map<string, Person>): string {
  if (rel.type === 'PARENT_CHILD') return 'Elternteil → Kind';
  if (rel.type === 'PARTNERSHIP') return partnershipLabel(rel.subType);
  const targetGender = personMap.get(rel.toPersonId)?.gender ?? 'UNSPECIFIED';
  return formatExtendedLabel(rel, targetGender, true);
}

export function computeMindmapLayout(
  mode: CanvasViewMode,
  focusPersonId: string | null,
  persons: Person[],
  relationships: Relationship[],
  rules: TreeRules = DEFAULT_TREE_RULES,
  manualOrder: ManualLayoutOrder = EMPTY_MANUAL_ORDER
): MindmapLayoutResult {
  if (persons.length === 0) return { persons: [], edges: [], focusId: null };
  if (mode === 'TREE') {
    return { persons: layoutTree(persons, relationships, rules, manualOrder), edges: [], focusId: null };
  }
  if (mode === 'MINDMAP_FOCUS') {
    const effectiveFocus = persons.find((p) => p.id === focusPersonId)?.id ?? persons[0].id;
    return layoutFocusRadial(effectiveFocus, persons, relationships);
  }
  if (mode === 'MINDMAP_NETWORK') {
    return layoutForceNetwork(persons, relationships);
  }
  return layoutHorizontalTree(persons, relationships);
}

function layoutFocusRadial(
  focusId: string,
  persons: Person[],
  relationships: Relationship[]
): MindmapLayoutResult {
  const personMap = new Map(persons.map((p) => [p.id, p]));
  const resolved = resolveRelationsForPerson(focusId, persons, relationships);
  const ring1 = resolved.map((r) => r.person).filter((p, i, arr) => arr.findIndex((x) => x.id === p.id) === i);
  const ring1Ids = new Set(ring1.map((p) => p.id));
  const ring2 = persons.filter((p) => p.id !== focusId && !ring1Ids.has(p.id));

  const pos = new Map<string, [number, number]>();
  pos.set(focusId, [0, 0]);

  const r1Radius = Math.max(290, ring1.length * 44);
  ring1.forEach((p, idx) => {
    const angle = (2 * Math.PI * idx) / Math.max(1, ring1.length) - Math.PI / 2;
    pos.set(p.id, [r1Radius * Math.cos(angle), r1Radius * Math.sin(angle)]);
  });

  const r2Radius = Math.max(r1Radius + 280, ring2.length * 38);
  ring2.forEach((p, idx) => {
    const angle = (2 * Math.PI * idx) / Math.max(1, ring2.length) - Math.PI / 2;
    pos.set(p.id, [r2Radius * Math.cos(angle), r2Radius * Math.sin(angle)]);
  });

  const edges: MindmapEdge[] = resolved.map((r) => ({
    fromId: focusId,
    toId: r.person.id,
    label: r.label,
    isDashed: r.isDerived || r.label.includes('Geschieden') || r.label.includes('Getrennt'),
    relationshipId: r.relationship?.id,
    typeLabel: r.label + (r.isDerived ? ' (abgeleitet)' : ''),
  }));

  const seen = new Set(edges.map((e) => [e.fromId, e.toId].sort().join('::')));
  for (const rel of relationships) {
    const key = [rel.fromPersonId, rel.toPersonId].sort().join('::');
    if (seen.has(key)) continue;
    if (rel.fromPersonId !== focusId && rel.toPersonId !== focusId) {
      seen.add(key);
      edges.push({
        fromId: rel.fromPersonId,
        toId: rel.toPersonId,
        isDashed: rel.type === 'EXTENDED' || (rel.type === 'PARTNERSHIP' && isFormerPartnership(rel.subType)),
        relationshipId: rel.id,
        typeLabel: describeRelationship(rel, personMap),
      });
    }
  }

  return {
    persons: persons.map((p) => {
      const [x, y] = pos.get(p.id) ?? [0, 0];
      return { ...p, posX: x, posY: y };
    }),
    edges,
    focusId,
  };
}

function layoutForceNetwork(persons: Person[], relationships: Relationship[]): MindmapLayoutResult {
  const n = persons.length;
  const indexById = new Map(persons.map((p, i) => [p.id, i]));
  const xs = new Float64Array(n);
  const ys = new Float64Array(n);
  const initRadius = Math.max(220, n * 34);

  for (let i = 0; i < n; i++) {
    const angle = (2 * Math.PI * i) / Math.max(1, n);
    xs[i] = initRadius * Math.cos(angle);
    ys[i] = initRadius * Math.sin(angle);
  }

  const edgePairs: [number, number][] = [];
  for (const rel of relationships) {
    const u = indexById.get(rel.fromPersonId);
    const v = indexById.get(rel.toPersonId);
    if (u !== undefined && v !== undefined && u !== v) edgePairs.push([u, v]);
  }

  const minDist = CARD_WIDTH + 48;
  const idealEdgeLen = CARD_WIDTH + 90;

  for (let iter = 0; iter < 140; iter++) {
    const fx = new Float64Array(n);
    const fy = new Float64Array(n);
    for (let i = 0; i < n; i++) {
      for (let j = i + 1; j < n; j++) {
        const dx = xs[i] - xs[j];
        const dy = ys[i] - ys[j];
        const dist = Math.max(1, Math.hypot(dx, dy));
        const repulse = ((minDist * minDist * 1.4) / (dist * dist)) * 18;
        fx[i] += (dx / dist) * repulse;
        fy[i] += (dy / dist) * repulse;
        fx[j] -= (dx / dist) * repulse;
        fy[j] -= (dy / dist) * repulse;
      }
    }
    for (const [u, v] of edgePairs) {
      const dx = xs[v] - xs[u];
      const dy = ys[v] - ys[u];
      const dist = Math.max(1, Math.hypot(dx, dy));
      const force = (dist - idealEdgeLen) * 0.08;
      fx[u] += (dx / dist) * force;
      fy[u] += (dy / dist) * force;
      fx[v] -= (dx / dist) * force;
      fy[v] -= (dy / dist) * force;
    }
    for (let i = 0; i < n; i++) {
      fx[i] -= xs[i] * 0.015;
      fy[i] -= ys[i] * 0.015;
    }
    const stepLimit = (1 - iter / 160) * 28 + 4;
    for (let i = 0; i < n; i++) {
      const mag = Math.max(1, Math.hypot(fx[i], fy[i]));
      const scale = Math.min(mag, stepLimit) / mag;
      xs[i] += fx[i] * scale;
      ys[i] += fy[i] * scale;
    }
  }

  for (let pass = 0; pass < 20; pass++) {
    for (let i = 0; i < n; i++) {
      for (let j = i + 1; j < n; j++) {
        const dx = xs[i] - xs[j];
        const dy = ys[i] - ys[j];
        const dist = Math.max(1, Math.hypot(dx, dy));
        if (dist < minDist) {
          const push = (minDist - dist) / 2 + 1;
          xs[i] += (dx / dist) * push;
          ys[i] += (dy / dist) * push;
          xs[j] -= (dx / dist) * push;
          ys[j] -= (dy / dist) * push;
        }
      }
    }
  }

  const personMap = new Map(persons.map((p) => [p.id, p]));
  const firstDeg = computeFirstDegreeComponents(persons, relationships);
  const edges: MindmapEdge[] = [];

  for (const rel of relationships) {
    if (!indexById.has(rel.fromPersonId) || !indexById.has(rel.toPersonId)) continue;
    if (
      rel.type === 'EXTENDED' &&
      firstDeg.get(rel.fromPersonId) !== undefined &&
      firstDeg.get(rel.fromPersonId) === firstDeg.get(rel.toPersonId)
    ) {
      continue;
    }
    edges.push({
      fromId: rel.fromPersonId,
      toId: rel.toPersonId,
      label:
        rel.type === 'EXTENDED'
          ? formatExtendedLabel(rel, personMap.get(rel.toPersonId)?.gender ?? 'UNSPECIFIED', true)
          : undefined,
      isDashed: rel.type === 'EXTENDED' || (rel.type === 'PARTNERSHIP' && isFormerPartnership(rel.subType)),
      relationshipId: rel.id,
      typeLabel: describeRelationship(rel, personMap),
    });
  }

  return {
    persons: persons.map((p, i) => ({ ...p, posX: xs[i], posY: ys[i] })),
    edges,
    focusId: null,
  };
}

function layoutHorizontalTree(persons: Person[], relationships: Relationship[]): MindmapLayoutResult {
  const vertical = layoutTree(persons, relationships);
  const positioned = vertical.map((p) => ({
    ...p,
    posX: p.posY * 1.35,
    posY: p.posX * 0.92,
  }));
  const personMap = new Map(persons.map((p) => [p.id, p]));
  const firstDeg = computeFirstDegreeComponents(persons, relationships);
  const edges: MindmapEdge[] = [];

  for (const rel of relationships) {
    if (!personMap.has(rel.fromPersonId) || !personMap.has(rel.toPersonId)) continue;
    if (
      rel.type === 'EXTENDED' &&
      firstDeg.get(rel.fromPersonId) !== undefined &&
      firstDeg.get(rel.fromPersonId) === firstDeg.get(rel.toPersonId)
    ) {
      continue;
    }
    edges.push({
      fromId: rel.fromPersonId,
      toId: rel.toPersonId,
      isDashed: rel.type === 'EXTENDED' || (rel.type === 'PARTNERSHIP' && isFormerPartnership(rel.subType)),
      relationshipId: rel.id,
      typeLabel: describeRelationship(rel, personMap),
    });
  }

  return { persons: positioned, edges, focusId: null };
}

export function findShortestPath(
  startId: string,
  endId: string,
  relationships: Relationship[],
  edges: MindmapEdge[] = []
): PathHighlightResult | null {
  if (startId === endId) return { nodeIds: [startId], edgePairs: new Set() };
  const adj = new Map<string, Set<string>>();
  const add = (a: string, b: string) => {
    if (!adj.has(a)) adj.set(a, new Set());
    adj.get(a)!.add(b);
  };
  for (const rel of relationships) {
    add(rel.fromPersonId, rel.toPersonId);
    add(rel.toPersonId, rel.fromPersonId);
  }
  for (const edge of edges) {
    add(edge.fromId, edge.toId);
    add(edge.toId, edge.fromId);
  }

  const visited = new Set([startId]);
  const parent = new Map<string, string>();
  const queue = [startId];

  while (queue.length > 0) {
    const curr = queue.shift()!;
    if (curr === endId) {
      const path: string[] = [];
      let node: string | undefined = endId;
      while (node) {
        path.push(node);
        node = parent.get(node);
      }
      path.reverse();
      const edgePairs = new Set<string>();
      for (let i = 0; i < path.length - 1; i++) {
        edgePairs.add(edgeKey(path[i], path[i + 1]));
        edgePairs.add(edgeKey(path[i + 1], path[i]));
      }
      return { nodeIds: path, edgePairs };
    }
    for (const next of adj.get(curr) ?? []) {
      if (!visited.has(next)) {
        visited.add(next);
        parent.set(next, curr);
        queue.push(next);
      }
    }
  }
  return null;
}
