#!/usr/bin/env bash
# NANYA Gestion — sauvegarde de la base du serveur central (lancée chaque nuit par cron).
# Les 30 dernières sauvegardes sont gardées dans /var/lib/nanya/sauvegardes.
set -euo pipefail
DOSSIER=/var/lib/nanya/sauvegardes
GARDER=30
mkdir -p "$DOSSIER"
FICHIER="$DOSSIER/nanya-$(date +%Y%m%d-%H%M).dump"
sudo -u postgres pg_dump -F c -d nanya -f "/tmp/nanya-sauvegarde.dump"
mv /tmp/nanya-sauvegarde.dump "$FICHIER"
chown nanya:nanya "$FICHIER"
chmod 640 "$FICHIER"
ls -1t "$DOSSIER"/nanya-*.dump | tail -n +$((GARDER + 1)) | xargs -r rm -f
echo "$(date '+%F %T') sauvegarde : $FICHIER ($(du -h "$FICHIER" | cut -f1))"
