import { Person, PositionedPerson, Relationship } from '../types';
import { DEFAULT_TREE_RULES, EMPTY_MANUAL_ORDER, ManualLayoutOrder, TreeRules } from '../types/treeRules';
import { isFormerPartnership } from './relationshipResolver';

export const CARD_WIDTH = 168;
export const CARD_HEIGHT = 138;
export const AVATAR_SIZE = 64;
export const HORIZONTAL_GAP = 32;
export const PARTNER_GAP = 28;
export const VERTICAL_GAP = 76;
export const COMPONENT_GAP = 96;
export const MINI_TREE_GAP = 84;

interface Rect {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

function overlaps(a: Rect, b: Rect, pad = 0): boolean {
  return (
    a.left - pad < b.right &&
    a.right + pad > b.left &&
    a.top - pad < b.bottom &&
    a.bottom + pad > b.top
  );
}

function bbox(pos: Map<string, [number, number]>): Rect {
  if (pos.size === 0) return { left: 0, top: 0, right: 0, bottom: 0 };
  let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
  for (const [x, y] of pos.values()) {
    if (x < minX) minX = x;
    if (y < minY) minY = y;
    if (x + CARD_WIDTH > maxX) maxX = x + CARD_WIDTH;
    if (y + CARD_HEIGHT > maxY) maxY = y + CARD_HEIGHT;
  }
  return { left: minX, top: minY, right: maxX, bottom: maxY };
}

function shiftMap(pos: Map<string, [number, number]>, dx: number, dy: number) {
  for (const [k, [x, y]] of pos.entries()) {
    pos.set(k, [x + dx, y + dy]);
  }
}

export function computeFirstDegreeComponents(
  persons: Person[],
  relationships: Relationship[]
): Map<string, number> {
  const personIds = new Set(persons.map((p) => p.id));
  const adj = new Map<string, string[]>();
  for (const rel of relationships) {
    if (
      (rel.type === 'PARENT_CHILD' || rel.type === 'PARTNERSHIP') &&
      personIds.has(rel.fromPersonId) &&
      personIds.has(rel.toPersonId)
    ) {
      adj.set(rel.fromPersonId, [...(adj.get(rel.fromPersonId) ?? []), rel.toPersonId]);
      adj.set(rel.toPersonId, [...(adj.get(rel.toPersonId) ?? []), rel.fromPersonId]);
    }
  }
  const compMap = new Map<string, number>();
  let compId = 0;
  for (const p of persons) {
    if (compMap.has(p.id)) continue;
    const queue = [p.id];
    compMap.set(p.id, compId);
    while (queue.length > 0) {
      const curr = queue.shift()!;
      for (const next of adj.get(curr) ?? []) {
        if (!compMap.has(next)) {
          compMap.set(next, compId);
          queue.push(next);
        }
      }
    }
    compId++;
  }
  return compMap;
}

export function layoutTree(
  persons: Person[],
  relationships: Relationship[],
  rules: TreeRules = DEFAULT_TREE_RULES,
  manualOrder: ManualLayoutOrder = EMPTY_MANUAL_ORDER
): PositionedPerson[] {
  if (persons.length === 0) return [];
  const personIds = new Set(persons.map((p) => p.id));
  const personMap = new Map(persons.map((p) => [p.id, p]));

  const firstDegAdj = new Map<string, Set<string>>();
  const partnerMap = new Map<string, string[]>();
  const parentsOf = new Map<string, string[]>();
  const childrenOf = new Map<string, string[]>();
  const extendedNeighbors = new Map<string, string[]>();

  const addAdj = (map: Map<string, Set<string>>, a: string, b: string) => {
    if (!map.has(a)) map.set(a, new Set());
    map.get(a)!.add(b);
  };

  for (const rel of relationships) {
    if (!personIds.has(rel.fromPersonId) || !personIds.has(rel.toPersonId)) continue;
    if (rel.type === 'PARENT_CHILD') {
      parentsOf.set(rel.toPersonId, [...(parentsOf.get(rel.toPersonId) ?? []), rel.fromPersonId]);
      childrenOf.set(rel.fromPersonId, [...(childrenOf.get(rel.fromPersonId) ?? []), rel.toPersonId]);
      addAdj(firstDegAdj, rel.fromPersonId, rel.toPersonId);
      addAdj(firstDegAdj, rel.toPersonId, rel.fromPersonId);
    } else if (rel.type === 'PARTNERSHIP') {
      const skipFormer = rules.separateFormerPartners && isFormerPartnership(rel.subType);
      if (!skipFormer) {
        partnerMap.set(rel.fromPersonId, [...(partnerMap.get(rel.fromPersonId) ?? []), rel.toPersonId]);
        partnerMap.set(rel.toPersonId, [...(partnerMap.get(rel.toPersonId) ?? []), rel.fromPersonId]);
      }
      addAdj(firstDegAdj, rel.fromPersonId, rel.toPersonId);
      addAdj(firstDegAdj, rel.toPersonId, rel.fromPersonId);
    } else if (rel.type === 'EXTENDED') {
      extendedNeighbors.set(rel.fromPersonId, [...(extendedNeighbors.get(rel.fromPersonId) ?? []), rel.toPersonId]);
      extendedNeighbors.set(rel.toPersonId, [...(extendedNeighbors.get(rel.toPersonId) ?? []), rel.fromPersonId]);
    }
  }

  if (rules.inferCoParentsAsPartners) {
    for (const pIds of parentsOf.values()) {
      const distinct = Array.from(new Set(pIds));
      if (distinct.length >= 2) {
        const [p1, p2] = distinct;
        if (!(partnerMap.get(p1) ?? []).includes(p2)) {
          partnerMap.set(p1, [...(partnerMap.get(p1) ?? []), p2]);
          partnerMap.set(p2, [...(partnerMap.get(p2) ?? []), p1]);
          addAdj(firstDegAdj, p1, p2);
          addAdj(firstDegAdj, p2, p1);
        }
      }
    }
  }

  const visitedComp = new Set<string>();
  const firstDegComponents: Person[][] = [];
  for (const p of persons) {
    if (visitedComp.has(p.id)) continue;
    visitedComp.add(p.id);
    const comp: Person[] = [];
    const queue = [p.id];
    while (queue.length > 0) {
      const curr = queue.shift()!;
      const entity = personMap.get(curr);
      if (entity) comp.push(entity);
      for (const next of firstDegAdj.get(curr) ?? []) {
        if (!visitedComp.has(next)) {
          visitedComp.add(next);
          queue.push(next);
        }
      }
    }
    firstDegComponents.push(comp);
  }

  const sortedFirstDeg = rules.sortComponentsBySize
    ? [...firstDegComponents].sort((a, b) => b.length - a.length)
    : firstDegComponents;
  const componentToGroupIdx = new Map<string, number>();
  sortedFirstDeg.forEach((comp, idx) => comp.forEach((p) => componentToGroupIdx.set(p.id, idx)));

  const componentBlocks = sortedFirstDeg.map((comp) => {
    const pos = layoutFirstDegreeComponentAsMiniTrees(comp, parentsOf, childrenOf, partnerMap, rules, manualOrder);
    if (rules.strictGenerations) {
      enforceStrictGenerations(comp, pos, parentsOf, childrenOf, partnerMap);
    }
    if (rules.shiftBlockingSubtreesSideways) {
      shiftBlockingSubtreesSideways(comp, pos, parentsOf, childrenOf, partnerMap);
    }
    return pos;
  });

  const mergedInto = new Map<number, number>();
  if (rules.mergeExtendedComponents) {
    for (let idx = 0; idx < sortedFirstDeg.length; idx++) {
      const comp = sortedFirstDeg[idx];
      let anchorTargetIdx: number | undefined;
      for (const p of comp) {
        for (const nId of extendedNeighbors.get(p.id) ?? []) {
          const tIdx = componentToGroupIdx.get(nId);
          if (tIdx !== undefined && tIdx < idx) {
            anchorTargetIdx = tIdx;
            break;
          }
        }
        if (anchorTargetIdx !== undefined) break;
      }

      if (anchorTargetIdx !== undefined) {
        let rootTarget = anchorTargetIdx;
        while (mergedInto.has(rootTarget)) rootTarget = mergedInto.get(rootTarget)!;
        const targetPositions = componentBlocks[rootTarget];
        const smallPositions = componentBlocks[idx];

        let smallAnchorId: string | null = null;
        let targetAnchorId: string | null = null;
        for (const p of comp) {
          const match = (extendedNeighbors.get(p.id) ?? []).find((nid) => targetPositions.has(nid));
          if (match) {
            smallAnchorId = p.id;
            targetAnchorId = match;
            break;
          }
        }

        if (smallAnchorId && targetAnchorId) {
          const targetPt = targetPositions.get(targetAnchorId)!;
          const smallAnchorPt = smallPositions.get(smallAnchorId)!;
          const block = new Map(smallPositions);
          const existingBox = bbox(targetPositions);
          const dy = targetPt[1] - smallAnchorPt[1];
          const dx = targetPt[0] + CARD_WIDTH + HORIZONTAL_GAP - smallAnchorPt[0];
          shiftMap(block, dx, dy);
          const candBox = bbox(block);
          if (overlaps(candBox, existingBox, HORIZONTAL_GAP)) {
            const shiftRight = existingBox.right + HORIZONTAL_GAP - candBox.left;
            const shiftLeft = existingBox.left - HORIZONTAL_GAP - candBox.right;
            shiftMap(block, Math.abs(shiftRight) <= Math.abs(shiftLeft) ? shiftRight : shiftLeft, 0);
          }
          for (const [k, v] of block.entries()) targetPositions.set(k, v);
          mergedInto.set(idx, rootTarget);
        }
      }
    }
  }

  const topLevelBlocks = componentBlocks
    .map((raw, idx) => ({ raw, idx }))
    .filter(({ idx }) => !mergedInto.has(idx))
    .map(({ raw }) => {
      const b = bbox(raw);
      const norm = new Map<string, [number, number]>();
      for (const [k, [x, y]] of raw.entries()) norm.set(k, [x - b.left, y - b.top]);
      return { norm, w: b.right - b.left, h: b.bottom - b.top };
    });

  const totalArea = topLevelBlocks.reduce((acc, b) => acc + b.w * b.h, 0);
  const targetRowWidth = rules.horizontalComponentShelf
    ? Math.max(1300, Math.sqrt(totalArea) * 1.45)
    : 1;

  const finalPositions = new Map<string, [number, number]>();
  let cursorX = 0;
  let cursorY = 0;
  let shelfHeight = 0;

  for (const { norm, w, h } of topLevelBlocks) {
    if (cursorX > 0 && cursorX + w > targetRowWidth) {
      cursorX = 0;
      cursorY += shelfHeight + COMPONENT_GAP;
      shelfHeight = 0;
    }
    for (const [id, [x, y]] of norm.entries()) {
      finalPositions.set(id, [x + cursorX, y + cursorY]);
    }
    cursorX += w + COMPONENT_GAP;
    if (h > shelfHeight) shelfHeight = h;
  }

  if (rules.orientCouplesByExtended) {
    const visitedExt = new Set<string>();
    const avgExtX = (id: string): number | null => {
      const nids = (extendedNeighbors.get(id) ?? []).filter((nid) => finalPositions.has(nid));
      if (nids.length === 0) return null;
      return nids.reduce((acc, nid) => acc + finalPositions.get(nid)![0], 0) / nids.length;
    };
    for (const p of persons) {
      if (visitedExt.has(p.id)) continue;
      const pPt = finalPositions.get(p.id);
      if (!pPt) continue;
      const partnerId = (partnerMap.get(p.id) ?? []).find((pid) => {
        if (visitedExt.has(pid)) return false;
        const qPt = finalPositions.get(pid);
        return qPt && Math.abs(qPt[1] - pPt[1]) < 10 && Math.abs(Math.abs(qPt[0] - pPt[0]) - (CARD_WIDTH + PARTNER_GAP)) < 24;
      });
      if (!partnerId) continue;
      visitedExt.add(p.id);
      visitedExt.add(partnerId);
      const pairKey = [p.id, partnerId].sort().join('::');
      if (manualOrder.coupleOrder[pairKey]) continue;
      const qPt = finalPositions.get(partnerId)!;
      const extP = avgExtX(p.id);
      const extQ = avgExtX(partnerId);
      const midX = (pPt[0] + qPt[0]) / 2;

      if (extP !== null && extQ === null) {
        if ((extP > midX + 20 && pPt[0] < qPt[0]) || (extP < midX - 20 && pPt[0] > qPt[0])) {
          finalPositions.set(p.id, [qPt[0], pPt[1]]);
          finalPositions.set(partnerId, [pPt[0], qPt[1]]);
        }
      } else if (extQ !== null && extP === null) {
        if ((extQ > midX + 20 && qPt[0] < pPt[0]) || (extQ < midX - 20 && qPt[0] > pPt[0])) {
          finalPositions.set(p.id, [qPt[0], pPt[1]]);
          finalPositions.set(partnerId, [pPt[0], qPt[1]]);
        }
      }
    }
  }

  return persons.map((p) => {
    const [nx, ny] = finalPositions.get(p.id) ?? [0, 0];
    return { ...p, posX: nx, posY: ny };
  });
}

function layoutFirstDegreeComponentAsMiniTrees(
  comp: Person[],
  parentsOf: Map<string, string[]>,
  childrenOf: Map<string, string[]>,
  partnerMap: Map<string, string[]>,
  rules: TreeRules,
  manualOrder: ManualLayoutOrder
): Map<string, [number, number]> {
  const compIds = new Set(comp.map((p) => p.id));
  const personMap = new Map(comp.map((p) => [p.id, p]));
  const placed = new Set<string>();
  const placedBlocks: Map<string, [number, number]>[] = [];

  const descendantCount = (startId: string): number => {
    const seen = new Set([startId]);
    const q = [startId];
    while (q.length > 0) {
      const c = q.shift()!;
      for (const ch of childrenOf.get(c) ?? []) {
        if (compIds.has(ch) && !seen.has(ch)) {
          seen.add(ch);
          q.push(ch);
        }
      }
    }
    return seen.size;
  };

  while (placed.size < comp.length) {
    const remaining = comp.filter((p) => !placed.has(p.id));
    const roots = remaining.filter((p) =>
      (parentsOf.get(p.id) ?? []).every((pid) => !compIds.has(pid) || placed.has(pid))
    );
    const candidates = roots.length > 0 ? roots : remaining;
    candidates.sort((a, b) => {
      if (rules.oldestRootsFirst) {
        const diff = descendantCount(b.id) - descendantCount(a.id);
        if (diff !== 0) return diff;
      }
      return (a.updatedAt ?? 0) - (b.updatedAt ?? 0);
    });
    const bestRoot = candidates[0];
    if (!bestRoot) break;

    const blockPos = new Map<string, [number, number]>();
    const localPlaced = new Set<string>();

    layoutSubtree(
      bestRoot.id,
      0,
      0,
      compIds,
      personMap,
      parentsOf,
      childrenOf,
      partnerMap,
      placed,
      localPlaced,
      blockPos,
      false,
      rules,
      manualOrder
    );

    for (const id of localPlaced) placed.add(id);

    if (placedBlocks.length > 0) {
      positionSecondaryMiniTree(blockPos, placedBlocks, childrenOf, parentsOf, rules);
    }
    placedBlocks.push(blockPos);
  }

  const combined = new Map<string, [number, number]>();
  for (const b of placedBlocks) {
    for (const [k, v] of b.entries()) combined.set(k, v);
  }
  if (rules.orientCouplesByParents || rules.inLawsAlwaysOutside) {
    orientCouplesPostPass(comp, combined, parentsOf, partnerMap, rules, manualOrder);
  }
  return combined;
}

function orientCouplesPostPass(
  comp: Person[],
  pos: Map<string, [number, number]>,
  parentsOf: Map<string, string[]>,
  partnerMap: Map<string, string[]>,
  rules: TreeRules,
  manualOrder: ManualLayoutOrder
) {
  const compIds = new Set(comp.map((p) => p.id));
  const avgParentX = (id: string): number | null => {
    const pids = (parentsOf.get(id) ?? []).filter((pid) => compIds.has(pid) && pos.has(pid));
    if (pids.length === 0) return null;
    return pids.reduce((acc, pid) => acc + pos.get(pid)![0], 0) / pids.length;
  };

  const visited = new Set<string>();
  for (const p of comp) {
    if (visited.has(p.id)) continue;
    const pPt = pos.get(p.id);
    if (!pPt) continue;
    const partnerId = (partnerMap.get(p.id) ?? []).find((pid) => {
      if (!compIds.has(pid) || visited.has(pid)) return false;
      const qPt = pos.get(pid);
      return qPt && Math.abs(qPt[1] - pPt[1]) < 10 && Math.abs(Math.abs(qPt[0] - pPt[0]) - (CARD_WIDTH + PARTNER_GAP)) < 24;
    });
    if (!partnerId) continue;
    visited.add(p.id);
    visited.add(partnerId);
    if (manualOrder.coupleOrder[[p.id, partnerId].sort().join('::')]) continue;
    const qPt = pos.get(partnerId)!;

    const parP = avgParentX(p.id);
    const parQ = avgParentX(partnerId);

    if (rules.orientCouplesByParents && parP !== null && parQ !== null && Math.abs(parP - parQ) > 10) {
      if ((parP < parQ && pPt[0] > qPt[0]) || (parP > parQ && pPt[0] < qPt[0])) {
        pos.set(p.id, [qPt[0], pPt[1]]);
        pos.set(partnerId, [pPt[0], qPt[1]]);
      }
      continue;
    }

    if (rules.inLawsAlwaysOutside && ((parP !== null && parQ === null) || (parQ !== null && parP === null))) {
      const insiderId = parP !== null ? p.id : partnerId;
      const inLawId = parP !== null ? partnerId : p.id;
      const inPt = pos.get(insiderId)!;
      const lawPt = pos.get(inLawId)!;
      const parentCenter = parP !== null ? parP : parQ!;
      const shouldBeRightOfParent = inPt[0] >= parentCenter;
      if (shouldBeRightOfParent && lawPt[0] < inPt[0]) {
        pos.set(insiderId, [lawPt[0], inPt[1]]);
        pos.set(inLawId, [inPt[0], lawPt[1]]);
      } else if (!shouldBeRightOfParent && lawPt[0] > inPt[0]) {
        pos.set(insiderId, [lawPt[0], inPt[1]]);
        pos.set(inLawId, [inPt[0], lawPt[1]]);
      }
    }
  }
}

function shiftBlockingSubtreesSideways(
  comp: Person[],
  pos: Map<string, [number, number]>,
  parentsOf: Map<string, string[]>,
  childrenOf: Map<string, string[]>,
  partnerMap: Map<string, string[]>
) {
  const compIds = new Set(comp.map((p) => p.id));
  const collectSubtree = (rootId: string): Set<string> => {
    const sub = new Set<string>([rootId]);
    const q = [rootId];
    while (q.length > 0) {
      const id = q.shift()!;
      for (const pid of partnerMap.get(id) ?? []) {
        if (compIds.has(pid) && !sub.has(pid)) {
          sub.add(pid);
          q.push(pid);
        }
      }
      for (const cid of childrenOf.get(id) ?? []) {
        if (compIds.has(cid) && !sub.has(cid)) {
          sub.add(cid);
          q.push(cid);
        }
      }
    }
    return sub;
  };

  const canShift = (sub: Set<string>, dx: number): boolean => {
    for (const id of sub) {
      const pt = pos.get(id);
      if (!pt) continue;
      const nx = pt[0] + dx;
      const ny = pt[1];
      for (const other of comp) {
        if (sub.has(other.id)) continue;
        const oPt = pos.get(other.id);
        if (!oPt) continue;
        if (
          nx < oPt[0] + CARD_WIDTH + HORIZONTAL_GAP &&
          nx + CARD_WIDTH + HORIZONTAL_GAP > oPt[0] &&
          ny < oPt[1] + CARD_HEIGHT + 16 &&
          ny + CARD_HEIGHT + 16 > oPt[1]
        ) {
          return false;
        }
      }
    }
    return true;
  };

  const step = CARD_WIDTH + HORIZONTAL_GAP;
  for (let pass = 0; pass < 4; pass++) {
    let moved = false;
    for (const p of comp) {
      const pPt = pos.get(p.id);
      if (!pPt) continue;
      const pParents = (parentsOf.get(p.id) ?? []).filter((pid) => compIds.has(pid) && pos.has(pid));
      if (pParents.length === 0) continue;

      const lineX = pPt[0] + CARD_WIDTH / 2;
      const parentBottomY = Math.min(...pParents.map((pid) => pos.get(pid)![1])) + AVATAR_SIZE / 2;
      const childTopY = pPt[1];
      if (childTopY <= parentBottomY + 12) continue;

      const blocker = comp.find((b) => {
        if (b.id === p.id || pParents.includes(b.id)) return false;
        const bPt = pos.get(b.id);
        if (!bPt) return false;
        return (
          lineX >= bPt[0] - 10 &&
          lineX <= bPt[0] + CARD_WIDTH + 10 &&
          bPt[1] + CARD_HEIGHT + 8 > parentBottomY &&
          bPt[1] - 8 < childTopY
        );
      });
      if (!blocker) continue;

      const sub = collectSubtree(p.id);
      const blockerGroup = new Set<string>([blocker.id]);
      for (const pid of partnerMap.get(blocker.id) ?? []) {
        if (compIds.has(pid) && !sub.has(pid)) blockerGroup.add(pid);
      }
      for (const parId of parentsOf.get(blocker.id) ?? []) {
        if (compIds.has(parId) && !sub.has(parId)) {
          blockerGroup.add(parId);
          for (const sibId of childrenOf.get(parId) ?? []) {
            if (compIds.has(sibId) && !sub.has(sibId)) blockerGroup.add(sibId);
          }
        }
      }

      const targetGroup = blockerGroup.size <= sub.size ? blockerGroup : sub;
      for (let k = 1; k <= 10; k++) {
        const rightDx = k * step;
        const leftDx = -k * step;
        if (canShift(targetGroup, rightDx)) {
          for (const id of targetGroup) {
            const pt = pos.get(id);
            if (pt) pos.set(id, [pt[0] + rightDx, pt[1]]);
          }
          moved = true;
          break;
        }
        if (canShift(targetGroup, leftDx)) {
          for (const id of targetGroup) {
            const pt = pos.get(id);
            if (pt) pos.set(id, [pt[0] + leftDx, pt[1]]);
          }
          moved = true;
          break;
        }
      }
      if (moved) break;
    }
    if (!moved) break;
  }
}

function enforceStrictGenerations(
  comp: Person[],
  pos: Map<string, [number, number]>,
  parentsOf: Map<string, string[]>,
  childrenOf: Map<string, string[]>,
  partnerMap: Map<string, string[]>
) {
  const compIds = new Set(comp.map((p) => p.id));
  const gen = new Map<string, number>();
  // Compute generation via longest-path BFS from roots, keeping partners on same generation
  const roots = comp.filter((p) => (parentsOf.get(p.id) ?? []).every((pid) => !compIds.has(pid)));
  const q: string[] = [];
  for (const r of roots.length > 0 ? roots : [comp[0]]) {
    if (!r) continue;
    gen.set(r.id, 0);
    q.push(r.id);
  }
  let guard = 0;
  while (q.length > 0 && guard++ < comp.length * 6) {
    const id = q.shift()!;
    const g = gen.get(id) ?? 0;
    for (const pid of partnerMap.get(id) ?? []) {
      if (compIds.has(pid) && gen.get(pid) !== g) {
        gen.set(pid, g);
        q.push(pid);
      }
    }
    for (const cid of childrenOf.get(id) ?? []) {
      if (compIds.has(cid) && (gen.get(cid) ?? -1) < g + 1) {
        gen.set(cid, g + 1);
        q.push(cid);
      }
    }
  }
  // Group by generation row, assign Y = g * (CARD_HEIGHT + VERTICAL_GAP), and resolve horizontal overlaps
  const byGen = new Map<number, string[]>();
  for (const p of comp) {
    const g = gen.get(p.id) ?? 0;
    byGen.set(g, [...(byGen.get(g) ?? []), p.id]);
  }
  for (const [g, ids] of byGen.entries()) {
    const y = g * (CARD_HEIGHT + VERTICAL_GAP);
    ids.sort((a, b) => (pos.get(a)?.[0] ?? 0) - (pos.get(b)?.[0] ?? 0));
    let minAllowedX = -Infinity;
    for (const id of ids) {
      const curX = pos.get(id)?.[0] ?? 0;
      const x = Math.max(curX, minAllowedX);
      pos.set(id, [x, y]);
      minAllowedX = x + CARD_WIDTH + HORIZONTAL_GAP;
    }
  }
}

function birthYear(p?: Person): number {
  return p?.birthDate?.year ?? 9999;
}

function layoutSubtree(
  rootId: string,
  startX: number,
  y: number,
  compIds: Set<string>,
  personMap: Map<string, Person>,
  parentsOf: Map<string, string[]>,
  childrenOf: Map<string, string[]>,
  partnerMap: Map<string, string[]>,
  globalPlaced: Set<string>,
  localPlaced: Set<string>,
  outPositions: Map<string, [number, number]>,
  partnerOnLeft: boolean,
  rules: TreeRules,
  manualOrder: ManualLayoutOrder
): [number, number] {
  localPlaced.add(rootId);
  const partnerId = rules.partnersSideBySide
    ? (partnerMap.get(rootId) ?? []).find(
        (pid) => compIds.has(pid) && !globalPlaced.has(pid) && !localPlaced.has(pid)
      )
    : undefined;
  if (partnerId) localPlaced.add(partnerId);

  const coupleIds = partnerId ? [rootId, partnerId] : [rootId];
  const coupleWidth = partnerId ? CARD_WIDTH * 2 + PARTNER_GAP : CARD_WIDTH;

  const rawChildren = Array.from(
    new Set(coupleIds.flatMap((pid) => childrenOf.get(pid) ?? []))
  ).filter((cid) => compIds.has(cid) && !globalPlaced.has(cid) && !localPlaced.has(cid));

  if (rules.sortChildrenByBirth) {
    rawChildren.sort((a, b) => birthYear(personMap.get(a)) - birthYear(personMap.get(b)));
  } else if (rules.sortChildrenByName) {
    rawChildren.sort((a, b) =>
      (personMap.get(a)?.firstName ?? '').localeCompare(personMap.get(b)?.firstName ?? '', 'de')
    );
  }
  if (rules.subtreesOuter && rawChildren.length > 2) {
    const withKids = rawChildren.filter((id) => (childrenOf.get(id)?.length ?? 0) > 0);
    const leafKids = rawChildren.filter((id) => (childrenOf.get(id)?.length ?? 0) === 0);
    const leftOuter: string[] = [];
    const rightOuter: string[] = [];
    withKids.forEach((id, i) => (i % 2 === 0 ? leftOuter.push(id) : rightOuter.unshift(id)));
    rawChildren.splice(0, rawChildren.length, ...leftOuter, ...leafKids, ...rightOuter);
  }
  if (rules.bridgeCouplesBetweenFamilies && rawChildren.length > 1) {
    const hasPartnerWithParents = (cid: string): number => {
      const p = (partnerMap.get(cid) ?? []).find((pid) => compIds.has(pid));
      if (!p) return 0;
      const pParents = (parentsOf.get(p) ?? []).filter((pp) => compIds.has(pp));
      if (pParents.length === 0) return 0;
      return pParents.some((pp) => globalPlaced.has(pp)) ? -1 : 1;
    };
    rawChildren.sort((a, b) => hasPartnerWithParents(a) - hasPartnerWithParents(b));
  }
  if ((rules.singlesAwayFromBridges || rules.singlesOppositeBridgeSide || rules.singlesBetweenSiblings) && rawChildren.length > 1) {
    const hasPartner = (cid: string) => (partnerMap.get(cid) ?? []).some((pid) => compIds.has(pid));
    const bridgeDir = (cid: string): number => {
      const p = (partnerMap.get(cid) ?? []).find((pid) => compIds.has(pid));
      if (!p) return 0;
      const pParents = (parentsOf.get(p) ?? []).filter((pp) => compIds.has(pp));
      if (pParents.length === 0) return 0;
      return pParents.some((pp) => globalPlaced.has(pp)) ? -1 : 1;
    };
    const hasLeftBridge = rawChildren.some((cid) => bridgeDir(cid) === -1);
    const hasRightBridge = rawChildren.some((cid) => bridgeDir(cid) === 1);

    if (rules.singlesBetweenSiblings) {
      // Place singles between non-bridge married siblings (0) and bridge couples (+1 or -1)
      const posScore = (cid: string) => {
        if (!hasPartner(cid)) return hasRightBridge ? 0.5 : -0.5;
        return bridgeDir(cid);
      };
      rawChildren.sort((a, b) => posScore(a) - posScore(b));
    } else if (rules.singlesOppositeBridgeSide) {
      // Place singles on the opposite side of the bridge (left if bridge goes right, right if bridge goes left)
      const singleScore = (cid: string) => {
        if (hasPartner(cid)) return 0;
        if (hasRightBridge && !hasLeftBridge) return -2;
        if (hasLeftBridge && !hasRightBridge) return 2;
        return -2;
      };
      rawChildren.sort((a, b) => singleScore(a) - singleScore(b));
    } else if (rules.singlesAwayFromBridges) {
      const singleScore = (cid: string) => (hasPartner(cid) ? 0 : 1);
      rawChildren.sort((a, b) => singleScore(a) - singleScore(b));
    }
  }

  if (rawChildren.length > 1 && rawChildren.some((cid) => manualOrder.siblingRank[cid] !== undefined)) {
    const fallbackIdx = new Map(rawChildren.map((cid, i) => [cid, i * 100]));
    rawChildren.sort(
      (a, b) =>
        (manualOrder.siblingRank[a] ?? fallbackIdx.get(a)!) -
        (manualOrder.siblingRank[b] ?? fallbackIdx.get(b)!)
    );
  }

  const effectivePartnerOnLeft = (() => {
    if (partnerId) {
      const pairKey = [rootId, partnerId].sort().join('::');
      const explicit = manualOrder.coupleOrder[pairKey];
      if (explicit) {
        if (explicit[0] === partnerId) return true;
        if (explicit[0] === rootId) return false;
      }
      if (rules.coupleGenderOrder) {
        const gRoot = personMap.get(rootId)?.gender;
        const gPart = personMap.get(partnerId)?.gender;
        if (gRoot === 'FEMALE' && gPart === 'MALE') return true;
        if (gRoot === 'MALE' && gPart === 'FEMALE') return false;
      }
    }
    return partnerOnLeft;
  })();

  if (rawChildren.length === 0) {
    placeCouple(rootId, partnerId, effectivePartnerOnLeft, startX, y, outPositions);
    return [startX, startX + coupleWidth];
  }

  const hGap = rules.compactChildren ? HORIZONTAL_GAP : HORIZONTAL_GAP * 2.1;
  const childY = y + CARD_HEIGHT + VERTICAL_GAP;
  let cursorX = startX;
  const childRanges: [number, number][] = [];

  rawChildren.forEach((childId, idx) => {
    if (localPlaced.has(childId)) return;
    const placePartnerLeft = rules.outerSecondaryPartners && idx === 0 && rawChildren.length > 1;
    const range = layoutSubtree(
      childId,
      cursorX,
      childY,
      compIds,
      personMap,
      parentsOf,
      childrenOf,
      partnerMap,
      globalPlaced,
      localPlaced,
      outPositions,
      placePartnerLeft,
      rules,
      manualOrder
    );
    childRanges.push(range);
    cursorX = range[1] + hGap;
  });

  const childrenMinX = Math.min(...childRanges.map((r) => r[0]));
  const childrenMaxX = Math.max(...childRanges.map((r) => r[1]));
  const childrenMidX = (childrenMinX + childrenMaxX) / 2;

  let coupleLeft = rules.centerParentsOverChildren ? childrenMidX - coupleWidth / 2 : startX;
  if (coupleLeft < startX) {
    const shift = startX - coupleLeft;
    shiftSubtreeX(rawChildren, outPositions, shift, childrenOf, partnerMap, localPlaced);
    coupleLeft = startX;
    placeCouple(rootId, partnerId, effectivePartnerOnLeft, coupleLeft, y, outPositions);
    return [startX, Math.max(childrenMaxX + shift, coupleLeft + coupleWidth)];
  }

  placeCouple(rootId, partnerId, effectivePartnerOnLeft, coupleLeft, y, outPositions);
  return [Math.min(startX, coupleLeft), Math.max(childrenMaxX, coupleLeft + coupleWidth)];
}

function placeCouple(
  rootId: string,
  partnerId: string | undefined,
  partnerOnLeft: boolean,
  coupleLeft: number,
  y: number,
  outPositions: Map<string, [number, number]>
) {
  if (partnerId) {
    const leftId = partnerOnLeft ? partnerId : rootId;
    const rightId = partnerOnLeft ? rootId : partnerId;
    outPositions.set(leftId, [coupleLeft, y]);
    outPositions.set(rightId, [coupleLeft + CARD_WIDTH + PARTNER_GAP, y]);
  } else {
    outPositions.set(rootId, [coupleLeft, y]);
  }
}

function shiftSubtreeX(
  seedIds: string[],
  outPositions: Map<string, [number, number]>,
  dx: number,
  childrenOf: Map<string, string[]>,
  partnerMap: Map<string, string[]>,
  allowedIds: Set<string>
) {
  const seen = new Set<string>();
  const q: string[] = [];
  for (const id of seedIds) {
    if (allowedIds.has(id) && !seen.has(id)) {
      seen.add(id);
      q.push(id);
    }
  }
  while (q.length > 0) {
    const id = q.shift()!;
    const pt = outPositions.get(id);
    if (pt) outPositions.set(id, [pt[0] + dx, pt[1]]);
    for (const pid of partnerMap.get(id) ?? []) {
      if (allowedIds.has(pid) && !seen.has(pid)) {
        seen.add(pid);
        q.push(pid);
      }
    }
    for (const cid of childrenOf.get(id) ?? []) {
      if (allowedIds.has(cid) && !seen.has(cid)) {
        seen.add(cid);
        q.push(cid);
      }
    }
  }
}

function positionSecondaryMiniTree(
  secondary: Map<string, [number, number]>,
  existingBlocks: Map<string, [number, number]>[],
  childrenOf: Map<string, string[]>,
  parentsOf: Map<string, string[]>,
  rules: TreeRules
) {
  const existingBoxes = existingBlocks.map((b) => bbox(b));
  const allExistingPos = new Map<string, [number, number]>();
  for (const b of existingBlocks) {
    for (const [k, v] of b.entries()) allExistingPos.set(k, v);
  }

  let anchorInSec: string | null = null;
  let anchorInEx: string | null = null;
  let isParent = false;

  for (const secId of secondary.keys()) {
    const ch = (childrenOf.get(secId) ?? []).find((c) => allExistingPos.has(c));
    if (ch) {
      anchorInSec = secId;
      anchorInEx = ch;
      isParent = true;
      break;
    }
    const par = (parentsOf.get(secId) ?? []).find((p) => allExistingPos.has(p));
    if (par) {
      anchorInSec = secId;
      anchorInEx = par;
      isParent = false;
      break;
    }
  }

  const secBox0 = bbox(secondary);
  let dx = 0;
  let dy = 0;
  if (anchorInSec && anchorInEx) {
    const secPt = secondary.get(anchorInSec)!;
    const exPt = allExistingPos.get(anchorInEx)!;
    if (rules.alignParentBranchesToSide && isParent) {
      const allExChildren = Array.from(secondary.keys())
        .flatMap((sid) => childrenOf.get(sid) ?? [])
        .filter((cid) => allExistingPos.has(cid));
      const avgChildX = allExChildren.length > 0
        ? allExChildren.reduce((acc, cid) => acc + allExistingPos.get(cid)![0], 0) / allExChildren.length
        : exPt[0];
      dx = avgChildX - secPt[0];
    } else {
      dx = exPt[0] - secPt[0];
    }
    dy = isParent
      ? exPt[1] - CARD_HEIGHT - VERTICAL_GAP - secPt[1]
      : exPt[1] + CARD_HEIGHT + VERTICAL_GAP - secPt[1];
  } else if (rules.stackSecondaryMiniTreesVertically) {
    const minLeft = Math.min(...existingBoxes.map((b) => b.left));
    const maxBottom = Math.max(...existingBoxes.map((b) => b.bottom));
    dx = minLeft - secBox0.left;
    dy = maxBottom + MINI_TREE_GAP - secBox0.top;
  } else {
    const maxRight = Math.max(...existingBoxes.map((b) => b.right));
    dx = maxRight + MINI_TREE_GAP - secBox0.left;
    dy = -secBox0.top;
  }
  shiftMap(secondary, dx, dy);

  if (existingBoxes.some((b) => overlaps(bbox(secondary), b, MINI_TREE_GAP))) {
    const curBox = bbox(secondary);
    const minLeft = Math.min(...existingBoxes.map((b) => b.left));
    const maxRight = Math.max(...existingBoxes.map((b) => b.right));
    const minTop = Math.min(...existingBoxes.map((b) => b.top));
    const maxBottom = Math.max(...existingBoxes.map((b) => b.bottom));

    const candidates = (rules.stackSecondaryMiniTreesVertically
      ? ([
          [0, minTop - MINI_TREE_GAP - curBox.bottom],
          [0, maxBottom + MINI_TREE_GAP - curBox.top],
          [maxRight + MINI_TREE_GAP - curBox.left, 0],
          [minLeft - MINI_TREE_GAP - curBox.right, 0],
        ] as [number, number][])
      : ([
          [maxRight + MINI_TREE_GAP - curBox.left, 0],
          [minLeft - MINI_TREE_GAP - curBox.right, 0],
          [0, minTop - MINI_TREE_GAP - curBox.bottom],
        ] as [number, number][]).sort(
          (a, b) => Math.abs(a[0]) + Math.abs(a[1]) - (Math.abs(b[0]) + Math.abs(b[1]))
        ));

    for (const [cdx, cdy] of candidates) {
      shiftMap(secondary, cdx, cdy);
      if (existingBoxes.every((b) => !overlaps(bbox(secondary), b, MINI_TREE_GAP))) return;
      shiftMap(secondary, -cdx, -cdy);
    }
    shiftMap(secondary, maxRight + MINI_TREE_GAP - curBox.left, 0);
  }
}
