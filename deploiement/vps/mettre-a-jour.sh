#!/usr/bin/env bash
# NANYA Gestion — mise à jour du serveur central.
#
#   sudo nanya-mettre-a-jour                 # récupère la dernière version sur GitHub (git pull),
#                                            # la construit et l'installe
#   sudo nanya-mettre-a-jour fichier.jar     # installe un nanya-backend.jar déjà construit
#
# Une sauvegarde est faite avant ; si la nouvelle version ne démarre pas, l'ancienne est remise.
set -euo pipefail
APP=/opt/nanya/nanya-backend.jar
[ "$(id -u)" -eq 0 ] || { echo "Lancez avec sudo."; exit 1; }

NOUVEAU="${1:-}"
if [ -z "$NOUVEAU" ]; then
  DEPOT="$(cat /etc/nanya/depot 2>/dev/null || true)"
  [ -n "$DEPOT" ] && [ -d "$DEPOT/.git" ] || {
    echo "Dépôt inconnu. Usage : sudo nanya-mettre-a-jour /chemin/vers/nanya-backend.jar"; exit 1; }
  PROPRIO="$(stat -c %U "$DEPOT")"
  echo "==> Récupération de la dernière version ($DEPOT)"
  if [ "$PROPRIO" = "root" ]; then git -C "$DEPOT" pull --ff-only; else sudo -u "$PROPRIO" -H git -C "$DEPOT" pull --ff-only; fi
  echo "==> Construction"
  NOUVEAU="$(bash /usr/local/lib/nanya/construire.sh "$DEPOT" | tail -n 1)"
fi
[ -f "$NOUVEAU" ] || { echo "Fichier introuvable : $NOUVEAU"; exit 1; }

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
