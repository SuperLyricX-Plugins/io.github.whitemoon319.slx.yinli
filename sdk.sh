#!/usr/bin/env bash
# Build the compile-only SDK from a local checkout. Do not ship these jars in the plugin.
set -euo pipefail
: "${HOOK_KT:?HookTool 4.0.0 hooktool-kt classes.jar}" "${HOOK_XP:?HookTool 4.0.0 hooktool-xposed classes.jar}" "${HOST_SRC:?SuperLyricX source directory}" "${ANDROID_JAR:?android.jar}" "${DEXKIT_JAR:?DexKit classes.jar}" "${XPOSED_JAR:?libxposed classes.jar}" "${KOTLIN_STDLIB:?kotlin-stdlib.jar}"
api="$HOST_SRC/plugin-api/src/main/kotlin/com/hchen/superlyricx/plugin/api"
core="$HOST_SRC/core-plugin/src/main/kotlin/com/hchen/superlyricx/plugin"
mkdir -p build
kotlinc -no-stdlib -no-reflect -jvm-target 17 -Xjvm-default=all -Xskip-metadata-version-check -cp "$ANDROID_JAR:$KOTLIN_STDLIB:$DEXKIT_JAR:$XPOSED_JAR" "$api"/*.kt -d build/api.jar
export SLX_API_JAR="$PWD/build/api.jar" EXTRA_CP="$KOTLIN_STDLIB:$DEXKIT_JAR:$HOOK_KT:$HOOK_XP"
bash build.sh
if [[ ${BUILD_DEVICE_TESTS:-0} == 1 ]]; then
  kotlinc -no-stdlib -no-reflect -jvm-target 17 -cp "$ANDROID_JAR:$KOTLIN_STDLIB:$SLX_API_JAR" "$core"/format/*.kt "$core"/loader/*.kt -d build/loader.jar
  mkdir -p build/test
  java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -encoding UTF-8 -cp "$ANDROID_JAR:$KOTLIN_STDLIB:$SLX_API_JAR:$XPOSED_JAR:$DEXKIT_JAR:build/loader.jar" -d build/test tests/{Device,SongInfo,Playback}.java
  jar cf build/test.jar -C build/test .
  d8 --min-api 30 --lib "$ANDROID_JAR" --classpath "$SLX_API_JAR" --classpath "$DEXKIT_JAR" --output build/device.jar build/test.jar build/loader.jar "$XPOSED_JAR" "$KOTLIN_STDLIB"
fi
