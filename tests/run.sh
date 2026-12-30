#!/usr/bin/env bash
set -euo pipefail
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
base="app/src/main/java/com/qwermz33/drumstudio"
javac -d "$tmp" "$base/Notation.java" "$base/ChannelMap.java" "$base/Trace.java" "$base/Meter.java" "$base/Lab.java" "$base/Osc.java" "$base/HitDetector.java" "$base/X32Client.java" tests/StudioTest.java
java -cp "$tmp" com.qwermz33.drumstudio.StudioTest
