import React, { useEffect, useMemo, useState } from 'react';
import { GoogleAuthProvider, User, onAuthStateChanged, signInWithPopup, signOut } from 'firebase/auth';
import {
  collection,
  deleteDoc,
  doc,
  onSnapshot,
  setDoc,
} from 'firebase/firestore';
import {
  ArrowLeftRight,
  ChevronLeft,
  ChevronRight,
  Crosshair,
  GitCommitHorizontal,
  LogIn,
  LogOut,
  Moon,
  Network,
  Plus,
  RotateCcw,
  Search,
  Shield,
  Sun,
  Trash2,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { AccessManagerModal } from './components/AccessManagerModal';
import { FamilyCanvas } from './components/FamilyCanvas';
import { PersonDetailModal } from './components/PersonDetailModal';
import { PersonEditorModal } from './components/PersonEditorModal';
import { auth, db, googleProvider, handleFirestoreError, OperationType } from './firebase';
import { CARD_HEIGHT, CARD_WIDTH } from './layout/autoLayout';
import { computeMindmapLayout, findShortestPath, MindmapEdge } from './layout/mindmapLayout';
import { findRedundantExtendedRelationshipIds } from './layout/relationshipResolver';
import {
  CanvasViewMode,
  FamilyMember,
  fullNameOf,
  Person,
  PositionedPerson,
  Relationship,
  RelationshipType,
  UserRole,
} from './types';
import { DEFAULT_TREE_RULES, EMPTY_MANUAL_ORDER, ManualLayoutOrder } from './types/treeRules';

const VIEW_MODES: { id: CanvasViewMode; label: string }[] = [
  { id: 'TREE', label: 'Stammbaum' },
  { id: 'MINDMAP_NETWORK', label: 'Netz' },
];

export default function App() {
  const [user, setUser] = useState<User | null>(null);
  const [authReady, setAuthReady] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);

  const [persons, setPersons] = useState<Person[]>([]);
  const [relationships, setRelationships] = useState<Relationship[]>([]);
  const [portraits, setPortraits] = useState<Map<string, string>>(new Map());
  const [members, setMembers] = useState<FamilyMember[]>([]);
  const [ownMember, setOwnMember] = useState<FamilyMember | null>(null);
  const [accessDenied, setAccessDenied] = useState(false);

  const [viewMode, setViewMode] = useState<CanvasViewMode>('TREE');
  const [focusPersonId, setFocusPersonId] = useState<string | null>(null);
  const [selectedPersonId, setSelectedPersonId] = useState<string | null>(null);
  const [selectedEdge, setSelectedEdge] = useState<MindmapEdge | null>(null);

  const [pathMode, setPathMode] = useState(false);
  const [pathStartId, setPathStartId] = useState<string | null>(null);
  const [pathEndId, setPathEndId] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const [darkMode, setDarkMode] = useState(() => window.matchMedia?.('(prefers-color-scheme: dark)').matches ?? false);

  const [editingPerson, setEditingPerson] = useState<Person | null | undefined>(undefined);
  const [showAccessModal, setShowAccessModal] = useState(false);
  const [manualOrder, setManualOrder] = useState<ManualLayoutOrder>(() => {
    try {
      const saved = localStorage.getItem('stammbaum_manual_order_v1');
      if (saved) return { ...EMPTY_MANUAL_ORDER, ...JSON.parse(saved) };
    } catch {}
    return EMPTY_MANUAL_ORDER;
  });
  const [sortMode, setSortMode] = useState(false);
  const [sortSelectedId, setSortSelectedId] = useState<string | null>(null);

  useEffect(() => {
    try {
      localStorage.setItem('stammbaum_manual_order_v1', JSON.stringify(manualOrder));
    } catch {}
  }, [manualOrder]);

  const [scale, setScale] = useState(1);
  const [pan, setPan] = useState({ x: 180, y: 180 });

  useEffect(() => {
    document.documentElement.setAttribute('data-theme', darkMode ? 'dark' : 'light');
  }, [darkMode]);

  useEffect(() => {
    return onAuthStateChanged(auth, (u) => {
      setUser(u);
      setAuthReady(true);
      setAccessDenied(false);
      if (!u) {
        setPersons([]);
        setRelationships([]);
        setPortraits(new Map());
        setMembers([]);
        setOwnMember(null);
      }
    });
  }, []);

  const userEmail = user?.email?.toLowerCase() ?? '';
  const currentRole: UserRole =
    userEmail === 'egrensemann@gmail.com'
      ? 'admin'
      : ownMember?.role ?? 'viewer';
  const canEdit = currentRole === 'admin' || currentRole === 'editor';
  const isAdmin = currentRole === 'admin';

  useEffect(() => {
    if (!user) return;
    const unsubPersons = onSnapshot(
      collection(db, 'persons'),
      (snap) => {
        setAccessDenied(false);
        setPersons(snap.docs.map((d) => d.data() as Person));
      },
      (err) => {
        if (err.message.toLowerCase().includes('permission')) {
          setAccessDenied(true);
        } else {
          handleFirestoreError(err, OperationType.LIST, 'persons');
        }
      }
    );
    const unsubRels = onSnapshot(
      collection(db, 'relationships'),
      (snap) => setRelationships(snap.docs.map((d) => d.data() as Relationship)),
      (err) => {
        if (!err.message.toLowerCase().includes('permission')) {
          handleFirestoreError(err, OperationType.LIST, 'relationships');
        }
      }
    );
    const unsubPortraits = onSnapshot(
      collection(db, 'portraits'),
      (snap) => {
        const next = new Map<string, string>();
        snap.docs.forEach((d) => {
          const data = d.data() as { personId: string; dataUrl: string };
          if (data.dataUrl) next.set(data.personId, data.dataUrl);
        });
        setPortraits(next);
      },
      () => {}
    );
    const unsubManualOrder = onSnapshot(
      doc(db, 'treeConfig', 'manualOrder'),
      (snap) => {
        if (snap.exists()) {
          const data = snap.data() as Partial<ManualLayoutOrder>;
          setManualOrder({
            siblingRank: data.siblingRank ?? {},
            coupleOrder: data.coupleOrder ?? {},
          });
        }
      },
      () => {}
    );
    const unsubOwnMember = userEmail
      ? onSnapshot(
          doc(db, 'familyMembers', userEmail),
          (snap) => setOwnMember(snap.exists() ? (snap.data() as FamilyMember) : null),
          () => setOwnMember(null)
        )
      : () => {};

    return () => {
      unsubPersons();
      unsubRels();
      unsubPortraits();
      unsubManualOrder();
      unsubOwnMember();
    };
  }, [user, userEmail]);

  useEffect(() => {
    if (!user || !isAdmin) {
      setMembers([]);
      return;
    }
    return onSnapshot(
      collection(db, 'familyMembers'),
      (snap) => setMembers(snap.docs.map((d) => d.data() as FamilyMember)),
      (err) => handleFirestoreError(err, OperationType.LIST, 'familyMembers')
    );
  }, [user, isAdmin]);

  const layoutResult = useMemo(
    () => computeMindmapLayout(viewMode, focusPersonId, persons, relationships, DEFAULT_TREE_RULES, manualOrder),
    [viewMode, focusPersonId, persons, relationships, manualOrder]
  );

  const pathResult = useMemo(() => {
    if (viewMode === 'TREE' || !pathStartId || !pathEndId) return null;
    return findShortestPath(pathStartId, pathEndId, relationships, layoutResult.edges);
  }, [viewMode, pathStartId, pathEndId, relationships, layoutResult.edges]);

  const fitToScreen = (list: PositionedPerson[] = layoutResult.persons) => {
    if (list.length === 0) return;
    const minX = Math.min(...list.map((p) => p.posX));
    const maxX = Math.max(...list.map((p) => p.posX + CARD_WIDTH));
    const minY = Math.min(...list.map((p) => p.posY));
    const maxY = Math.max(...list.map((p) => p.posY + CARD_HEIGHT));
    const w = Math.max(1, maxX - minX);
    const h = Math.max(1, maxY - minY);
    const vw = window.innerWidth - 96;
    const vh = window.innerHeight - 160;
    const s = Math.min(1.2, Math.max(0.08, Math.min(vw / w, vh / h)));
    setScale(s);
    setPan({
      x: window.innerWidth / 2 - ((minX + maxX) / 2) * s,
      y: window.innerHeight / 2 - ((minY + maxY) / 2) * s + 30,
    });
  };

  useEffect(() => {
    if (layoutResult.persons.length > 0) fitToScreen(layoutResult.persons);
  }, [viewMode, layoutResult.focusId, persons.length === 0]);

  const isAndroidAuth = typeof window !== 'undefined' && new URLSearchParams(window.location.search).get('android_auth') === '1';

  const handleSignIn = async () => {
    setAuthError(null);
    try {
      const res = await signInWithPopup(auth, googleProvider);
      if (isAndroidAuth) {
        const cred = GoogleAuthProvider.credentialFromResult(res);
        if (cred?.idToken) {
          window.location.href = `stammbaum://auth?idToken=${encodeURIComponent(cred.idToken)}`;
        }
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : String(err);
      setAuthError(msg);
    }
  };

  const handleSavePerson = async (
    personData: Omit<Person, 'updatedAt'>,
    photoDataUrl?: string | null,
    newRel?: { targetId: string; type: RelationshipType; subType?: string; asParentOfExisting?: boolean }
  ) => {
    if (!user) return;
    const now = Date.now();
    try {
      await setDoc(doc(db, 'persons', personData.id), {
        ...personData,
        updatedAt: now,
        updatedByUid: user.uid,
      });
      if (photoDataUrl) {
        await setDoc(doc(db, 'portraits', personData.id), {
          personId: personData.id,
          dataUrl: photoDataUrl,
          updatedAt: now,
          updatedByUid: user.uid,
        });
      } else if (photoDataUrl === null) {
        await deleteDoc(doc(db, 'portraits', personData.id));
      }
      if (newRel) {
        const relId = crypto.randomUUID();
        const fromId =
          newRel.type === 'PARENT_CHILD' && !newRel.asParentOfExisting ? newRel.targetId : personData.id;
        const toId =
          newRel.type === 'PARENT_CHILD' && !newRel.asParentOfExisting ? personData.id : newRel.targetId;
        await setDoc(doc(db, 'relationships', relId), {
          id: relId,
          fromPersonId: fromId,
          toPersonId: toId,
          type: newRel.type,
          subType: newRel.subType ?? null,
          createdAt: now,
          updatedByUid: user.uid,
        });
      }
    } catch (err) {
      handleFirestoreError(err, OperationType.WRITE, `persons/${personData.id}`);
    }
  };

  const handleDeletePerson = async (person: Person) => {
    try {
      const relsToDelete = relationships.filter(
        (r) => r.fromPersonId === person.id || r.toPersonId === person.id
      );
      await Promise.all(relsToDelete.map((r) => deleteDoc(doc(db, 'relationships', r.id))));
      await deleteDoc(doc(db, 'portraits', person.id));
      await deleteDoc(doc(db, 'persons', person.id));
      setSelectedPersonId(null);
    } catch (err) {
      handleFirestoreError(err, OperationType.DELETE, `persons/${person.id}`);
    }
  };

  const handleDeleteRelationship = async (relId: string) => {
    try {
      await deleteDoc(doc(db, 'relationships', relId));
      setSelectedEdge(null);
    } catch (err) {
      handleFirestoreError(err, OperationType.DELETE, `relationships/${relId}`);
    }
  };

  const searchResults = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return [];
    return persons.filter(
      (p) =>
        fullNameOf(p).toLowerCase().includes(q) ||
        (p.birthName ?? '').toLowerCase().includes(q)
    );
  }, [search, persons]);

  const selectedPerson = persons.find((p) => p.id === selectedPersonId) ?? null;

  if (!authReady) {
    return (
      <div style={{ display: 'flex', height: '100%', alignItems: 'center', justifyContent: 'center' }}>
        Laden…
      </div>
    );
  }

  if (!user) {
    const inIframe = typeof window !== 'undefined' && window.self !== window.top;
    return (
      <div style={{ display: 'flex', height: '100%', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
        <div className="modal-card" style={{ maxWidth: 420, textAlign: 'center' }}>
          <h1 style={{ marginTop: 0, fontSize: 24 }}>Stammbaum</h1>
          <p style={{ color: 'var(--text-muted)', fontSize: 14 }}>
            Melde dich mit deinem freigegebenen Google-Konto an, um den gemeinsamen Familienstammbaum anzusehen oder zu bearbeiten.
          </p>
          <button className="btn primary" onClick={handleSignIn} style={{ width: '100%', marginTop: 12, padding: '12px 18px' }}>
            <LogIn size={18} /> Mit Google anmelden
          </button>
          {(inIframe || authError) && (
            <div style={{ marginTop: 12, fontSize: 13 }}>
              {authError && <div style={{ color: 'var(--error)', marginBottom: 8 }}>{authError}</div>}
              <a
                href={window.location.href}
                target="_blank"
                rel="noopener noreferrer"
                style={{ color: 'var(--primary)', fontWeight: 600 }}
              >
                Im Browser öffnen zum Anmelden
              </a>
            </div>
          )}
        </div>
      </div>
    );
  }

  if (accessDenied) {
    return (
      <div style={{ display: 'flex', height: '100%', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
        <div className="modal-card" style={{ maxWidth: 440, textAlign: 'center' }}>
          <h2 style={{ marginTop: 0 }}>Kein Zugriff</h2>
          <p style={{ color: 'var(--text-muted)', fontSize: 14 }}>
            Das Konto <strong>{user.email}</strong> ist noch nicht für diesen Stammbaum freigegeben. Bitte den Administrator, deine E-Mail-Adresse hinzuzufügen.
          </p>
          <button className="btn" onClick={() => signOut(auth)} style={{ marginTop: 10 }}>
            <LogOut size={16} /> Abmelden
          </button>
        </div>
      </div>
    );
  }

  const personById = new Map(persons.map((p) => [p.id, p]));
  const positionedById = new Map(layoutResult.persons.map((p) => [p.id, p]));

  const getSiblingsVisual = (personId: string): PositionedPerson[] => {
    const parentIds = new Set(
      relationships
        .filter((r) => r.type === 'PARENT_CHILD' && r.toPersonId === personId)
        .map((r) => r.fromPersonId)
    );
    if (parentIds.size === 0) return [];
    const siblingIds = new Set<string>();
    for (const r of relationships) {
      if (r.type === 'PARENT_CHILD' && parentIds.has(r.fromPersonId)) {
        siblingIds.add(r.toPersonId);
      }
    }
    return Array.from(siblingIds)
      .map((id) => positionedById.get(id))
      .filter((p): p is PositionedPerson => Boolean(p))
      .sort((a, b) => a.posX - b.posX);
  };

  const getPartnerVisual = (personId: string): PositionedPerson | null => {
    const pPt = positionedById.get(personId);
    if (!pPt) return null;
    const partnerIds = new Set<string>();
    for (const r of relationships) {
      if (r.type === 'PARTNERSHIP') {
        if (r.fromPersonId === personId) partnerIds.add(r.toPersonId);
        if (r.toPersonId === personId) partnerIds.add(r.fromPersonId);
      }
    }
    for (const r of relationships) {
      if (r.type === 'PARENT_CHILD' && r.fromPersonId === personId) {
        for (const r2 of relationships) {
          if (r2.type === 'PARENT_CHILD' && r2.toPersonId === r.toPersonId && r2.fromPersonId !== personId) {
            partnerIds.add(r2.fromPersonId);
          }
        }
      }
    }
    const candidates = Array.from(partnerIds)
      .map((id) => positionedById.get(id))
      .filter((q): q is PositionedPerson => Boolean(q))
      .filter((q) => Math.abs(q.posY - pPt.posY) < 12)
      .sort((a, b) => Math.abs(a.posX - pPt.posX) - Math.abs(b.posX - pPt.posX));
    return candidates[0] ?? null;
  };

  const saveManualOrder = (next: ManualLayoutOrder) => {
    setManualOrder(next);
    if (canEdit && user) {
      setDoc(doc(db, 'treeConfig', 'manualOrder'), {
        siblingRank: next.siblingRank,
        coupleOrder: next.coupleOrder,
        updatedAt: Date.now(),
        updatedByUid: user.uid,
      }).catch(() => {});
    }
  };

  const moveSibling = (personId: string, dir: -1 | 1) => {
    const sibs = getSiblingsVisual(personId);
    const idx = sibs.findIndex((s) => s.id === personId);
    const targetIdx = idx + dir;
    if (idx < 0 || targetIdx < 0 || targetIdx >= sibs.length) return;
    const nextOrder = [...sibs];
    [nextOrder[idx], nextOrder[targetIdx]] = [nextOrder[targetIdx], nextOrder[idx]];
    const nextRank = { ...manualOrder.siblingRank };
    nextOrder.forEach((s, i) => {
      nextRank[s.id] = (i + 1) * 10;
    });
    saveManualOrder({ ...manualOrder, siblingRank: nextRank });
  };

  const flipCouple = (personId: string) => {
    const p = positionedById.get(personId);
    const partner = getPartnerVisual(personId);
    if (!p || !partner) return;
    const pairKey = [p.id, partner.id].sort().join('::');
    const newOrder: [string, string] = p.posX <= partner.posX ? [partner.id, p.id] : [p.id, partner.id];
    saveManualOrder({
      ...manualOrder,
      coupleOrder: { ...manualOrder.coupleOrder, [pairKey]: newOrder },
    });
  };

  const sortSelectedSiblings = sortSelectedId ? getSiblingsVisual(sortSelectedId) : [];
  const sortSelectedSibIdx = sortSelectedId ? sortSelectedSiblings.findIndex((s) => s.id === sortSelectedId) : -1;
  const sortSelectedPartner = sortSelectedId ? getPartnerVisual(sortSelectedId) : null;

  return (
    <div style={{ width: '100%', height: '100%', position: 'relative' }}>
      <FamilyCanvas
        persons={layoutResult.persons}
        relationships={relationships}
        portraits={portraits}
        viewMode={viewMode}
        mindmapEdges={layoutResult.edges}
        selectedPersonId={sortMode && viewMode === 'TREE' ? sortSelectedId : selectedPersonId}
        focusPersonId={layoutResult.focusId}
        selectedEdge={selectedEdge}
        highlightedPathNodes={new Set(pathResult?.nodeIds ?? [])}
        highlightedPathEdges={pathResult?.edgePairs ?? new Set()}
        pathStartId={pathStartId}
        pathEndId={pathEndId}
        showAllExtended={false}
        rules={DEFAULT_TREE_RULES}
        scale={scale}
        pan={pan}
        onTransformChange={(s, p) => {
          setScale(s);
          setPan(p);
        }}
        onPersonClick={(p) => {
          setSelectedEdge(null);
          if (sortMode && viewMode === 'TREE') {
            setSortSelectedId(p.id);
          } else if (pathMode && viewMode !== 'TREE') {
            if (!pathStartId || (pathEndId && p.id !== pathStartId)) {
              setPathStartId(p.id);
              setPathEndId(null);
            } else if (p.id !== pathStartId) {
              setPathEndId(p.id);
            }
          } else {
            setSelectedPersonId(p.id);
            if (!focusPersonId) setFocusPersonId(p.id);
          }
        }}
        onEdgeClick={(edge) => setSelectedEdge(edge)}
        onCanvasTap={() => setSelectedEdge(null)}
      />

      {/* Top Search & View Switcher */}
      <div className="top-bar">
        <div className="search-pill">
          <Search size={18} color="var(--text-muted)" />
          <input
            placeholder={`Person suchen (${persons.length})…`}
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          {search && (
            <button className="icon-btn" onClick={() => setSearch('')}>
              <X size={16} />
            </button>
          )}
          <button className="icon-btn" title="Design wechseln" onClick={() => setDarkMode(!darkMode)}>
            {darkMode ? <Sun size={18} /> : <Moon size={18} />}
          </button>
          {isAdmin && (
            <button className="icon-btn" title="Familien-Freigaben" onClick={() => setShowAccessModal(true)}>
              <Shield size={18} />
            </button>
          )}
          <button className="icon-btn" title={`Abmelden (${user.email})`} onClick={() => signOut(auth)}>
            <LogOut size={18} />
          </button>
        </div>

        {searchResults.length > 0 ? (
          <div
            style={{
              background: 'var(--surface-high)',
              borderRadius: 18,
              border: '1px solid var(--outline-variant)',
              boxShadow: 'var(--shadow)',
              maxHeight: 240,
              overflowY: 'auto',
            }}
          >
            {searchResults.map((p) => (
              <div
                key={p.id}
                onClick={() => {
                  setSearch('');
                  setSelectedPersonId(p.id);
                  const pos = layoutResult.persons.find((x) => x.id === p.id);
                  if (pos) {
                    const s = Math.min(1.25, Math.max(0.8, scale));
                    setScale(s);
                    setPan({
                      x: window.innerWidth / 2 - (pos.posX + CARD_WIDTH / 2) * s,
                      y: window.innerHeight / 2 - (pos.posY + CARD_HEIGHT / 2) * s,
                    });
                  }
                }}
                style={{ padding: '10px 14px', cursor: 'pointer', borderBottom: '1px solid var(--outline-variant)' }}
              >
                <div style={{ fontWeight: 600, fontSize: 14 }}>{fullNameOf(p)}</div>
              </div>
            ))}
          </div>
        ) : (
          <div className="chip-row">
            {VIEW_MODES.map((m) => (
              <button
                key={m.id}
                className={`chip ${viewMode === m.id ? 'active' : ''}`}
                onClick={() => {
                  setViewMode(m.id);
                  setSelectedEdge(null);
                  if (m.id === 'TREE') {
                    setPathMode(false);
                    setPathStartId(null);
                    setPathEndId(null);
                  }
                }}
              >
                {m.label}
              </button>
            ))}
            {viewMode === 'TREE' && canEdit && (
              <button
                className={`chip ${sortMode ? 'tertiary' : ''}`}
                onClick={() => {
                  setSortMode((v) => !v);
                  setSortSelectedId(null);
                }}
              >
                <ArrowLeftRight size={14} /> Sortieren
              </button>
            )}
            {viewMode !== 'TREE' && (
              <button
                className={`chip ${pathMode ? 'tertiary' : ''}`}
                onClick={() => {
                  if (pathMode) {
                    setPathMode(false);
                    setPathStartId(null);
                    setPathEndId(null);
                  } else {
                    setPathMode(true);
                    setPathStartId(null);
                    setPathEndId(null);
                  }
                }}
              >
                <GitCommitHorizontal size={14} /> Weg
              </button>
            )}
          </div>
        )}

        {sortMode && viewMode === 'TREE' && (
          <div
            style={{
              position: 'fixed',
              left: '50%',
              bottom: 18,
              transform: 'translateX(-50%)',
              zIndex: 35,
              display: 'flex',
              alignItems: 'center',
              flexWrap: 'wrap',
              justifyContent: 'center',
              gap: 8,
              maxWidth: 'calc(100vw - 24px)',
              background: 'var(--surface-high)',
              border: '1px solid var(--outline-variant)',
              borderRadius: 20,
              padding: '10px 14px',
              boxShadow: 'var(--shadow)',
            }}
          >
            {!sortSelectedId ? (
              <span style={{ fontSize: 13, fontWeight: 600 }}>
                Sortieren: Person antippen, um sie zu verschieben
              </span>
            ) : (
              <>
                <span style={{ fontSize: 13, fontWeight: 700, marginRight: 4 }}>
                  {personById.get(sortSelectedId) ? fullNameOf(personById.get(sortSelectedId)!) : ''}
                </span>
                <button
                  className="btn"
                  disabled={sortSelectedSibIdx <= 0}
                  style={{ padding: '6px 10px', fontSize: 12, opacity: sortSelectedSibIdx <= 0 ? 0.4 : 1 }}
                  onClick={() => moveSibling(sortSelectedId, -1)}
                >
                  <ChevronLeft size={15} /> Links
                </button>
                <button
                  className="btn"
                  disabled={sortSelectedSibIdx < 0 || sortSelectedSibIdx >= sortSelectedSiblings.length - 1}
                  style={{
                    padding: '6px 10px',
                    fontSize: 12,
                    opacity: sortSelectedSibIdx < 0 || sortSelectedSibIdx >= sortSelectedSiblings.length - 1 ? 0.4 : 1,
                  }}
                  onClick={() => moveSibling(sortSelectedId, 1)}
                >
                  Rechts <ChevronRight size={15} />
                </button>
                <button
                  className="btn"
                  disabled={!sortSelectedPartner}
                  style={{ padding: '6px 10px', fontSize: 12, opacity: !sortSelectedPartner ? 0.4 : 1 }}
                  onClick={() => flipCouple(sortSelectedId)}
                >
                  <ArrowLeftRight size={14} /> Partner
                </button>
                <button
                  className="icon-btn"
                  title="Manuelle Sortierung für ausgewählte Person zurücksetzen"
                  onClick={() => {
                    const nextSiblingRank = { ...manualOrder.siblingRank };
                    delete nextSiblingRank[sortSelectedId];
                    const nextCoupleOrder: Record<string, [string, string]> = {};
                    for (const [k, v] of Object.entries(manualOrder.coupleOrder)) {
                      if (!k.split('::').includes(sortSelectedId) && v[0] !== sortSelectedId && v[1] !== sortSelectedId) {
                        nextCoupleOrder[k] = v;
                      }
                    }
                    saveManualOrder({
                      siblingRank: nextSiblingRank,
                      coupleOrder: nextCoupleOrder,
                    });
                  }}
                >
                  <RotateCcw size={16} />
                </button>
              </>
            )}
            <button
              className="icon-btn"
              title="Sortieren beenden"
              onClick={() => {
                setSortMode(false);
                setSortSelectedId(null);
              }}
            >
              <X size={16} />
            </button>
          </div>
        )}

        {pathMode && viewMode !== 'TREE' && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              background: 'var(--tertiary-container)',
              color: 'var(--on-tertiary-container)',
              padding: '6px 12px',
              borderRadius: 14,
              fontSize: 13,
              fontWeight: 500,
            }}
          >
            <span>
              {!pathStartId
                ? 'Weg: 1. Person antippen'
                : !pathEndId
                ? `Start: ${personById.get(pathStartId)?.firstName} → 2. Person antippen`
                : pathResult
                ? `${pathResult.nodeIds.map((id) => personById.get(id)?.firstName).join(' → ')} (${pathResult.nodeIds.length - 1} Schritte)`
                : 'Kein Verbindungsweg gefunden'}
            </span>
            <button
              className="icon-btn"
              onClick={() => {
                setPathMode(false);
                setPathStartId(null);
                setPathEndId(null);
              }}
            >
              <X size={15} />
            </button>
          </div>
        )}
      </div>

      {/* Floating Edge Info Card */}
      {selectedEdge && viewMode !== 'TREE' && (
        <div
          style={{
            position: 'fixed',
            left: 16,
            bottom: 16,
            zIndex: 25,
            maxWidth: 320,
            background: 'var(--surface-high)',
            border: '1px solid var(--outline-variant)',
            borderRadius: 20,
            padding: 14,
            boxShadow: 'var(--shadow)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: 14 }}>
                {personById.get(selectedEdge.fromId)?.firstName} ↔ {personById.get(selectedEdge.toId)?.firstName}
              </div>
              <div style={{ fontSize: 12, color: 'var(--primary)', marginTop: 2 }}>
                {selectedEdge.typeLabel || selectedEdge.label}
              </div>
            </div>
            {canEdit && selectedEdge.relationshipId && (
              <button className="icon-btn danger" onClick={() => handleDeleteRelationship(selectedEdge.relationshipId!)}>
                <Trash2 size={16} />
              </button>
            )}
            <button className="icon-btn" onClick={() => setSelectedEdge(null)}>
              <X size={16} />
            </button>
          </div>
          <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
            <button className="btn" style={{ padding: '6px 12px', fontSize: 12 }} onClick={() => setSelectedPersonId(selectedEdge.fromId)}>
              {personById.get(selectedEdge.fromId)?.firstName}
            </button>
            <button className="btn" style={{ padding: '6px 12px', fontSize: 12 }} onClick={() => setSelectedPersonId(selectedEdge.toId)}>
              {personById.get(selectedEdge.toId)?.firstName}
            </button>
          </div>
        </div>
      )}

      {/* Bottom-Right FABs */}
      <div className="fab-stack">
        {persons.length > 0 && (
          <>
            <button
              className="tonal-fab"
              title="Hineinzoomen"
              onClick={() => {
                const newScale = Math.min(10, scale * 1.25);
                const ratio = newScale / scale;
                const cx = window.innerWidth / 2;
                const cy = window.innerHeight / 2;
                setScale(newScale);
                setPan({ x: cx - (cx - pan.x) * ratio, y: cy - (cy - pan.y) * ratio });
              }}
            >
              <ZoomIn size={20} />
            </button>
            <button
              className="tonal-fab"
              title="Herauszoomen"
              onClick={() => {
                const newScale = Math.max(0.05, scale * 0.8);
                const ratio = newScale / scale;
                const cx = window.innerWidth / 2;
                const cy = window.innerHeight / 2;
                setScale(newScale);
                setPan({ x: cx - (cx - pan.x) * ratio, y: cy - (cy - pan.y) * ratio });
              }}
            >
              <ZoomOut size={20} />
            </button>
            <button className="tonal-fab" title="Alles einpassen" onClick={() => fitToScreen()}>
              <Crosshair size={20} />
            </button>
            <button
              className="tonal-fab"
              title="Stammbaum aufräumen"
              onClick={async () => {
                if (canEdit) {
                  const redundantIds = findRedundantExtendedRelationshipIds(relationships);
                  if (redundantIds.length > 0) {
                    await Promise.all(redundantIds.map((id) => deleteDoc(doc(db, 'relationships', id))));
                  }
                }
                setSelectedPersonId(null);
                setSelectedEdge(null);
                fitToScreen();
              }}
            >
              <Network size={20} />
            </button>
          </>
        )}
        {canEdit && (
          <button className="primary-fab" onClick={() => setEditingPerson(null)}>
            <Plus size={20} /> Person
          </button>
        )}
      </div>

      {selectedPerson && (
        <PersonDetailModal
          person={selectedPerson}
          persons={persons}
          relationships={relationships}
          portrait={portraits.get(selectedPerson.id)}
          canEdit={canEdit}
          onClose={() => setSelectedPersonId(null)}
          onEdit={(p) => {
            setSelectedPersonId(null);
            setEditingPerson(p);
          }}
          onDelete={handleDeletePerson}
          onSelectPerson={(id) => setSelectedPersonId(id)}
          onDeleteRelationship={handleDeleteRelationship}
          onStartPathFrom={(id) => {
            setSelectedPersonId(null);
            if (viewMode === 'TREE') setViewMode('MINDMAP_NETWORK');
            setPathMode(true);
            setPathStartId(id);
            setPathEndId(null);
          }}
          onLinkMultiple={async (targetIds, type, subType, asParentOfExisting) => {
            if (!user) return;
            const now = Date.now();
            await Promise.all(
              targetIds.map((targetId) => {
                const relId = crypto.randomUUID();
                const fromId =
                  type === 'PARENT_CHILD' && !asParentOfExisting ? targetId : selectedPerson.id;
                const toId =
                  type === 'PARENT_CHILD' && !asParentOfExisting ? selectedPerson.id : targetId;
                return setDoc(doc(db, 'relationships', relId), {
                  id: relId,
                  fromPersonId: fromId,
                  toPersonId: toId,
                  type,
                  subType: subType ?? null,
                  createdAt: now,
                  updatedByUid: user.uid,
                });
              })
            );
          }}
        />
      )}

      {editingPerson !== undefined && (
        <PersonEditorModal
          existing={editingPerson}
          allPersons={persons}
          onClose={() => setEditingPerson(undefined)}
          onSave={handleSavePerson}
        />
      )}

      {showAccessModal && isAdmin && (
        <AccessManagerModal
          members={members}
          currentUserEmail={user.email ?? ''}
          onClose={() => setShowAccessModal(false)}
          onUpsertMember={async (email, role) => {
            const lower = email.toLowerCase();
            const existing = members.find((m) => m.email.toLowerCase() === lower);
            await setDoc(doc(db, 'familyMembers', lower), {
              email: lower,
              role,
              addedAt: existing?.addedAt ?? Date.now(),
              addedByUid: existing?.addedByUid ?? user.uid,
            });
          }}
          onRemoveMember={async (email) => {
            await deleteDoc(doc(db, 'familyMembers', email.toLowerCase()));
          }}
        />
      )}
    </div>
  );
}
