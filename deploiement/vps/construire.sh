#!/usr/bin/env bash
# =============================================================================
#  NANYA Gestion — fabrique l'application (nanya-backend.jar) à partir du code source.
#
#  Usage : sudo bash construire.sh <dossier-du-depot>
#  Installe au besoin les outils de construction (JDK 17, Maven, Node.js 20), puis :
#    1. interface React   -> backend/src/main/resources/static
#    2. serveur Spring    -> backend/target/nanya-backend.jar
#  La construction se fait avec le compte de l'utilisateur qui a cloné le dépôt (pas en root).
#  Affiche en dernière ligne le chemin du jar produit.
# =============================================================================
set -euo pipefail

DEPOT="$(cd "${1:?Usage : construire.sh <dossier-du-depot>}" && pwd)"
[ -f "$DEPOT/backend/pom.xml" ] && [ -f "$DEPOT/frontend/package.json" ] || {
  echo "Ce dossier n'est pas le dépôt NANYA Gestion : $DEPOT" >&2; exit 1; }
[ "$(id -u)" -eq 0 ] || { echo "Lancez avec sudo." >&2; exit 1; }

# Propriétaire du dépôt : c'est lui qui construit (évite des fichiers root dans son clone).
PROPRIO="$(stat -c %U "$DEPOT")"
en_proprio() { if [ "$PROPRIO" = "root" ]; then bash -c "$1"; else sudo -u "$PROPRIO" -H bash -c "$1"; fi; }

echo "==> Outils de construction" >&2
export DEBIAN_FRONTEND=noninteractive
paquets=()
command -v javac >/dev/null 2>&1 || paquets+=(openjdk-17-jdk-headless)
command -v mvn   >/dev/null 2>&1 || paquets+=(maven)
command -v curl  >/dev/null 2>&1 || paquets+=(curl)
if [ ${#paquets[@]} -gt 0 ]; then
  apt-get update -q >&2
  apt-get install -y -q "${paquets[@]}" >&2
fi
# Vite 5 demande Node.js 18 ou plus ; les versions des dépôts Ubuntu sont souvent plus anciennes.
majeur_node() { node -v 2>/dev/null | sed -E 's/^v([0-9]+).*/\1/' || echo 0; }
if [ "$(majeur_node)" -lt 18 ] 2>/dev/null || ! command -v node >/dev/null 2>&1; then
  echo "    installation de Node.js 20" >&2
  curl -fsSL https://deb.nodesource.com/setup_20.x | bash - >&2
  apt-get install -y -q nodejs >&2
fi

echo "==> 1/2 Interface (React)" >&2
en_proprio "cd '$DEPOT/frontend' && npm ci --no-audit --no-fund && npm run build" >&2

echo "==> 2/2 Serveur (Spring Boot)" >&2
en_proprio "cd '$DEPOT/backend' && mvn -q -B package -DskipTests" >&2

JAR="$DEPOT/backend/target/nanya-backend.jar"
[ -f "$JAR" ] || { echo "Construction échouée : $JAR absent" >&2; exit 1; }
echo "$JAR"
