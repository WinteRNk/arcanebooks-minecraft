#!/usr/bin/env bash
set -euo pipefail
if [[ $# != 2 ]]; then
    echo 'Uso: bash tests/paper/compilar.sh <servidor-Paper-de-pruebas> <jar-de-salida>' >&2
    exit 2
fi
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
server="$(cd "$1" && pwd)"
output="$2"
if [[ ! -d "$server/libraries" ]]; then
    echo 'Inicia primero el servidor Paper desechable para que prepare sus dependencias.' >&2
    exit 2
fi
tmp="$(mktemp -d)"
trap 'rm -r -- "$tmp"' EXIT
cp="$(find -H "$server/libraries" -name '*.jar' -printf '%p:' | sed 's/:$//')"
if [[ -z "$cp" ]]; then
    echo 'No hay dependencias de Paper en libraries/.' >&2
    exit 2
fi
javac -proc:none --release 25 -encoding UTF-8 -cp "$cp" -d "$tmp" "$here/ToolChecks.java"
jar --create --file "$output" -C "$tmp" . -C "$here" plugin.yml
