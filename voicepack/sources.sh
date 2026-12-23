#!/usr/bin/env bash
# Packs the source of the parts that voicepack/THIRD_PARTY.txt marks [S]: what the GPL asks to go with every release of the
# voice pack. The commits are those the binaries in build.gradle.kts were made from; change them together.
#
# Usage: voicepack/sources.sh <file.tar>
set -euo pipefail
out=$(realpath -m "$1")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

packed=()
pack() { # name, repository, commit
  git init --quiet "$work/$1"
  git -C "$work/$1" fetch --quiet --depth 1 "https://github.com/$2" "$3"
  git -C "$work/$1" archive --format=tar.gz --prefix="$1/" --output="$work/$1.tar.gz" "$3"
  packed+=("$1.tar.gz")
}
pack espeak-ng-1.52.0.1 csukuangfj/espeak-ng ed530aa113046142eb5115cf2fc9157854d0ffe1
pack piper-phonemize-1.6.1 csukuangfj/piper-phonemize 5f92f0be450da6d26bf0321f814411b1369f1e49
pack sherpa-onnx-2.0.4 k2-fsa/sherpa-onnx 4d40f91e0ddedf4bc7937aee5a2ca5862785a745

here=$(dirname "$(realpath "$0")")
cp "$here/LICENSE" "$here/THIRD_PARTY.txt" "$work"
tar -cf "$out" -C "$work" LICENSE THIRD_PARTY.txt "${packed[@]}"
