#!/usr/bin/env bash
# 게임 규칙 테스트 (안드로이드 SDK 없이 실행 가능)
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$(mktemp -d)"
javac -encoding UTF-8 -d "$OUT" "$HERE/../app/src/main/java/com/galaga/GameLogic.java" "$HERE/GameLogicTest.java"
java -cp "$OUT" GameLogicTest
rm -rf "$OUT"
