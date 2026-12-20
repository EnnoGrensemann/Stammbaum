import React, { useRef } from 'react';
import {
  AVATAR_SIZE,
  CARD_HEIGHT,
  CARD_WIDTH,
  computeFirstDegreeComponents,
  VERTICAL_GAP,
} from '../layout/autoLayout';
import { edgeKey, MindmapEdge } from '../layout/mindmapLayout';
import { formatExtendedLabel, isFormerPartnership } from '../layout/relationshipResolver';
import { CanvasViewMode, displayLifeSpan, fullNameOf, PositionedPerson, Relationship } from '../types';

interface FamilyCanvasProps {
  persons: PositionedPerson[];
  relationships: Relationship[];
  portraits: Map<string, string>;
  viewMode: CanvasViewMode;
  mindmapEdges: MindmapEdge[];
  selectedPersonId: string | null;
  focusPersonId: string | null;
  selectedEdge: MindmapEdge | null;
  highlightedPathNodes: Set<string>;
  highlightedPathEdges: Set<string>;
  pathStartId: string | null;
  pathEndId: string | null;
  showAllExtended: boolean;
  scale: number;
  pan: { x: number; y: number };
  onTransformChange: (scale: number, pan: { x: number; y: number }) => void;
  onPersonClick: (person: PositionedPerson) => void;
  onEdgeClick: (edge: MindmapEdge) => void;
  onCanvasTap: () => void;
}

