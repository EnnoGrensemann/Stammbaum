export interface TreeRules {
  // A. Generationen & Ebenen
  strictGenerations: boolean;          // R1
  oldestRootsFirst: boolean;           // R2
  centerParentsOverChildren: boolean;  // R3
  compactChildren: boolean;            // R4
  sortChildrenByBirth: boolean;        // R5

  // B. Paare & Partnerschaften
  partnersSideBySide: boolean;         // R6
  inferCoParentsAsPartners: boolean;   // R7
  separateFormerPartners: boolean;     // R8
  outerSecondaryPartners: boolean;     // R9
  dashedNonMarried: boolean;           // R10

  // C. Entfernte Verwandte & Gruppen
  mergeExtendedComponents: boolean;    // R11
  horizontalComponentShelf: boolean;   // R12
  showExtendedArcs: boolean;           // R13
  showAllExtended: boolean;            // R14

  // D. Linienführung & Kreuzungen
  steppedBusLanes: boolean;            // R15
  bridgeHops: boolean;                 // R16
  mergeCloseBridges: boolean;          // R17
  roundedCorners: boolean;             // R18

  // E. Kollisionsvermeidung (Bilder & Linien)
  avoidCardsVertical: boolean;         // R19
  avoidCardsHorizontal: boolean;       // R20
  separateParallelLines: boolean;      // R21
  stemBelowCardText: boolean;          // R22
  avoidCardsPartnership: boolean;      // R23
  liftExtendedOverCards: boolean;      // R24

  // F. Sortierung & Gruppierung
  sortChildrenByName: boolean;         // R25
  subtreesOuter: boolean;              // R26
  coupleGenderOrder: boolean;          // R27
  matchPartnerColorToBranch: boolean;  // R28
  sortComponentsBySize: boolean;       // R29
  stackSecondaryMiniTreesVertically: boolean; // R30

  // G. Kreuzungsfreie Positionierung
  orientCouplesByParents: boolean;     // R31
  bridgeCouplesBetweenFamilies: boolean; // R32
  alignParentBranchesToSide: boolean;  // R33
  inLawsAlwaysOutside: boolean;        // R34
  shiftBlockingSubtreesSideways: boolean; // R35
  singlesAwayFromBridges: boolean;     // R36
  singlesOppositeBridgeSide: boolean;  // R37
  singlesBetweenSiblings: boolean;     // R38
  orientCouplesByExtended: boolean;    // R39
}

export const DEFAULT_TREE_RULES: TreeRules = {
  strictGenerations: false,
  oldestRootsFirst: true,
  centerParentsOverChildren: true,
  compactChildren: false,
  sortChildrenByBirth: true,

  partnersSideBySide: true,
  inferCoParentsAsPartners: true,
  separateFormerPartners: false,
  outerSecondaryPartners: true,
  dashedNonMarried: true,

  mergeExtendedComponents: true,
  horizontalComponentShelf: false,
  showExtendedArcs: true,
  showAllExtended: false,

  steppedBusLanes: false,
  bridgeHops: true,
  mergeCloseBridges: true,
  roundedCorners: true,

  avoidCardsVertical: false,
  avoidCardsHorizontal: false,
  separateParallelLines: true,
  stemBelowCardText: false,
  avoidCardsPartnership: false,
  liftExtendedOverCards: false,

  sortChildrenByName: false,
  subtreesOuter: false,
  coupleGenderOrder: false,
  matchPartnerColorToBranch: true,
  sortComponentsBySize: false,
  stackSecondaryMiniTreesVertically: false,

  orientCouplesByParents: false,
  bridgeCouplesBetweenFamilies: true,
  alignParentBranchesToSide: false,
  inLawsAlwaysOutside: false,
  shiftBlockingSubtreesSideways: true,
  singlesAwayFromBridges: true,
  singlesOppositeBridgeSide: false,
  singlesBetweenSiblings: false,
  orientCouplesByExtended: true,
};

