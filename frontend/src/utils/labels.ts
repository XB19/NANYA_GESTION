import type { ChargeType, TypeVoyage } from '../api/types';

export const opts = (m: Record<string, string>) => Object.entries(m).map(([value, label]) => ({ value, label }));

export const TYPE_VOYAGE: Record<TypeVoyage, string> = {
  CIMENT: 'Ciment',
  MARCHANDISE_RETOUR: 'Marchandises retour',
  OUAGA_NIAMEY: 'Ouaga / Niamey',
};

export const TYPE_VOYAGE_COLOR: Record<TypeVoyage, string> = {
  CIMENT: '#3b6cc7',
  MARCHANDISE_RETOUR: '#2e9a7e',
  OUAGA_NIAMEY: '#d97706',
};

/** Couleurs de graphiques (palette validée daltonisme / contraste). */
export const CHART = { recettes: '#3b6cc7', depenses: '#d64545', grid: '#e8edf3', axis: '#94a3b8' };

export const PORTEE: Record<string, string> = { LOCAL: 'Local', INTER: 'International' };

export const STATUT_VOYAGE: Record<string, { label: string; color: string }> = {
  PLANIFIE: { label: 'Planifié', color: 'default' },
  EN_COURS: { label: 'En cours', color: 'processing' },
  TERMINE: { label: 'Terminé', color: 'success' },
  ANNULE: { label: 'Annulé', color: 'error' },
};

export const CHARGE: Record<ChargeType, string> = {
  CARBURANT: 'Carburant',
  PEAGE: 'Péage',
  DSR: 'DSR',
  UNATROT: 'UNATROT',
  COMMISSION: 'Commissions',
  ATTACHEMENT: 'Attachement',
  DOUANE: 'Douane',
  CBC: 'CBC',
  CARNET: 'Carnet',
  FORMALITES_DECHARGEMENT: 'Formalités déchargement',
  FRAIS_ROUTE: 'Frais de route',
  AUTRE: 'Autres charges',
};

/** Rubriques de charges proposées par défaut selon le type de voyage (cf. cahier NANYA). */
export const CHARGES_PAR_TYPE: Record<TypeVoyage, ChargeType[]> = {
  CIMENT: ['CARBURANT', 'PEAGE', 'DSR', 'DOUANE', 'COMMISSION', 'AUTRE'],
  MARCHANDISE_RETOUR: ['UNATROT', 'DSR', 'COMMISSION', 'ATTACHEMENT', 'DOUANE', 'CARBURANT'],
  OUAGA_NIAMEY: ['CBC', 'UNATROT', 'CARNET', 'COMMISSION', 'PEAGE', 'CARBURANT', 'FORMALITES_DECHARGEMENT'],
};

export const CATEGORIE_DEPENSE: Record<string, string> = {
  SALAIRE: 'Salaire / prime (hors paie)',
  VIDANGE: 'Vidange',
  MAINTENANCE: 'Maintenance',
  PIECES_RECHANGE: 'Pièces de rechange',
  PNEUMATIQUES: 'Pneumatiques',
  ASSURANCE: 'Assurance',
  VISITE_TECHNIQUE: 'Visite technique',
  AUTRE: 'Autre',
};

export const TYPE_VERSEMENT: Record<string, string> = { ESPECE: 'Espèces', VIREMENT: 'Virement', CHEQUE: 'Chèque' };

export const COMPTE_TRESO: Record<string, string> = { CAISSE: 'Caisse', BANQUE: 'Banque' };

export const JOURNAL: Record<string, string> = {
  ACHATS: 'Achats',
  VENTES: 'Ventes',
  CAISSE: 'Caisse',
  BANQUE: 'Banque',
  PAIE: 'Paie',
  OD: 'Opérations diverses',
};

export const SOURCE: Record<string, string> = {
  MANUEL: 'Saisie manuelle',
  TRESORERIE: 'Trésorerie',
  PAIE: 'Paie',
  VOYAGE: 'Voyage',
  COMMANDE: 'Bon de commande',
  ENLEVEMENT: 'Bon d\'enlèvement',
  VERSEMENT: 'Versement usine',
  AVANCE: 'Avance sur salaire',
  PAIEMENT_SALAIRE: 'Paiement salaire',
  INCIDENT: 'Incident',
  DEPENSE_CAMION: 'Dépense camion',
  SAGE: 'Import Sage',
};

export const sourceLabel = (s: string) => SOURCE[s] ?? (s.startsWith('VOYAGE_') ? 'Frais de voyage' : s);

export const CONTRAT: Record<string, string> = {
  CDI: 'CDI', CDD: 'CDD', JOURNALIER: 'Journalier', STAGE: 'Stage', PRESTATAIRE: 'Prestataire',
};

export const DEPARTEMENT: Record<string, string> = {
  DIRECTION: 'Direction',
  ADMINISTRATION: 'Administration',
  COMPTABILITE: 'Comptabilité',
  LOGISTIQUE: 'Logistique',
  TRANSPORT: 'Transport',
  COMMERCIAL: 'Commercial',
  MAINTENANCE: 'Maintenance',
};

export const STATUT_EMPLOYE: Record<string, { label: string; color: string }> = {
  ACTIF: { label: 'Actif', color: 'success' },
  SUSPENDU: { label: 'Suspendu', color: 'warning' },
  SORTI: { label: 'Sorti', color: 'default' },
};

export const TYPE_CONGE: Record<string, string> = {
  ANNUEL: 'Congé annuel',
  MALADIE: 'Maladie',
  MATERNITE: 'Maternité',
  PATERNITE: 'Paternité',
  EXCEPTIONNEL: 'Exceptionnel',
  SANS_SOLDE: 'Sans solde',
  ABSENCE: 'Absence',
};

export const STATUT_CONGE: Record<string, { label: string; color: string }> = {
  EN_ATTENTE: { label: 'En attente', color: 'warning' },
  APPROUVE: { label: 'Approuvé', color: 'success' },
  REFUSE: { label: 'Refusé', color: 'error' },
};

export const STATUT_BULLETIN: Record<string, { label: string; color: string }> = {
  BROUILLON: { label: 'Brouillon', color: 'default' },
  VALIDE: { label: 'Validé', color: 'processing' },
  PAYE: { label: 'Payé', color: 'success' },
};
