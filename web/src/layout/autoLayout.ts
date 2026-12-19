import { Person, PositionedPerson, Relationship } from '../types';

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

export function layoutTree(persons: Person[], relationships: Relationship[]): PositionedPerson[] {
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
      partnerMap.set(rel.fromPersonId, [...(partnerMap.get(rel.fromPersonId) ?? []), rel.toPersonId]);
      partnerMap.set(rel.toPersonId, [...(partnerMap.get(rel.toPersonId) ?? []), rel.fromPersonId]);
      addAdj(firstDegAdj, rel.fromPersonId, rel.toPersonId);
      addAdj(firstDegAdj, rel.toPersonId, rel.fromPersonId);
    } else if (rel.type === 'EXTENDED') {
      extendedNeighbors.set(rel.fromPersonId, [...(extendedNeighbors.get(rel.fromPersonId) ?? []), rel.toPersonId]);
      extendedNeighbors.set(rel.toPersonId, [...(extendedNeighbors.get(rel.toPersonId) ?? []), rel.fromPersonId]);
    }
  }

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

  const sortedFirstDeg = [...firstDegComponents].sort((a, b) => b.length - a.length);
  const componentToGroupIdx = new Map<string, number>();
  sortedFirstDeg.forEach((comp, idx) => comp.forEach((p) => componentToGroupIdx.set(p.id, idx)));

  const componentBlocks = sortedFirstDeg.map((comp) =>
    layoutFirstDegreeComponentAsMiniTrees(comp, parentsOf, childrenOf, partnerMap)
  );

  const mergedInto = new Map<number, number>();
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
  const targetRowWidth = Math.max(1300, Math.sqrt(totalArea) * 1.45);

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

  return persons.map((p) => {
    const [nx, ny] = finalPositions.get(p.id) ?? [0, 0];
    return { ...p, posX: nx, posY: ny };
  });
}

function layoutFirstDegreeComponentAsMiniTrees(
  comp: Person[],
  parentsOf: Map<string, string[]>,
  childrenOf: Map<string, string[]>,
  partnerMap: Map<string, string[]>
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
      const diff = descendantCount(b.id) - descendantCount(a.id);
      if (diff !== 0) return diff;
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
      false
    );

    for (const id of localPlaced) placed.add(id);

    if (placedBlocks.length > 0) {
      positionSecondaryMiniTree(blockPos, placedBlocks, childrenOf, parentsOf);
    }
    placedBlocks.push(blockPos);
  }

  const combined = new Map<string, [number, number]>();
  for (const b of placedBlocks) {
    for (const [k, v] of b.entries()) combined.set(k, v);
  }
  return combined;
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
  partnerOnLeft: boolean
): [number, number] {
  localPlaced.add(rootId);
  const partnerId = (partnerMap.get(rootId) ?? []).find(
    (pid) => compIds.has(pid) && !globalPlaced.has(pid) && !localPlaced.has(pid)
  );
  if (partnerId) localPlaced.add(partnerId);

  const coupleIds = partnerId ? [rootId, partnerId] : [rootId];
  const coupleWidth = partnerId ? CARD_WIDTH * 2 + PARTNER_GAP : CARD_WIDTH;

  const rawChildren = Array.from(
    new Set(coupleIds.flatMap((pid) => childrenOf.get(pid) ?? []))
  ).filter((cid) => compIds.has(cid) && !globalPlaced.has(cid) && !localPlaced.has(cid));

  if (rawChildren.length === 0) {
    placeCouple(rootId, partnerId, partnerOnLeft, startX, y, outPositions);
    return [startX, startX + coupleWidth];
  }

  const childY = y + CARD_HEIGHT + VERTICAL_GAP;
  let cursorX = startX;
  const childRanges: [number, number][] = [];

  rawChildren.forEach((childId, idx) => {
    if (localPlaced.has(childId)) return;
    const placePartnerLeft = idx === 0 && rawChildren.length > 1;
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
      placePartnerLeft
    );
    childRanges.push(range);
    cursorX = range[1] + HORIZONTAL_GAP;
  });

  const childrenMinX = Math.min(...childRanges.map((r) => r[0]));
  const childrenMaxX = Math.max(...childRanges.map((r) => r[1]));
  const childrenMidX = (childrenMinX + childrenMaxX) / 2;

  let coupleLeft = childrenMidX - coupleWidth / 2;
  if (coupleLeft < startX) {
    const shift = startX - coupleLeft;
    shiftSubtreeX(rawChildren, outPositions, shift, childrenOf, partnerMap, localPlaced);
    coupleLeft = startX;
    placeCouple(rootId, partnerId, partnerOnLeft, coupleLeft, y, outPositions);
    return [startX, Math.max(childrenMaxX + shift, coupleLeft + coupleWidth)];
  }

  placeCouple(rootId, partnerId, partnerOnLeft, coupleLeft, y, outPositions);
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
  parentsOf: Map<string, string[]>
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
    dx = exPt[0] - secPt[0];
    dy = isParent
      ? exPt[1] - CARD_HEIGHT - VERTICAL_GAP - secPt[1]
      : exPt[1] + CARD_HEIGHT + VERTICAL_GAP - secPt[1];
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

    const candidates = ([
      [maxRight + MINI_TREE_GAP - curBox.left, 0],
      [minLeft - MINI_TREE_GAP - curBox.right, 0],
      [0, minTop - MINI_TREE_GAP - curBox.bottom],
    ] as [number, number][]).sort((a, b) => Math.abs(a[0]) + Math.abs(a[1]) - (Math.abs(b[0]) + Math.abs(b[1])));

    for (const [cdx, cdy] of candidates) {
      shiftMap(secondary, cdx, cdy);
      if (existingBoxes.every((b) => !overlaps(bbox(secondary), b, MINI_TREE_GAP))) return;
      shiftMap(secondary, -cdx, -cdy);
    }
    shiftMap(secondary, maxRight + MINI_TREE_GAP - curBox.left, 0);
  }
}
