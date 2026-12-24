#!/usr/bin/env bash
# Takes two stills a second from a film and puts 100 on each sheet: tools/stills.sh film.webm name
set -euo pipefail
out="$(dirname "$0")/../src/main/resources/META-INF/resources/stills/$2"
mkdir -p "$out"
ffmpeg -v error -y -threads 6 -i "$1" -vf 'fps=2,scale=320:134:flags=lanczos,tile=10x10' -q:v 5 "$out/%02d.jpg"
