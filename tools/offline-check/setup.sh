#!/bin/bash
# Воспроизводит офлайн-цепочку проверки модульных тестов Guild Market в среде без
# Maven Central / Gradle / Minecraft-зависимостей. Скачивает JRE 21, javac-wasm и Gson,
# собирает SDK и оснастку в /tmp. Исходники репозитория НЕ меняются.
# Запуск: sh tools/offline-check/setup.sh   (затем build.sh && run.sh)
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="${GM_REPO:-$(cd "$HERE/../.." && pwd)}"
DL=/tmp/dl; W=/tmp/wasmjavac; LIBS=/tmp/libs; H=/tmp/harness
mkdir -p "$DL" "$W" "$LIBS" "$H"

JDK_URL='https://files.pythonhosted.org/packages/a2/61/f3b5936908ff6de66c61aef69bf1074cb468fb883f5a0bb9e15e67a6b484/jdk4py-21.0.8.2-py3-none-manylinux_2_17_x86_64.whl'
NPM_URL='https://registry.npmjs.org/@browserrun/java/-/java-0.1.0.tgz'
GSON_URL='https://codeload.github.com/google/gson/tar.gz/refs/tags/gson-parent-2.10.1'
[ -f "$DL/jdk4py.whl" ] || curl -sSL -o "$DL/jdk4py.whl" "$JDK_URL"
[ -f "$DL/browserrun-java.tgz" ] || curl -sSL -o "$DL/browserrun-java.tgz" "$NPM_URL"
[ -f "$DL/gson.tgz" ] || curl -sSL -o "$DL/gson.tgz" "$GSON_URL"

[ -x /tmp/jdk21/jdk4py/java-runtime/bin/java ] || (mkdir -p /tmp/jdk21 && cd /tmp/jdk21 && unzip -q "$DL/jdk4py.whl")
[ -f "$W/package/compiler.wasm" ] || tar xzf "$DL/browserrun-java.tgz" -C "$W"
[ -d "$W/gson-gson-parent-2.10.1" ] || tar xzf "$DL/gson.tgz" -C "$W"

cp "$HERE/compile.mjs" "$HERE/mksdk.py" "$HERE/syntax-check.mjs" "$W/"
python3 "$W/mksdk.py"

# Gson из исходников (GsonBuildConfig.VERSION подставляется вместо ${project.version}).
rm -rf /tmp/gson-src && mkdir -p /tmp/gson-src
cp -r "$W/gson-gson-parent-2.10.1/gson/src/main/java/com" /tmp/gson-src/
sed 's/\${project.version}/2.10.1/' "$W/gson-gson-parent-2.10.1/gson/src/main/java-templates/com/google/gson/internal/GsonBuildConfig.java" \
  > /tmp/gson-src/com/google/gson/internal/GsonBuildConfig.java
(cd "$W" && EXTRA_CLASSPATH_JARS=$LIBS/jdk21-extra.jar node compile.mjs $LIBS/gson.jar /tmp/gson-src 2>&1 | grep -E 'compile errors|wrote')

# JUnit-совместимая оснастка + TestRunner + FabricLoader stub.
rm -rf "$H/src" "$H/stub" && mkdir -p "$H/src" "$H/stub"
cp -r "$HERE/shim/." "$H/src/"
cp -r "$HERE/stub/." "$H/stub/"
cp "$HERE/build.sh" "$HERE/run.sh" "$H/"
chmod +x "$H/build.sh" "$H/run.sh"
(cd "$W" && node compile.mjs $LIBS/harness.jar "$H/src" 2>&1 | grep -E 'compile errors|wrote')
echo "Готово. Проверка: GM_REPO=$REPO $H/build.sh && $H/run.sh"
