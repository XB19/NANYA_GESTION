# NANYA Gestion

Application desktop de gestion intégrée : **transport de marchandises, vente de marchandises, trésorerie, comptabilité (SYSCOHADA) et ressources humaines / paie**, construite à partir du cahier « Proposition NANYA ».

| Couche | Technologie |
|---|---|
| Interface | React 18 + TypeScript + Ant Design (en français, montants en FCFA) |
| Serveur | Spring Boot 3.3 (Java 17), Spring Security + JWT, JPA/Hibernate |
| Base de données | PostgreSQL (créée automatiquement au premier lancement) |
| Desktop | Electron : lance le serveur embarqué et l'affiche dans une fenêtre native ; JRE inclus |

## Modules

**Transport** (cahier, partie 1)
- Voyages des 3 activités : *Ciment*, *Marchandises retour*, *Ouaga / Niamey*, avec plaque, dates aller/retour (ou chargement/déchargement), lieux, client, intermédiaire, lignes de chiffre d'affaires (quantité × prix unitaire) et charges propres à chaque activité (carburant, péage, DSR, UNATROT, commissions, attachement, douane, CBC, carnet, formalités de déchargement...).
- « Tous les reçus sont revenus ? / Si non lesquels ? » suivis voyage par voyage, avec alertes.
- Incidents sur la route (date, motif, dépenses engagées).
- Autres dépenses mensuelles (salaire, vidange, maintenance, pièces de rechange...).
- Situation mensuelle : recettes, dépenses, nombre de tours local / inter, **indicateurs de performance par camion** (résultat, marge, recette et coût par tour, ratio carburant).

**Vente de marchandises** (cahier, partie 2)
- Versement à l'usine (date, type espèce / virement / chèque, n° de compte, personne ayant versé, référence, montant).
- Bon de commande, puis bon de chargement (plaques tête et remorque, lieu, destination, chauffeur, prix de transport par tonne), puis bon d'enlèvement (quantité, client déchargé, région, type de sac, prix livré).
- Informations de fin de mois : tonnage par région, prix unitaire, montant total versé, chiffre d'affaires des ventes, état du transport.

**Trésorerie** : journaux de caisse et de banque, soldes en temps réel.

**Comptabilité** : plan comptable SYSCOHADA, journal des écritures, grand livre, balance, compte de résultat. Les opérations des autres modules sont **comptabilisées automatiquement** :

| Opération | Écriture |
|---|---|
| Recettes d'un voyage | 411 Clients / 706 Prestations de transport |
| Charges de route, incidents, dépenses camion | Sortie de caisse imputée en 6053, 618, 632, 6381, 6241... |
| Versement à l'usine | Sortie de caisse ou de banque / 401 Fournisseurs |
| Bon de commande | 601 Achats / 401 Fournisseurs |
| Bon d'enlèvement (vente) | 411 Clients / 701 Ventes de marchandises |
| Paie validée | 661, 664 / 431 CNSS, 447, 421, 422 |
| Paiement des salaires, avances | Sortie de caisse ou de banque / 422 ou 421 |

**Ressources humaines** : dossiers employés (dont chauffeurs), congés et absences avec circuit de validation, avances sur salaire, paie mensuelle (génération, éléments variables, CNSS paramétrable, validation, paiement, bulletin imprimable, livre de paie).

**Tableau de bord** : indicateurs du mois, évolution sur 6 mois, performance des camions, ventes par région, alertes.

Toutes les listes s'exportent en CSV (ouvrable dans Excel) et les états s'impriment.

## Rôles (cahier : « Trois personnes doivent avoir accès... Superviseur à voir les chiffres finaux »)

| Rôle | Droits |
|---|---|
| Caissière | Trésorerie, versements usine, avances, paiement des salaires, ventes |
| Logisticien | Voyages, incidents, dépenses camions, bons de chargement / d'enlèvement |
| Comptable | Comptabilité, RH et paie, saisie dans tous les modules |
| DAF, Gérant | Supervision : lecture de tous les chiffres + validation des congés |
| Responsable opération | Supervision : lecture de tous les chiffres |
| Administrateur | Tout, plus la gestion des utilisateurs et des paramètres |

Les droits sont vérifiés par le serveur (et pas seulement masqués dans l'interface).

## Installation chez l'utilisateur

1. Installer **PostgreSQL** (14 ou plus récent) et noter le mot de passe de l'utilisateur `postgres`.
2. Lancer `NANYA Gestion Setup 1.0.0.exe` (Java n'est pas nécessaire, il est inclus).
3. Au premier lancement, renseigner la connexion PostgreSQL, puis « Tester la connexion » et « Enregistrer et démarrer ». La base `nanya` est créée automatiquement.
4. Se connecter avec `admin` / `admin123`, **changer le mot de passe** (menu utilisateur en haut à droite), puis créer les comptes dans *Administration > Utilisateurs* et compléter *Administration > Paramètres* (entreprise, taux CNSS, soldes d'ouverture de caisse et de banque).

La configuration est stockée dans `%APPDATA%\NANYA Gestion\config.json` et le journal du serveur dans `serveur.log` (menu *Fichier > Ouvrir le journal du serveur*).

## Développement

```powershell
# Serveur (port 8085), avec PostgreSQL local
cd backend
$env:NANYA_DB_PASSWORD = "votre_mot_de_passe"
mvn spring-boot:run

# ...ou sans PostgreSQL : base en mémoire + données de démonstration
mvn spring-boot:run "-Dspring-boot.run.profiles=demo"

# Interface avec rechargement à chaud (http://localhost:5173)
cd frontend
npm install
npm run dev

# Application desktop (après build du frontend et du jar)
cd desktop
npm install
npm start            # avec PostgreSQL
npm run demo         # avec les données de démonstration
```

Variables d'environnement du serveur : `NANYA_DB_URL`, `NANYA_DB_USER`, `NANYA_DB_PASSWORD`, `NANYA_PORT`, `NANYA_ADMIN_PASSWORD`, `NANYA_JWT_SECRET`.

En mode démo, les comptes `caisse`, `logistique`, `compta`, `daf`, `operation` et `gerant` (mot de passe `nanya123`) permettent de tester chaque rôle.

## Mode hybride (local + en ligne)

Chaque poste garde sa base locale et fonctionne sans internet. Relié à un **serveur central** (VPS), il lui envoie ses changements et récupère ceux des autres postes toutes les 30 secondes, sans validation à faire :

- conflit (même élément modifié à deux endroits pendant une coupure) : la saisie la plus récente gagne, l'autre version reste consultable dans *Administration → Synchronisation* ;
- numérotation par tranche de poste (bons de commande, voyages, matricules) : pas de doublon hors ligne ;
- reçus (photos, PDF) transférés à part, par petits lots.

Réglages : `nanya.sync.role` = `AUTONOME` (défaut) | `POSTE` | `SERVEUR`, `nanya.sync.serveur-url`, `nanya.sync.cle`. Sur un poste, ils se règlent dans l'application (Administration → Synchronisation).

Installation du serveur central : [deploiement/vps/GUIDE.md](deploiement/vps/GUIDE.md).

## Construire l'installateur

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

Produit `desktop\dist\NANYA Gestion Setup 1.0.0.exe`.

## Structure

```
backend/    Spring Boot : security, referentiel, transport, vente, tresorerie, compta, rh, dashboard
frontend/   React : pages par module, composant CRUD générique, graphiques, charte Nanya (src/theme.ts)
branding/   Logo Nanya d'origine
desktop/    Electron : démarrage du serveur, écran de configuration, JRE embarqué, installateur
```
