#!/usr/bin/env bash
# Downloads the offline neural voice runtime and the Persian voice into the project (used by GitHub Actions).
# Voice: Piper fa_IR-amir-medium (dataset CC0, repo MIT). Runtime: sherpa-onnx (Apache-2.0).
# espeak-ng-data (GPL-3, text->phoneme rules) is taken from a sherpa-onnx Piper package; fine for personal / non-commercial use.
set -euo pipefail
cd "$(dirname "$0")/.."
V=2.0.3
mkdir -p app/libs
[ -f app/libs/sherpa-onnx-$V.aar ] || curl -fL --retry 3 -o app/libs/sherpa-onnx-$V.aar \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/v$V/sherpa-onnx-$V.aar
D=app/src/main/assets/teacher/voices/fa_amir
if [ ! -f $D/tokens.txt ]; then
  mkdir -p $D
  B=https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/amir/medium
  curl -fL --retry 3 -o $D/model.onnx $B/fa_IR-amir-medium.onnx
  curl -fL --retry 3 -o $D/model.onnx.json $B/fa_IR-amir-medium.onnx.json
  curl -fL --retry 3 -o $D/MODEL_CARD $B/MODEL_CARD || echo "Piper fa_IR amir medium - dataset CC0 - repo MIT" > $D/MODEL_CARD
  T=$(mktemp -d)
  curl -fL --retry 3 -o $T/p.tar.bz2 https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-low.tar.bz2
  tar xjf $T/p.tar.bz2 -C $T
  cp -r $T/vits-piper-en_US-amy-low/espeak-ng-data $D/
  pip install --quiet onnx
  python3 tools/piper_to_sherpa.py $D
fi
ls -la $D