export interface ManualLayoutOrder {
  siblingRank: Record<string, number>;
  coupleOrder: Record<string, [string, string]>;
}

export const EMPTY_MANUAL_ORDER: ManualLayoutOrder = {
  siblingRank: {},
  coupleOrder: {},
};

export interface TreeRuleMeta {
  id: string;
  key: keyof TreeRules;
  section: string;
  label: string;
  description: string;
}

export const TREE_RULE_LIST: TreeRuleMeta[] = [
  {
    id: 'R1',
    key: 'strictGenerations',
    section: 'Generationen & Ebenen',
    label: 'Generationen strikt auf gleicher Höhe',
    description: 'Richtet alle Personen derselben Generation exakt auf einer Y-Ebene aus.',
  },
  {
    id: 'R2',
    key: 'oldestRootsFirst',
    section: 'Generationen & Ebenen',
    label: 'Älteste Vorfahren immer oben starten',
    description: 'Startet den Baum bei den obersten Wurzeln mit den meisten Nachkommen.',
  },
  {
    id: 'R3',
    key: 'centerParentsOverChildren',
    section: 'Generationen & Ebenen',
    label: 'Eltern mittig über Kindern zentrieren',
    description: 'Platziert Elternpaare horizontal genau mittig über ihren Kindern.',
  },
  {
    id: 'R4',
    key: 'compactChildren',
    section: 'Generationen & Ebenen',
    label: 'Kinder kompakt gruppieren',
    description: 'Hält Geschwister eng zusammen; AUS = breiterer Abstand zwischen Zweigen.',
  },
  {
    id: 'R5',
    key: 'sortChildrenByBirth',
    section: 'Generationen & Ebenen',
    label: 'Kinder nach Geburtsjahr sortieren',
    description: 'Ordnet Geschwister von links (ältestes) nach rechts (jüngstes).',
  },
  {
    id: 'R6',
    key: 'partnersSideBySide',
    section: 'Paare & Partnerschaften',
    label: 'Partner direkt nebeneinander',
    description: 'Stellt Partner als direktes Paar nebeneinander dar.',
  },
  {
    id: 'R7',
    key: 'inferCoParentsAsPartners',
    section: 'Paare & Partnerschaften',
    label: 'Gemeinsame Eltern zusammenziehen',
    description: 'Zieht Eltern gemeinsamer Kinder auch ohne Ehe-Eintrag nebeneinander.',
  },
  {
    id: 'R8',
    key: 'separateFormerPartners',
    section: 'Paare & Partnerschaften',
    label: 'Ex-Partner nicht direkt nebeneinander',
    description: 'Lässt geschiedene/getrennte Partner nicht als direktes Paar zusammenstehen.',
  },
  {
    id: 'R9',
    key: 'outerSecondaryPartners',
    section: 'Paare & Partnerschaften',
    label: 'Angeheiratete Partner nach außen',
    description: 'Hält Geschwister innen zusammen und setzt Partner an die Außenseite.',
  },
  {
    id: 'R10',
    key: 'dashedNonMarried',
    section: 'Paare & Partnerschaften',
    label: 'Nicht-eheliche Partner gestrichelt',
    description: 'Zeigt unverheiratete/Ex-Partnerschaften gestrichelt statt durchgezogen.',
  },
  {
    id: 'R11',
    key: 'mergeExtendedComponents',
    section: 'Entfernte Verwandte & Gruppen',
    label: 'Entfernte Verwandte andocken',
    description: 'Platziert entfernte Verwandte (z. B. Cousin) neben dem Hauptbaum.',
  },
  {
    id: 'R12',
    key: 'horizontalComponentShelf',
    section: 'Entfernte Verwandte & Gruppen',
    label: 'Getrennte Zweige nebeneinander',
    description: 'Ordnet unabhängige Familienzweige bevorzugt horizontal nebeneinander an.',
  },
  {
    id: 'R13',
    key: 'showExtendedArcs',
    section: 'Entfernte Verwandte & Gruppen',
    label: 'Entfernte Bögen anzeigen',
    description: 'Zeichnet gestrichelte Bögen für entfernte Verwandte ohne 1.-Grad-Weg.',
  },
  {
    id: 'R14',
    key: 'showAllExtended',
    section: 'Entfernte Verwandte & Gruppen',
    label: 'Alle entfernten Bögen (auch doppelte)',
    description: 'Zeigt entfernte Bögen auch dann, wenn ein direkter Weg existiert.',
  },
  {
    id: 'R15',
    key: 'steppedBusLanes',
    section: 'Linienführung & Kreuzungen',
    label: 'Bus-Linien gestaffelt versetzen',
    description: 'Versetzt überlappende horizontale Eltern-Kind-Linien leicht in der Höhe.',
  },
  {
    id: 'R16',
    key: 'bridgeHops',
    section: 'Linienführung & Kreuzungen',
    label: 'Brückenbögen bei Kreuzungen',
    description: 'Zeichnet kleine Halbkreis-Brücken bei nicht verbundenen Kreuzungen.',
  },
  {
    id: 'R17',
    key: 'mergeCloseBridges',
    section: 'Linienführung & Kreuzungen',
    label: 'Doppelte Brücken zu einer bündeln',
    description: 'Fasst dicht beieinanderliegende Kreuzungen zu einer großen Brücke zusammen.',
  },
  {
    id: 'R18',
    key: 'roundedCorners',
    section: 'Linienführung & Kreuzungen',
    label: 'Weiche abgerundete Ecken',
    description: 'Rundet 90°-Abzweigungen der Stammbaum-Linien weich ab.',
  },
  {
    id: 'R19',
    key: 'avoidCardsVertical',
    section: 'Kollisionsvermeidung (Bilder & Linien)',
    label: 'Vertikale Linien um Karten herumführen',
    description: 'Umfährt fremde Bilder/Namen seitlich, statt Linien hindurchzuzeichnen.',
  },
  {
    id: 'R20',
    key: 'avoidCardsHorizontal',
    section: 'Kollisionsvermeidung (Bilder & Linien)',
    label: 'Horizontale Bus-Linien um Karten führen',
    description: 'Verschiebt horizontale Linien aus dem Bereich von Personenkarten heraus.',
  },
  {
    id: 'R21',
    key: 'separateParallelLines',
    section: 'Kollisionsvermeidung (Bilder & Linien)',
    label: 'Parallele Linien mit Abstand trennen',
    description: 'Hält parallele Linien mindestens 12px auseinander (keine Doppel-Linien).',
  },
  {
    id: 'R22',
    key: 'stemBelowCardText',
    section: 'Kollisionsvermeidung (Bilder & Linien)',
    label: 'Stamm unterhalb von Name/Datum starten',
    description: 'Setzt den Startpunkt unterhalb der Karte, damit keine Linie durch den Text geht.',
  },
  {
    id: 'R23',
    key: 'avoidCardsPartnership',
    section: 'Kollisionsvermeidung (Bilder & Linien)',
    label: 'Partnerlinien um Karten herumführen',
    description: 'Leitet Partnerlinien über dazwischenstehende Personen hinweg.',
  },
  {
    id: 'R24',
    key: 'liftExtendedOverCards',
    section: 'Kollisionsvermeidung (Bilder & Linien)',
    label: 'Entfernte Bögen über Karten anheben',
    description: 'Hebt gestrichelte Bögen automatisch über dazwischenliegende Bilder an.',
  },
  {
    id: 'R25',
    key: 'sortChildrenByName',
    section: 'Sortierung & Gruppierung',
    label: 'Kinder alphabetisch nach Vorname',
    description: 'Sortiert Geschwister von links nach rechts alphabetisch nach Vorname.',
  },
  {
    id: 'R26',
    key: 'subtreesOuter',
    section: 'Sortierung & Gruppierung',
    label: 'Kinder mit eigener Familie nach außen',
    description: 'Platziert Geschwister ohne eigene Kinder innen und mit Kindern außen.',
  },
  {
    id: 'R27',
    key: 'coupleGenderOrder',
    section: 'Sortierung & Gruppierung',
    label: 'Paare sortieren (Mann links, Frau rechts)',
    description: 'Ordnet Paare einheitlich mit männlichem Partner links und weiblichem rechts.',
  },
  {
    id: 'R28',
    key: 'matchPartnerColorToBranch',
    section: 'Sortierung & Gruppierung',
    label: 'Partnerlinie in Zweigfarbe',
    description: 'Färbt verheiratete Elternlinien passend zur Farbe ihres Kinderzweigs.',
  },
  {
    id: 'R29',
    key: 'sortComponentsBySize',
    section: 'Sortierung & Gruppierung',
    label: 'Größte Familiengruppe zuerst',
    description: 'Zeigt die größte zusammenhängende Familie links oben zuerst.',
  },
  {
    id: 'R30',
    key: 'stackSecondaryMiniTreesVertically',
    section: 'Sortierung & Gruppierung',
    label: 'Angeheiratete Zweige vertikal andocken',
    description: 'Dockt angeheiratete Elternzweige direkt über/unter dem Anschluss an.',
  },
  {
    id: 'R31',
    key: 'orientCouplesByParents',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Paare nach Eltern-Seite ausrichten',
    description: 'Dreht Brücken-Paare (beide mit eigenen Eltern) so, dass jeder näher zu seinen Eltern steht.',
  },
  {
    id: 'R32',
    key: 'bridgeCouplesBetweenFamilies',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Brücken-Paare an den Familien-Rand',
    description: 'Schiebt Kinder, deren Partner eigene Eltern hat, an den Rand Richtung dieser Familie.',
  },
  {
    id: 'R33',
    key: 'alignParentBranchesToSide',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Eltern-Zweige auf die passende Seite',
    description: 'Platziert sekundäre Elternzweige über dem Schwerpunkt aller ihrer Kinder ohne Kreuzung.',
  },
  {
    id: 'R34',
    key: 'inLawsAlwaysOutside',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Angeheiratete ohne Eltern nach außen',
    description: 'Hält Geschwister mit Eltern innen und setzt Partner ohne eigene Eltern nach außen.',
  },
  {
    id: 'R35',
    key: 'shiftBlockingSubtreesSideways',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Blockierende Teilbäume seitlich verschieben',
    description: 'Verschiebt Personen/Teilbäume zur Seite, wenn eine vertikale Linie sonst durch sie hindurchgeht.',
  },
  {
    id: 'R36',
    key: 'singlesAwayFromBridges',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Einzelne Geschwister von Brücken wegsortieren',
    description: 'Setzt ledige Geschwister (z. B. Christa) auf die Außenseite weg von Brücken-Paaren.',
  },
  {
    id: 'R37',
    key: 'singlesOppositeBridgeSide',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Ledige auf Gegenseite der Brücke',
    description: 'Setzt ledige Geschwister (z. B. Christa) automatisch links, wenn die Brücke rechts anschließt.',
  },
  {
    id: 'R38',
    key: 'singlesBetweenSiblings',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Ledige zwischen Geschwistern platzieren',
    description: 'Platziert ledige Geschwister (z. B. Christa) mittig zwischen anderen Geschwistern statt außen.',
  },
  {
    id: 'R39',
    key: 'orientCouplesByExtended',
    section: 'Kreuzungsfreie Positionierung',
    label: 'Paare zu entfernten Verwandten drehen',
    description: 'Dreht Paare (z. B. Alger/Frauke, Manfred/Heike) so, dass der Verwandte näher am Cousin/etc. steht.',
  },
];