export const FamilyCanvas: React.FC<FamilyCanvasProps> = ({
  persons,
  relationships,
  portraits,
  viewMode,
  mindmapEdges,
  selectedPersonId,
  focusPersonId,
  selectedEdge,
  highlightedPathNodes,
  highlightedPathEdges,
  pathStartId,
  pathEndId,
  showAllExtended,
  scale,
  pan,
  onTransformChange,
  onPersonClick,
  onEdgeClick,
  onCanvasTap,
}) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const pointersRef = useRef<Map<number, { x: number; y: number }>>(new Map());
  const dragRef = useRef<{ startX: number; startY: number; panX: number; panY: number; moved: boolean } | null>(null);
  const pinchRef = useRef<{ dist: number; scale: number; panX: number; panY: number; midX: number; midY: number } | null>(null);

  const personMap = new Map(persons.map((p) => [p.id, p]));
  const firstDeg = computeFirstDegreeComponents(persons, relationships);

  const centerX = (p: PositionedPerson) => p.posX + CARD_WIDTH / 2;
  const topY = (p: PositionedPerson) => p.posY;
  const avatarCenterY = (p: PositionedPerson) => p.posY + AVATAR_SIZE / 2;
  const avatarLeftX = (p: PositionedPerson) => centerX(p) - AVATAR_SIZE / 2;
  const avatarRightX = (p: PositionedPerson) => centerX(p) + AVATAR_SIZE / 2;

  const handleWheel = (e: React.WheelEvent) => {
    const rect = containerRef.current?.getBoundingClientRect();
    if (!rect) return;
    const cx = e.clientX - rect.left;
    const cy = e.clientY - rect.top;
    const factor = e.deltaY < 0 ? 1.12 : 0.89;
    const newScale = Math.min(10, Math.max(0.05, scale * factor));
    const ratio = newScale / scale;
    onTransformChange(newScale, {
      x: cx - (cx - pan.x) * ratio,
      y: cy - (cy - pan.y) * ratio,
    });
  };

  const handlePointerDown = (e: React.PointerEvent) => {
    pointersRef.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    if (pointersRef.current.size === 2) {
      dragRef.current = null;
      const pts = Array.from(pointersRef.current.values());
      const rect = containerRef.current?.getBoundingClientRect();
      const ox = rect?.left ?? 0;
      const oy = rect?.top ?? 0;
      const dist = Math.max(1, Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y));
      pinchRef.current = {
        dist,
        scale,
        panX: pan.x,
        panY: pan.y,
        midX: (pts[0].x + pts[1].x) / 2 - ox,
        midY: (pts[0].y + pts[1].y) / 2 - oy,
      };
      return;
    }
    if ((e.target as HTMLElement).closest('[data-node-card="true"]')) return;
    if ((e.target as HTMLElement).closest('[data-edge-hit="true"]')) return;
    dragRef.current = { startX: e.clientX, startY: e.clientY, panX: pan.x, panY: pan.y, moved: false };
    try {
      (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    } catch {
      // ignore if capture not supported
    }
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (pointersRef.current.has(e.pointerId)) {
      pointersRef.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    }
    if (pointersRef.current.size === 2 && pinchRef.current) {
      const pts = Array.from(pointersRef.current.values());
      const rect = containerRef.current?.getBoundingClientRect();
      const ox = rect?.left ?? 0;
      const oy = rect?.top ?? 0;
      const newDist = Math.max(1, Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y));
      const newMidX = (pts[0].x + pts[1].x) / 2 - ox;
      const newMidY = (pts[0].y + pts[1].y) / 2 - oy;
      const p0 = pinchRef.current;
      const newScale = Math.min(10, Math.max(0.05, p0.scale * (newDist / p0.dist)));
      const ratio = newScale / p0.scale;
      onTransformChange(newScale, {
        x: newMidX - (p0.midX - p0.panX) * ratio,
        y: newMidY - (p0.midY - p0.panY) * ratio,
      });
      return;
    }
    const d = dragRef.current;
    if (!d) return;
    const dx = e.clientX - d.startX;
    const dy = e.clientY - d.startY;
    if (Math.hypot(dx, dy) > 4) d.moved = true;
    onTransformChange(scale, { x: d.panX + dx, y: d.panY + dy });
  };

  const handlePointerUp = (e: React.PointerEvent) => {
    pointersRef.current.delete(e.pointerId);
    if (pointersRef.current.size < 2) {
      pinchRef.current = null;
    }
    const d = dragRef.current;
    dragRef.current = null;
    if (d && !d.moved) onCanvasTap();
  };

  const branchColors = ['var(--outline)', 'var(--secondary)', 'var(--tertiary)', 'var(--primary)'];

  // Build TREE mode SVG paths
  const renderTreeLines = () => {
    const partnerPairs = new Set<string>();
    const partnerEls: React.ReactNode[] = [];

    for (const rel of relationships) {
      if (rel.type !== 'PARTNERSHIP') continue;
      const from = personMap.get(rel.fromPersonId);
      const to = personMap.get(rel.toPersonId);
      if (!from || !to) continue;
      partnerPairs.add([from.id, to.id].sort().join('::'));
      const left = from.posX <= to.posX ? from : to;
      const right = from.posX <= to.posX ? to : from;
      const former = isFormerPartnership(rel.subType);
      const married = rel.subType === 'MARRIED';
      partnerEls.push(
        <line
          key={`part-${rel.id}`}
          x1={avatarRightX(left)}
          y1={avatarCenterY(left)}
          x2={avatarLeftX(right)}
          y2={avatarCenterY(right)}
          stroke={former ? 'var(--error)' : married ? 'var(--primary)' : 'var(--outline)'}
          strokeWidth={married ? 2.5 : 2}
          strokeDasharray={married || rel.subType === 'WIDOWED' ? undefined : '8 6'}
          strokeLinecap="round"
        />
      );
    }

    const childToParents = new Map<string, string[]>();
    for (const rel of relationships) {
      if (rel.type === 'PARENT_CHILD' && personMap.has(rel.fromPersonId) && personMap.has(rel.toPersonId)) {
        childToParents.set(rel.toPersonId, [...(childToParents.get(rel.toPersonId) ?? []), rel.fromPersonId]);
      }
    }

    const familyGroups = new Map<string, { parents: PositionedPerson[]; children: PositionedPerson[] }>();
    for (const [cid, pIds] of childToParents.entries()) {
      const child = personMap.get(cid)!;
      const sorted = Array.from(new Set(pIds)).sort();
      const key = sorted.join('::');
      if (!familyGroups.has(key)) {
        familyGroups.set(key, {
          parents: sorted.map((id) => personMap.get(id)!).filter(Boolean),
          children: [],
        });
      }
      familyGroups.get(key)!.children.push(child);
    }

    interface HSeg { key: string; y: number; x1: number; x2: number; color: string }
    interface VSeg { key: string; x: number; y1: number; y2: number; color: string }
    interface JDot { x: number; y: number; color: string }

    const hSegs: HSeg[] = [];
    const vSegs: VSeg[] = [];
    const jDots: JDot[] = [];
    const copEls: React.ReactNode[] = [];

    const adjustBusYForCards = (y: number, minX: number, maxX: number, familyIds: Set<string>): number => {
      let curY = y;
      for (let pass = 0; pass < 4; pass++) {
        const blocker = persons.find((p) => {
          if (familyIds.has(p.id)) return false;
          const left = p.posX - 6;
          const right = p.posX + CARD_WIDTH + 6;
          const top = p.posY - 6;
          const bottom = p.posY + CARD_HEIGHT + 6;
          return maxX > left && minX < right && curY >= top && curY <= bottom;
        });
        if (!blocker) break;
        const above = blocker.posY - 12;
        const below = blocker.posY + CARD_HEIGHT + 12;
        curY = Math.abs(curY - above) <= Math.abs(curY - below) ? above : below;
      }
      return curY;
    };

    const addVerticalAvoidingCards = (
      key: string,
      x: number,
      yStart: number,
      yEnd: number,
      color: string,
      familyIds: Set<string>
    ) => {
      const yMin = Math.min(yStart, yEnd);
      const yMax = Math.max(yStart, yEnd);
      const blockers = persons.filter((p) => {
        if (familyIds.has(p.id)) return false;
        const left = p.posX - 4;
        const right = p.posX + CARD_WIDTH + 4;
        const top = p.posY - 4;
        const bottom = p.posY + CARD_HEIGHT + 4;
        return x >= left && x <= right && yMax > top && yMin < bottom;
      });
      if (blockers.length === 0) {
        vSegs.push({ key, x, y1: yMin, y2: yMax, color });
        return;
      }
      const b = blockers[0];
      const detourX = Math.abs(x - (b.posX - 14)) <= Math.abs(x - (b.posX + CARD_WIDTH + 14))
        ? b.posX - 14
        : b.posX + CARD_WIDTH + 14;
      const topClear = Math.max(yMin, b.posY - 12);
      const botClear = Math.min(yMax, b.posY + CARD_HEIGHT + 12);
      if (topClear > yMin) vSegs.push({ key, x, y1: yMin, y2: topClear, color });
      hSegs.push({ key, y: topClear, x1: Math.min(x, detourX), x2: Math.max(x, detourX), color });
      vSegs.push({ key, x: detourX, y1: topClear, y2: botClear, color });
      hSegs.push({ key, y: botClear, x1: Math.min(x, detourX), x2: Math.max(x, detourX), color });
      if (yMax > botClear) vSegs.push({ key, x, y1: botClear, y2: yMax, color });
    };

    const usedLanesByBand = new Map<number, [number, number][]>();
    let specIdx = 0;

    for (const [key, group] of familyGroups.entries()) {
      const { parents, children } = group;
      if (parents.length === 0 || children.length === 0) continue;
      const color = branchColors[specIdx % branchColors.length];
      specIdx++;
      const familyIds = new Set<string>([...parents.map((p) => p.id), ...children.map((c) => c.id)]);

      let stemX = 0;
      let stemY = 0;
      if (parents.length >= 2) {
        const [p1, p2] = parents;
        stemX = (centerX(p1) + centerX(p2)) / 2;
        const sameRow = Math.abs(p1.posY - p2.posY) < 10;
        if (sameRow && !partnerPairs.has([p1.id, p2.id].sort().join('::'))) {
          const left = p1.posX <= p2.posX ? p1 : p2;
          const right = p1.posX <= p2.posX ? p2 : p1;
          copEls.push(
            <line
              key={`cop-${key}`}
              x1={avatarRightX(left)}
              y1={avatarCenterY(left)}
              x2={avatarLeftX(right)}
              y2={avatarCenterY(right)}
              stroke="var(--outline)"
              strokeOpacity={0.45}
              strokeWidth={1.6}
              strokeDasharray="5 6"
            />
          );
        }
        stemY = sameRow ? avatarCenterY(p1) : Math.max(topY(p1), topY(p2)) + CARD_HEIGHT;
        if (sameRow) {
          jDots.push({ x: stemX, y: stemY, color });
        }
      } else {
        stemX = centerX(parents[0]);
        stemY = topY(parents[0]) + CARD_HEIGHT - 4;
      }

      const minChildTopY = Math.min(...children.map((c) => topY(c)));
      if (minChildTopY <= stemY + 8) {
        for (const ch of children) {
          const cx = centerX(ch);
          const cy = topY(ch);
          const midX = (stemX + cx) / 2;
          const bridgeY = cy - 16;
          hSegs.push({ key, y: stemY, x1: Math.min(stemX, midX), x2: Math.max(stemX, midX), color });
          addVerticalAvoidingCards(key, midX, stemY, bridgeY, color, familyIds);
          hSegs.push({ key, y: bridgeY, x1: Math.min(midX, cx), x2: Math.max(midX, cx), color });
          vSegs.push({ key, x: cx, y1: bridgeY, y2: cy, color });
        }
      } else {
        const childXs = children.map((c) => centerX(c));
        const minX = Math.min(stemX, ...childXs);
        const maxX = Math.max(stemX, ...childXs);
        const bandKey = Math.round(minChildTopY / 20);
        let lane = 0;
        while (true) {
          const lk = bandKey * 100 + lane;
          const occ = usedLanesByBand.get(lk) ?? [];
          if (!occ.some(([a, b]) => minX <= b + 8 && maxX >= a - 8)) {
            occ.push([minX, maxX]);
            usedLanesByBand.set(lk, occ);
            break;
          }
          lane++;
        }
        const rawBusY = Math.min(minChildTopY - 10, Math.max(stemY + 10, minChildTopY - VERTICAL_GAP * 0.3 - lane * 12));
        const busY = adjustBusYForCards(rawBusY, minX, maxX, familyIds);

        const hasBus = Math.abs(maxX - minX) > 1;
        if (hasBus) {
          hSegs.push({ key, y: busY, x1: minX, x2: maxX, color });
          const stemIsInterior = stemX > minX + 2 && stemX < maxX - 2;
          const stemMeetsChild = childXs.some((cx) => Math.abs(cx - stemX) <= 2);
          if (stemIsInterior || stemMeetsChild) {
            jDots.push({ x: stemX, y: busY, color });
          }
        }
        addVerticalAvoidingCards(key, stemX, stemY, busY, color, familyIds);
        for (const ch of children) {
          const cx = centerX(ch);
          if (hasBus && cx > minX + 2 && cx < maxX - 2 && Math.abs(cx - stemX) > 2) {
            jDots.push({ x: cx, y: busY, color });
          }
          addVerticalAvoidingCards(key, cx, busY, topY(ch), color, familyIds);
        }
      }
    }

    const hEls = hSegs.map((h, i) => (
      <line
        key={`h-${i}`}
        x1={h.x1}
        y1={h.y}
        x2={h.x2}
        y2={h.y}
        stroke={h.color}
        strokeWidth={2}
        strokeLinecap="round"
      />
    ));

    // Render vertical segments with semicircle bridge-hop arcs at unconnected horizontal crossings
    const hopR = 7;
    const vEls = vSegs.map((v, i) => {
      const crossings = hSegs
        .filter((h) => h.key !== v.key && v.x > h.x1 + 6 && v.x < h.x2 - 6 && h.y > v.y1 + hopR + 2 && h.y < v.y2 - hopR - 2)
        .map((h) => h.y)
        .sort((a, b) => a - b);

      if (crossings.length === 0) {
        return (
          <line
            key={`v-${i}`}
            x1={v.x}
            y1={v.y1}
            x2={v.x}
            y2={v.y2}
            stroke={v.color}
            strokeWidth={2}
            strokeLinecap="round"
          />
        );
      }

      const clusters: Array<[number, number]> = [];
      for (const cy of crossings) {
        const last = clusters[clusters.length - 1];
        if (last && cy - last[1] <= hopR * 2.6) {
          last[1] = cy;
        } else {
          clusters.push([cy, cy]);
        }
      }

      let d = `M ${v.x} ${v.y1}`;
      for (const [cStart, cEnd] of clusters) {
        const topArc = cStart - hopR;
        const botArc = cEnd + hopR;
        const r = (botArc - topArc) / 2;
        d += ` L ${v.x} ${topArc} A ${r} ${r} 0 0 1 ${v.x} ${botArc}`;
      }
      d += ` L ${v.x} ${v.y2}`;
      return (
        <path
          key={`v-${i}`}
          d={d}
          fill="none"
          stroke={v.color}
          strokeWidth={2}
          strokeLinecap="round"
        />
      );
    });

    const dotEls = jDots.map((d, i) => (
      <circle key={`jd-${i}`} cx={d.x} cy={d.y} r={4} fill={d.color} />
    ));

    const visibleExtended = relationships.filter((rel) => {
      if (rel.type !== 'EXTENDED') return false;
      const sameFirst = firstDeg.get(rel.fromPersonId) !== undefined && firstDeg.get(rel.fromPersonId) === firstDeg.get(rel.toPersonId);
      return !sameFirst || showAllExtended;
    });

    const extEls = visibleExtended.map((rel) => {
      const from = personMap.get(rel.fromPersonId);
      const to = personMap.get(rel.toPersonId);
      if (!from || !to) return null;
      const x1 = centerX(from);
      const y1 = topY(from);
      const x2 = centerX(to);
      const y2 = topY(to);
      const minX = Math.min(x1, x2);
      const maxX = Math.max(x1, x2);
      const interveningTop = persons
        .filter((p) => p.id !== from.id && p.id !== to.id && centerX(p) >= minX - 20 && centerX(p) <= maxX + 20)
        .reduce((acc, p) => Math.min(acc, topY(p)), Math.min(y1, y2));
      const lift = Math.min(140, 44 + Math.abs(x2 - x1) * 0.12);
      const ctrlX = (x1 + x2) / 2;
      const ctrlY = Math.min(Math.min(y1, y2) - lift, interveningTop - 48);
      const apexY = 0.25 * y1 + 0.5 * ctrlY + 0.25 * y2;
      const label = formatExtendedLabel(rel, to.gender, true);
      return (
        <g key={`ext-${rel.id}`}>
          <path
            d={`M ${x1} ${y1} Q ${ctrlX} ${ctrlY} ${x2} ${y2}`}
            fill="none"
            stroke="var(--tertiary)"
            strokeOpacity={0.8}
            strokeWidth={2}
            strokeDasharray="6 7"
            strokeLinecap="round"
          />
          <foreignObject x={ctrlX - 50} y={apexY - 12} width={100} height={24}>
            <div
              style={{
                display: 'inline-block',
                background: 'var(--tertiary-container)',
                color: 'var(--on-tertiary-container)',
                fontSize: 11,
                fontWeight: 600,
                padding: '2px 8px',
                borderRadius: 10,
                whiteSpace: 'nowrap',
              }}
            >
              {label}
            </div>
          </foreignObject>
        </g>
      );
    });

    return [...partnerEls, ...copEls, ...hEls, ...vEls, ...dotEls, ...extEls];
  };

  const renderMindmapLines = () => {
    const hasPath = highlightedPathNodes.size > 0;
    return mindmapEdges.map((edge, idx) => {
      const from = personMap.get(edge.fromId);
      const to = personMap.get(edge.toId);
      if (!from || !to) return null;
      const x1 = centerX(from);
      const y1 = avatarCenterY(from);
      const x2 = centerX(to);
      const y2 = avatarCenterY(to);
      const isOnPath = highlightedPathEdges.has(edgeKey(edge.fromId, edge.toId));
      const isSel =
        selectedEdge &&
        ((selectedEdge.fromId === edge.fromId && selectedEdge.toId === edge.toId) ||
          (selectedEdge.fromId === edge.toId && selectedEdge.toId === edge.fromId));

      const baseColor = edge.isDashed ? 'var(--tertiary)' : branchColors[idx % branchColors.length];
      const stroke = isOnPath || isSel ? 'var(--primary)' : baseColor;
      const opacity = isOnPath || isSel ? 1 : hasPath ? 0.14 : 0.82;
      const width = isOnPath ? 4.2 : isSel ? 3.8 : 2.2;

      let d = '';
      if (viewMode === 'MINDMAP_HORIZONTAL') {
        const midX = (x1 + x2) / 2;
        d = `M ${x1} ${y1} C ${midX} ${y1}, ${midX} ${y2}, ${x2} ${y2}`;
      } else {
        const midX = (x1 + x2) / 2;
        const midY = (y1 + y2) / 2;
        const cx = midX - (y2 - y1) * 0.08;
        const cy = midY + (x2 - x1) * 0.08;
        d = `M ${x1} ${y1} Q ${cx} ${cy} ${x2} ${y2}`;
      }

      const lx = x1 * 0.42 + x2 * 0.58;
      const ly = y1 * 0.42 + y2 * 0.58;

      return (
        <g key={`me-${edge.fromId}-${edge.toId}-${idx}`} style={{ cursor: 'pointer' }}>
          {(isOnPath || isSel) && (
            <path d={d} fill="none" stroke="var(--primary)" strokeOpacity={0.25} strokeWidth={width + 5} strokeLinecap="round" />
          )}
          <path
            d={d}
            fill="none"
            stroke={stroke}
            strokeOpacity={opacity}
            strokeWidth={width}
            strokeDasharray={edge.isDashed && !isOnPath ? '9 7' : undefined}
            strokeLinecap="round"
          />
          {/* Wide invisible hit target for easy clicking */}
          <path
            data-edge-hit="true"
            d={d}
            fill="none"
            stroke="transparent"
            strokeWidth={18}
            onClick={(ev) => {
              ev.stopPropagation();
              onEdgeClick(edge);
            }}
          />
          {edge.label && (
            <foreignObject x={lx - 48} y={ly - 12} width={96} height={24} style={{ opacity: hasPath && !isOnPath ? 0.2 : 1 }}>
              <div
                data-edge-hit="true"
                onClick={(ev) => {
                  ev.stopPropagation();
                  onEdgeClick(edge);
                }}
                style={{
                  display: 'inline-block',
                  background: isOnPath ? 'var(--primary-container)' : 'var(--secondary-container)',
                  color: isOnPath ? 'var(--on-primary-container)' : 'var(--text)',
                  fontSize: 11,
                  fontWeight: 600,
                  padding: '2px 8px',
                  borderRadius: 10,
                  whiteSpace: 'nowrap',
                  cursor: 'pointer',
                }}
              >
                {edge.label}
              </div>
            </foreignObject>
          )}
        </g>
      );
    });
  };

  const hasActivePath = viewMode !== 'TREE' && highlightedPathNodes.size > 0;

  return (
    <div
      ref={containerRef}
      onWheel={handleWheel}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerUp}
      style={{
        position: 'relative',
        width: '100%',
        height: '100%',
        overflow: 'hidden',
        touchAction: 'none',
        cursor: 'grab',
      }}
    >
      <div
        style={{
          position: 'absolute',
          left: 0,
          top: 0,
          transformOrigin: '0 0',
          transform: `translate(${pan.x}px, ${pan.y}px) scale(${scale})`,
        }}
      >
        <svg
          width={1}
          height={1}
          style={{ position: 'absolute', left: 0, top: 0, overflow: 'visible', pointerEvents: 'auto' }}
        >
          {viewMode === 'TREE' ? renderTreeLines() : renderMindmapLines()}
        </svg>

        {persons.map((person) => {
          const isPathEnd = viewMode !== 'TREE' && (person.id === pathStartId || person.id === pathEndId);
          const isInPath = viewMode !== 'TREE' && highlightedPathNodes.has(person.id);
          const isSelected =
            person.id === selectedPersonId ||
            isPathEnd ||
            isInPath ||
            (viewMode === 'MINDMAP_FOCUS' && person.id === focusPersonId);
          const opacity = hasActivePath && !isInPath && !isPathEnd ? 0.22 : 1;
          const photo = portraits.get(person.id);
          const initials = `${person.firstName.trim()[0] ?? ''}${person.lastName.trim()[0] ?? ''}`.toUpperCase() || '?';
          const life = displayLifeSpan(person);

          return (
            <div
              key={person.id}
              data-node-card="true"
              onClick={(e) => {
                e.stopPropagation();
                onPersonClick(person);
              }}
              style={{
                position: 'absolute',
                left: person.posX,
                top: person.posY,
                width: CARD_WIDTH,
                height: CARD_HEIGHT,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                padding: '0 4px',
                cursor: 'pointer',
                opacity,
                userSelect: 'none',
              }}
            >
              <div
                style={{
                  width: AVATAR_SIZE,
                  height: AVATAR_SIZE,
                  borderRadius: '50%',
                  background: isSelected ? 'var(--primary-container)' : 'var(--surface-high)',
                  border: `${isSelected ? 3 : 2}px solid ${isSelected ? 'var(--primary)' : 'var(--outline)'}`,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  overflow: 'hidden',
                  fontWeight: 700,
                  fontSize: 20,
                  color: isSelected ? 'var(--on-primary-container)' : 'var(--text)',
                }}
              >
                {photo ? (
                  <img src={photo} alt={fullNameOf(person)} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                ) : (
                  initials
                )}
              </div>
              <div
                style={{
                  marginTop: 6,
                  fontSize: 13,
                  fontWeight: isSelected ? 700 : 600,
                  color: isSelected ? 'var(--primary)' : 'var(--text)',
                  textAlign: 'center',
                  lineHeight: '16px',
                  maxWidth: CARD_WIDTH - 8,
                  overflow: 'hidden',
                  display: '-webkit-box',
                  WebkitLineClamp: 2,
                  WebkitBoxOrient: 'vertical',
                }}
              >
                {fullNameOf(person)}
              </div>
              {life && (
                <div style={{ fontSize: 11, color: 'var(--text-muted)', textAlign: 'center', marginTop: 2 }}>{life}</div>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
};
