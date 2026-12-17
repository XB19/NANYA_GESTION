#!/usr/bin/env bash
# NANYA Gestion — mise à jour du serveur central avec un nouveau nanya-backend.jar.
# Usage : sudo nanya-mettre-a-jour /chemin/vers/nanya-backend.jar
# Une sauvegarde est faite avant ; en cas d'échec, l'ancienne version est remise.
set -euo pipefail
NOUVEAU="${1:-}"
APP=/opt/nanya/nanya-backend.jar
[ "$(id -u)" -eq 0 ] || { echo "Lancez avec sudo."; exit 1; }
[ -f "$NOUVEAU" ] || { echo "Usage : sudo nanya-mettre-a-jour /chemin/vers/nanya-backend.jar"; exit 1; }

echo "==> Sauvegarde avant mise à jour"
/usr/local/bin/nanya-sauvegarde
cp "$APP" "$APP.precedent"

echo "==> Installation de la nouvelle version"
install -m 644 "$NOUVEAU" "$APP"
systemctl restart nanya
for _ in $(seq 1 60); do
  if curl -fs http://127.0.0.1:8085/actuator/health >/dev/null; then
    echo "Mise à jour réussie."
    exit 0
  fi
  sleep 3
done

echo "La nouvelle version ne démarre pas : retour à la version précédente."
cp "$APP.precedent" "$APP"
systemctl restart nanya
echo "Détails de l'erreur : journalctl -u nanya -n 200"
exit 1
