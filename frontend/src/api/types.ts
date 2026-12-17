export type Role = 'ADMIN' | 'CAISSIERE' | 'LOGISTICIEN' | 'COMPTABLE' | 'DAF' | 'RESP_OPERATION' | 'GERANT';

export interface User {
  id: number;
  username: string;
  nomComplet: string;
  role: Role;
  roleLibelle: string;
  superviseur: boolean;
  actif: boolean;
  derniereConnexion?: string;
  doitChangerMotDePasse: boolean;
}

/** Reçu / facture joint à une opération. */
export interface JustificatifRef {
  id: number;
  nom: string;
}

export interface Ref {
  id: number;
  label: string;
}

export type TypeVoyage = 'CIMENT' | 'MARCHANDISE_RETOUR' | 'OUAGA_NIAMEY';
export type ChargeType =
  | 'CARBURANT' | 'PEAGE' | 'DSR' | 'UNATROT' | 'COMMISSION' | 'ATTACHEMENT' | 'DOUANE' | 'CBC' | 'CARNET'
  | 'FORMALITES_DECHARGEMENT' | 'FRAIS_ROUTE' | 'AUTRE';

export interface Voyage {
  id: number;
  reference: string;
  type: TypeVoyage;
  portee: 'LOCAL' | 'INTER';
  statut: 'PLANIFIE' | 'EN_COURS' | 'TERMINE' | 'ANNULE';
  camion: Ref;
  chauffeur?: Ref;
  dateDepart: string;
  dateRetour?: string;
  lieuChargement?: string;
  lieuDechargement?: string;
  client?: Ref;
  intermediaire?: Ref;
  recettes: { designation?: string; quantite?: number; prixUnitaire?: number; montant?: number }[];
  charges: { type: ChargeType; libelle?: string; montant: number; justificatif?: JustificatifRef }[];
  tonnage: number;
  totalRecettes: number;
  totalCharges: number;
  marge: number;
  recusComplets: boolean;
  recusManquants?: string;
  observations?: string;
  createdBy?: string;
}

export interface CamionPerformance {
  camionId: number;
  plaque: string;
  nombreVoyages: number;
  toursLocal: number;
  toursInter: number;
  tonnage: number;
  recettes: number;
  recettesParType: Partial<Record<TypeVoyage, number>>;
  chargesVoyages: number;
  carburant: number;
  incidents: number;
  autresDepenses: number;
  totalDepenses: number;
  resultat: number;
  margePct: number;
  recetteMoyenneParTour: number;
  coutMoyenParTour: number;
  ratioCarburantPct: number;
  voyagesRecusManquants: number;
}

export interface SituationTransport {
  debut: string;
  fin: string;
  nombreVoyages: number;
  toursLocal: number;
  toursInter: number;
  tonnage: number;
  recettes: number;
  chargesVoyages: number;
  incidents: number;
  autresDepenses: number;
  totalDepenses: number;
  resultat: number;
  margePct: number;
  recettesParType: Record<TypeVoyage, number>;
  chargesParType: Record<TypeVoyage, number>;
  chargesParNature: Partial<Record<ChargeType, number>>;
  depensesParCategorie: Record<string, number>;
  camions: CamionPerformance[];
  voyagesRecusManquants: Voyage[];
  /** Détail mois par mois, rempli quand la période couvre plusieurs mois (vue annuelle). */
  parMois: MoisResultat[];
}

export interface MoisResultat {
  mois: string;
  nombreVoyages: number;
  tonnage: number;
  recettes: number;
  chargesVoyages: number;
  incidents: number;
  autresDepenses: number;
  totalDepenses: number;
  resultat: number;
  margePct: number;
}

export interface TonnageRegion {
  region: string;
  tonnage: number;
  chiffreAffaires: number;
  prixUnitaireMoyen: number;
}

export interface PrixStandard {
  id: number;
  dateEffet: string;
  region?: string | null;
  prixTonne: number;
  observations?: string;
}

export interface LigneTampon {
  enlevementId: number;
  date: string;
  numero: string;
  client: string;
  region?: string;
  quantite: number;
  prixLivre: number;
  prixStandard: number | null;
  ecartTonne: number | null;
  ecart: number;
  soldeApres: number;
}

export interface Tampon {
  debut: string;
  fin: string;
  soldeOuverture: number;
  surplus: number;
  remises: number;
  soldeFin: number;
  soldeActuel: number;
  alerte: boolean;
  sansPrix: number;
  lignes: LigneTampon[];
}

