# Mise en ligne du serveur central NANYA sur un VPS

Ce guide installe le **serveur central** : le point de rencontre où chaque poste envoie ses changements et récupère ceux des autres. Les postes continuent de fonctionner sans internet ; ils se synchronisent tout seuls dès que la connexion revient.

Durée : environ 30 minutes, dont l'attente du nom de domaine. Tout se fait sur le VPS, à partir du dépôt GitHub : rien à préparer sur un PC.

---

## 1. Ce qu'il faut avant de commencer

| Élément | Détail |
|---|---|
| Un VPS | **Ubuntu 22.04 ou 24.04**, au moins **2 Go de mémoire** et **20 Go de disque** |
| Un accès SSH | l'adresse IP du VPS, un utilisateur qui peut faire `sudo`, son mot de passe ou sa clé |
| Un nom de domaine | par exemple `gestion.nanya.tg`, indispensable pour le HTTPS (connexion chiffrée) |
| Une adresse e-mail | pour le certificat HTTPS (avertissements d'expiration uniquement) |

---

## 2. Faire pointer le nom de domaine vers le VPS

Chez le fournisseur du nom de domaine, dans la zone DNS, ajoutez :

| Type | Nom | Valeur |
|---|---|---|
| A | `gestion` (ou `@` pour le domaine nu) | l'adresse IP du VPS |

Comptez de quelques minutes à quelques heures. Pour vérifier depuis Windows :

```powershell
nslookup gestion.nanya.tg
```

La réponse doit donner l'adresse IP du VPS. **Attendez que ce soit le cas avant l'étape 4**, sinon le certificat HTTPS ne pourra pas être obtenu.

---

## 3. Récupérer le code sur le VPS

Connectez-vous au VPS (depuis Windows : PowerShell ; depuis Linux ou Mac : le terminal) :

```bash
ssh utilisateur@IP-DU-VPS
```

Puis récupérez le dépôt :

```bash
sudo apt-get update && sudo apt-get install -y git
git clone https://github.com/XB19/NANYA_GESTION.git
cd NANYA_GESTION
```

Gardez ce dossier : il sert aussi aux mises à jour.

> Si le dépôt est privé, GitHub demande un identifiant et un **jeton d'accès** (Settings → Developer settings → Personal access tokens) à la place du mot de passe. Le propriétaire du dépôt doit d'abord vous ajouter comme collaborateur.

---

## 4. Lancer l'installation

Toujours dans le dossier `NANYA_GESTION` (remplacez le domaine et l'e-mail) :

```bash
sudo bash deploiement/vps/install.sh gestion.nanya.tg contact@nanya.tg
```

Le script fait tout, en 8 étapes affichées à l'écran :

1. installe Java 17, PostgreSQL, Nginx et Certbot ;
2. crée un utilisateur système `nanya` et les dossiers ;
3. génère les secrets : mot de passe de la base, clé de session, mot de passe admin provisoire et **clé de synchronisation** ;
4. crée la base de données ;
5. **fabrique l'application à partir du code** (installe pour cela le JDK, Maven et Node.js ; quelques minutes la première fois), puis l'installe comme **service** : elle démarre avec le serveur et redémarre seule en cas de problème ;
6. configure Nginx et obtient le **certificat HTTPS** gratuit (renouvelé automatiquement) ;
7. active le **pare-feu** : seuls SSH et le web sont ouverts ;
8. programme une **sauvegarde chaque nuit à 2 h** (30 jours gardés) et fait la première.

Le script peut être relancé sans danger : il ne recrée pas ce qui existe déjà.

---

## 5. Noter ce qui s'affiche à la fin

```
 Serveur central NANYA installé : https://gestion.nanya.tg

 Sur chaque poste : Administration > Synchronisation
   Mode : Relié au serveur central
   Adresse du serveur : https://gestion.nanya.tg
   Clé de synchronisation : Xk29...   (40 caractères)

 Accès web (navigateur) : https://gestion.nanya.tg
   Identifiant : admin   Mot de passe provisoire : ...
```

**Notez la clé de synchronisation** dans un endroit sûr, car chaque poste en a besoin. Pour la revoir plus tard sur le VPS :

```bash
sudo grep SYNC_CLE /etc/nanya/nanya.env
```

---

## 6. Vérifier

Ouvrez `https://gestion.nanya.tg` dans un navigateur : la page de connexion NANYA doit s'afficher.

---

## 7. Relier les postes

**Commencez par le poste principal**, celui qui contient les vraies données. À sa première synchronisation, il envoie tout au serveur : clients, voyages, bons, comptabilité, paie et reçus. Ses comptes utilisateurs et leurs mots de passe deviennent ceux du serveur.

Sur le poste, connecté en **admin** :

1. **Administration → Synchronisation**.
2. Mode : **Relié au serveur central**.
3. Adresse du serveur : `https://gestion.nanya.tg`.
4. Clé de synchronisation : collez la clé notée à l'étape 5.
5. **Tester la connexion** : le message « Connexion réussie au serveur central » doit apparaître.
6. **Enregistrer**.

La synchronisation démarre aussitôt, sans redémarrer l'application. Le voyant en haut à droite passe à « N en attente », puis à « Synchronisé ». La première fois, l'envoi de toutes les données peut prendre quelques minutes ; les reçus suivent par petits lots.

Faites ensuite de même sur les autres postes. Chacun reçoit son **numéro de poste** et récupère toutes les données. Ses numéros de documents ont leur propre tranche : bons de commande 101, 201…, voyages VOY-…-1001, 2001…, sans doublon possible hors ligne.

> Chaque poste doit être **à l'heure** : c'est l'heure de saisie qui départage deux modifications du même élément faites pendant une coupure.

---

## 8. Mettre à jour le serveur

Quand une nouvelle version est publiée sur GitHub, une seule commande sur le VPS suffit :

```bash
sudo nanya-mettre-a-jour
```

Elle récupère la dernière version du code, la construit, fait une sauvegarde puis installe. Si la nouvelle version ne démarre pas, l'ancienne est remise automatiquement.

Mettez aussi à jour l'application sur les postes : serveur et postes doivent avoir la même version.

---

## 9. Sauvegardes

- **Automatiques** : chaque nuit à 2 h, dans `/var/lib/nanya/sauvegardes` sur le VPS (30 jours).
- **À la demande** : `sudo nanya-sauvegarde`.
- **Copier les sauvegardes sur le PC**, conseillé chaque semaine :
  ```powershell
  scp "utilisateur@IP-DU-VPS:/var/lib/nanya/sauvegardes/*.dump" .
  ```
  (si l'accès est refusé : `sudo cp /var/lib/nanya/sauvegardes/*.dump ~/ && sudo chown $USER ~/*.dump` sur le VPS, puis copiez depuis `~/`).

**Restaurer une sauvegarde**, en cas de besoin :

```bash
sudo systemctl stop nanya
sudo -u postgres dropdb nanya
sudo -u postgres createdb -O nanya nanya
sudo -u postgres pg_restore -d nanya /var/lib/nanya/sauvegardes/nanya-AAAAMMJJ-HHMM.dump
sudo systemctl start nanya
```

Rappel : chaque poste garde aussi toutes les données en local. Même si le serveur était perdu, aucun poste ne perd rien. Il suffirait d'installer un nouveau serveur et d'y relier les postes, qui renverraient tout.

---

## 10. En cas de problème

| Constat | Que faire |
|---|---|
| L'application ne répond pas | `sudo systemctl status nanya`, puis `sudo journalctl -u nanya -n 100` |
| Redémarrer l'application | `sudo systemctl restart nanya` |
| « Certificat HTTPS non obtenu » | vérifier le DNS (étape 2), puis relancer `sudo bash deploiement/vps/install.sh …` |
| La construction échoue | relancer le script (une coupure réseau pendant le téléchargement des outils suffit à l'interrompre) ; le détail de l'erreur est affiché juste avant |
| Un poste affiche « Hors ligne » | vérifier internet sur le poste et l'adresse `https://…` dans un navigateur |
| « Clé de synchronisation refusée » | recopier la clé (étape 5) dans Administration → Synchronisation |
| Un poste affiche « À vérifier » | le message indique la cause, souvent un **même numéro CIMCO saisi deux fois** : corriger la saisie en double |
| Voir ce que le serveur a tranché | Administration → Synchronisation → **Historique des conflits** (pour information, rien à valider) |

Fichiers utiles sur le VPS :

| Chemin | Contenu |
|---|---|
| `/etc/nanya/nanya.env` | réglages et secrets (confidentiel) |
| `/opt/nanya/nanya-backend.jar` | l'application |
| `/var/lib/nanya/sauvegardes/` | les sauvegardes |
| `/etc/nginx/sites-available/nanya` | l'accès web |

---

## Annexe : installer sans construire sur le VPS

Si l'application a déjà été construite ailleurs (`backend/target/nanya-backend.jar`, voir `build.ps1`), posez le fichier à côté du script avant de lancer l'installation :

```bash
cp ~/nanya-backend.jar deploiement/vps/
sudo bash deploiement/vps/install.sh gestion.nanya.tg contact@nanya.tg
```

Pour une mise à jour à partir d'un fichier : `sudo nanya-mettre-a-jour ~/nanya-backend.jar`.
