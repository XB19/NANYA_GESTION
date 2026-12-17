#!/usr/bin/env bash
# =============================================================================
#  NANYA Gestion — installation du serveur central sur un VPS Ubuntu 22.04 / 24.04
#
#  Usage, depuis le dépôt cloné (l'application est fabriquée à partir du code) :
#     git clone https://github.com/XB19/NANYA_GESTION.git && cd NANYA_GESTION
#     sudo bash deploiement/vps/install.sh gestion.exemple.tg contact@exemple.tg
#
#  Ou avec un nanya-backend.jar déjà construit, posé à côté du script (ou donné en 3e argument).
#
#  Le nom de domaine doit déjà pointer vers l'adresse IP du VPS (enregistrement DNS A).
#  Le script peut être relancé sans danger : il ne recrée pas ce qui existe déjà.
# =============================================================================
set -euo pipefail

DOMAINE="${1:-}"
EMAIL="${2:-}"
DOSSIER_SCRIPT="$(cd "$(dirname "$0")" && pwd)"
JAR_SOURCE="${3:-$DOSSIER_SCRIPT/nanya-backend.jar}"
DEPOT="$(cd "$DOSSIER_SCRIPT/../.." && pwd)"

APP=/opt/nanya
DONNEES=/var/lib/nanya
CONF=/etc/nanya
ENV_FILE=$CONF/nanya.env
UTILISATEUR=nanya
PORT_APP=8085
BASE=nanya
ROLE_BASE=nanya

vert()  { printf '\033[1;32m%s\033[0m\n' "$*"; }
jaune() { printf '\033[1;33m%s\033[0m\n' "$*"; }
rouge() { printf '\033[1;31m%s\033[0m\n' "$*"; }
etape() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }

[ "$(id -u)" -eq 0 ] || { rouge "Lancez ce script avec sudo."; exit 1; }
[ -n "$DOMAINE" ] && [ -n "$EMAIL" ] || {
  rouge "Usage : sudo bash install.sh <nom-de-domaine> <email>"
  echo  "Exemple : sudo bash install.sh gestion.nanya.tg contact@nanya.tg"
  exit 1
}
if [ ! -f "$JAR_SOURCE" ] && [ ! -f "$DEPOT/backend/pom.xml" ]; then
  rouge "Ni nanya-backend.jar à côté du script, ni le code source du dépôt : clonez le dépôt GitHub (voir GUIDE.md)."
  exit 1
fi

secret() { openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c "$1"; }

etape "1/8 Paquets système (Java 17, PostgreSQL, Nginx, Certbot, pare-feu)"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q openjdk-17-jre-headless postgresql nginx certbot python3-certbot-nginx ufw openssl curl

etape "2/8 Utilisateur et dossiers"
id "$UTILISATEUR" >/dev/null 2>&1 || useradd --system --home "$DONNEES" --shell /usr/sbin/nologin "$UTILISATEUR"
mkdir -p "$APP" "$DONNEES/sauvegardes" "$CONF"
chown -R "$UTILISATEUR:$UTILISATEUR" "$DONNEES"
chmod 750 "$DONNEES"

etape "3/8 Secrets (générés une seule fois, gardés dans $ENV_FILE)"
NOUVEAU=0
if [ ! -f "$ENV_FILE" ]; then
  NOUVEAU=1
  MDP_BASE="$(secret 32)"
  cat > "$ENV_FILE" <<CONFIG
# NANYA Gestion — serveur central. Fichier confidentiel (lecture root et nanya seulement).
NANYA_PORT=$PORT_APP
NANYA_ADDRESS=127.0.0.1
NANYA_DB_URL=jdbc:postgresql://localhost:5432/$BASE
NANYA_DB_USER=$ROLE_BASE
NANYA_DB_PASSWORD=$MDP_BASE
NANYA_DB_AUTO_CREATE=false
NANYA_JWT_SECRET=$(secret 64)
NANYA_ADMIN_PASSWORD=$(secret 14)
NANYA_SYNC_ROLE=SERVEUR
NANYA_SYNC_CLE=$(secret 40)
CONFIG
fi
chown root:"$UTILISATEUR" "$ENV_FILE"
chmod 640 "$ENV_FILE"
# shellcheck disable=SC1090
. "$ENV_FILE"

etape "4/8 Base de données PostgreSQL"
if ! sudo -u postgres psql -tAc "select 1 from pg_roles where rolname='$ROLE_BASE'" | grep -q 1; then
  sudo -u postgres psql -q -c "create role $ROLE_BASE login password '$NANYA_DB_PASSWORD'"
fi
if ! sudo -u postgres psql -tAc "select 1 from pg_database where datname='$BASE'" | grep -q 1; then
  sudo -u postgres createdb -O "$ROLE_BASE" -E UTF8 "$BASE"
fi