export interface MoisVente {
  mois: string;
  tonnage: number;
  chiffreAffaires: number;
  coutAchat: number;
  transport: number;
  margeBrute: number;
  montantVerse: number;
  montantCommandes: number;
  quantiteCommandee: number;
}

export interface SituationVente {
  debut: string;
  fin: string;
  tonnage: number;
  chiffreAffaires: number;
  prixUnitaireMoyen: number;
  montantTotalVerse: number;
  montantCommandes: number;
  quantiteCommandee: number;
  totalTransport: number;
  margeBrute: number;
  tonnageParRegion: TonnageRegion[];
  /** Détail mois par mois (vue annuelle). */
  parMois: MoisVente[];
  etatTransport: {
    dateEnlevement: string;
    dateChargement: string;
    numeroEnlevement: string;
    numeroChargement: string;
    plaque: string;
    destination?: string;
    chauffeur?: string;
    quantite: number;
    prixTransportTonne: number;
    montantTransport: number;
  }[];
}

export interface Dashboard {
  mois: string;
  recettesTransport: number;
  depensesTransport: number;
  resultatTransport: number;
  margeTransportPct: number;
  nombreVoyages: number;
  toursLocal: number;
  toursInter: number;
  tonnageTransporte: number;
  voyagesRecusManquants: number;
  chiffreAffairesVentes: number;
  tonnageVendu: number;
  montantVerse: number;
  margeVentes: number;
  soldeTampon: number;
  alerteTampon: boolean;
  tresorerie: { caisse: number; banque: number; total: number };
  effectifActif: number;
  masseSalariale: number;
  congesEnAttente: number;
  recettesParType: Record<TypeVoyage, number>;
  topCamions: CamionPerformance[];
  tonnageParRegion: TonnageRegion[];
  evolution: {
    mois: string;
    recettesTransport: number;
    depensesTransport: number;
    resultatTransport: number;
    chiffreAffairesVentes: number;
    tonnageVendu: number;
  }[];
}

export interface Compte {
  id: number;
  numero: string;
  libelle: string;
  classe: number;
  actif: boolean;
}

export interface Employe {
  id: number;
  matricule: string;
  nom: string;
  prenom: string;
  nomComplet: string;
  sexe?: string;
  dateNaissance?: string;
  telephone?: string;
  adresse?: string;
  numeroPiece?: string;
  poste: string;
  departement?: string;
  typeContrat: string;
  dateEmbauche: string;
  dateFinContrat?: string;
  salaireBase: number;
  primesFixes?: number;
  numeroCnss?: string;
  numeroPermis?: string;
  chauffeur: boolean;
  situationFamiliale?: string;
  nombreEnfants?: number;
  banque?: string;
  numeroCompte?: string;
  statut: 'ACTIF' | 'SUSPENDU' | 'SORTI';
  observations?: string;
}

export interface Bulletin {
  id: number;
  employeId: number;
  employeNom: string;
  matricule: string;
  poste: string;
  departement?: string;
  numeroCnss?: string;
  mois: string;
  salaireBase: number;
  primes: number;
  heuresSupplementaires: number;
  indemnites: number;
  salaireBrut: number;
  cnssSalarie: number;
  impotSurSalaire: number;
  avances: number;
  autresRetenues: number;
  totalRetenues: number;
  netAPayer: number;
  cnssPatronale: number;
  joursAbsence: number;
  joursAbsenceForce?: number | null;
  statut: 'BROUILLON' | 'VALIDE' | 'PAYE';
  datePaiement?: string;
  payeVia?: 'CAISSE' | 'BANQUE';
  observations?: string;
}


export type SyncRole = 'AUTONOME' | 'POSTE' | 'SERVEUR';

export interface SyncEtat {
  role: SyncRole;
  poste: { uuid: string; nom?: string; numero?: number | null; serveurUrl?: string | null };
  serveurUrl?: string | null;
  changementsEnAttente: number;
  dernierChangement?: string | null;
  derniereSynchro?: string | null;
  dernierContact?: string | null;
  dernierErreur?: string | null;
  conflitsAVerifier: number;
  fichiersEnAttente: number;
}

export interface SyncBilan {
  reussie: boolean;
  envoyes: number;
  recus: number;
  conflits: number;
  enAttente: number;
  message?: string | null;
  fichiersEnvoyes: number;
  fichiersRecus: number;
}
