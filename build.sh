#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${SLX_API_JAR:?Provide SuperLyricX 1.0.0 plugin-api classes.jar}" "${XPOSED_JAR:?Provide libxposed API 102 classes.jar}" "${ANDROID_JAR:?Provide android.jar}"
cp="$SLX_API_JAR:$XPOSED_JAR:$ANDROID_JAR${EXTRA_CP:+:$EXTRA_CP}"
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
mkdir -p "$out/classes" "$out/dex"
kotlinc -no-stdlib -no-reflect -jvm-target 17 -Xskip-metadata-version-check -cp "$cp" $(find src/main/kotlin -name '*.kt') -d "$out/classes"
cp="$out/classes:$cp"
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -encoding UTF-8 -cp "$cp" -d "$out/classes" $(find src/main/java -name '*.java')
jar cf "$out/code.jar" -C "$out/classes" .
d8 --classpath "$HOOK_KT" --classpath "$HOOK_XP" --classpath "$KOTLIN_STDLIB" --release --min-api 30 --lib "$ANDROID_JAR" --classpath "$SLX_API_JAR" --classpath "$XPOSED_JAR" --output "$out/dex" "$out/code.jar"
python3 package.py "$out/dex/classes.dex" "${SLXP_OUT:-build}"