etape "5/8 Application"
if [ ! -f "${3:-}" ] && [ -f "$DEPOT/backend/pom.xml" ] && [ ! -f "$DOSSIER_SCRIPT/nanya-backend.jar" ]; then
  echo "Construction de l'application à partir du code (quelques minutes la première fois)..."
  JAR_SOURCE="$(bash "$DOSSIER_SCRIPT/construire.sh" "$DEPOT" | tail -n 1)"
  # Mémorise le dépôt pour les mises à jour (sudo nanya-mettre-a-jour, sans argument)
  echo "$DEPOT" > "$CONF/depot"
fi
install -m 644 "$JAR_SOURCE" "$APP/nanya-backend.jar"
mkdir -p /usr/local/lib/nanya
install -m 755 "$DOSSIER_SCRIPT/construire.sh" /usr/local/lib/nanya/construire.sh
install -m 755 "$DOSSIER_SCRIPT/sauvegarde.sh" /usr/local/bin/nanya-sauvegarde
install -m 755 "$DOSSIER_SCRIPT/mettre-a-jour.sh" /usr/local/bin/nanya-mettre-a-jour
cat > /etc/systemd/system/nanya.service <<UNIT
[Unit]
Description=NANYA Gestion - serveur central
After=network.target postgresql.service
Requires=postgresql.service

[Service]
User=$UTILISATEUR
WorkingDirectory=$DONNEES
EnvironmentFile=$ENV_FILE
ExecStart=/usr/bin/java -Xms256m -Xmx768m -Duser.home=$DONNEES -jar $APP/nanya-backend.jar
SuccessExitStatus=143
Restart=always
RestartSec=10
NoNewPrivileges=true
ProtectSystem=full
PrivateTmp=true

[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable --now nanya
systemctl restart nanya

echo -n "Démarrage de l'application"
for _ in $(seq 1 60); do
  if curl -fs "http://127.0.0.1:$PORT_APP/actuator/health" >/dev/null; then echo; vert "Application démarrée."; break; fi
  echo -n "."; sleep 3
done
curl -fs "http://127.0.0.1:$PORT_APP/actuator/health" >/dev/null || {
  echo; rouge "L'application ne répond pas. Consultez : journalctl -u nanya -n 100"; exit 1; }

etape "6/8 Nginx (accès web) et certificat HTTPS"
cat > /etc/nginx/sites-available/nanya <<NGINX
limit_req_zone \$binary_remote_addr zone=nanya_connexion:10m rate=10r/m;

server {
    listen 80;
    server_name $DOMAINE;

    # Reçus (photos, PDF) jusqu'à 10 Mo, envois de synchronisation
    client_max_body_size 12m;

    # Freine les essais de mots de passe
    location = /api/auth/login {
        limit_req zone=nanya_connexion burst=5 nodelay;
        proxy_pass http://127.0.0.1:$PORT_APP;
        include /etc/nginx/proxy_params;
    }

    location / {
        proxy_pass http://127.0.0.1:$PORT_APP;
        include /etc/nginx/proxy_params;
        proxy_read_timeout 180s;
        proxy_send_timeout 180s;
    }
}
NGINX
ln -sf /etc/nginx/sites-available/nanya /etc/nginx/sites-enabled/nanya
rm -f /etc/nginx/sites-enabled/default
nginx -t
systemctl reload nginx
if ! certbot certificates 2>/dev/null | grep -q "Domains: $DOMAINE"; then
  certbot --nginx -d "$DOMAINE" --non-interactive --agree-tos -m "$EMAIL" --redirect || {
    jaune "Certificat HTTPS non obtenu : vérifiez que $DOMAINE pointe bien vers ce serveur, puis relancez le script."
  }
fi

etape "7/8 Pare-feu (SSH et web seulement)"
ufw allow OpenSSH >/dev/null
ufw allow 'Nginx Full' >/dev/null
ufw --force enable >/dev/null
vert "Pare-feu actif : ports 22, 80 et 443 ouverts, tout le reste fermé."

etape "8/8 Sauvegarde automatique chaque nuit à 2 h (30 jours gardés)"
echo "0 2 * * * root /usr/local/bin/nanya-sauvegarde >> /var/log/nanya-sauvegarde.log 2>&1" > /etc/cron.d/nanya-sauvegarde
chmod 644 /etc/cron.d/nanya-sauvegarde
/usr/local/bin/nanya-sauvegarde >/dev/null && vert "Première sauvegarde faite dans $DONNEES/sauvegardes"

echo
vert "================================================================="
vert " Serveur central NANYA installé : https://$DOMAINE"
vert "================================================================="
echo
echo " Sur chaque poste : Administration > Synchronisation"
echo "   Mode : Relié au serveur central"
echo "   Adresse du serveur : https://$DOMAINE"
echo "   Clé de synchronisation : $NANYA_SYNC_CLE"
echo
if [ "$NOUVEAU" -eq 1 ]; then
  echo " Accès web (navigateur) : https://$DOMAINE"
  echo "   Identifiant : admin   Mot de passe provisoire : $NANYA_ADMIN_PASSWORD"
  echo "   (changement demandé à la première connexion ; dès qu'un poste se"
  echo "    synchronise, les comptes et mots de passe des postes s'appliquent)"
  echo
fi
jaune " Notez la clé dans un endroit sûr. Pour la revoir : sudo grep SYNC_CLE $ENV_FILE"
