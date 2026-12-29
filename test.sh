#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
javac --release 17 -encoding UTF-8 -d "$work" src/main/java/io/github/whitemoon319/slx/yinli/{DexScan,Discovery}.java tests/Scan.java
java -Xmx480m -cp "$work" io.github.whitemoon319.slx.yinli.Scan "$@"
