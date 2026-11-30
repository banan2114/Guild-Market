#!/bin/bash
set -e
REPO="${GM_REPO:-/home/user/Guild-Market}"
H=/tmp/harness
W=/tmp/wasmjavac
LIBS=/tmp/libs
export SDK_JAR=$LIBS/jdk21-sdk-origmi.bin
cd "$W"
echo "== harness =="
node compile.mjs $LIBS/harness.jar $H/src 2>&1 | grep -E 'compile errors|wrote|ERROR' | head -5
echo "== stage main =="
rm -rf $H/stage/main $H/stage/test
mkdir -p $H/stage/main
(cd $REPO/src/main/java && tar cf - --exclude='ru/arena/guildmarket/GuildMarket.java' --exclude='ru/arena/guildmarket/network/MarketPackets.java' .) | (cd $H/stage/main && tar xf -)
cp -r $H/stub/net $H/stage/main/
find $H/stage/main -name '*.java' -exec sed -i 's/0x1\.0p-53/1.1102230246251565E-16/g' {} +
EXTRA_CLASSPATH_JARS=$LIBS/jdk21-extra.jar,$LIBS/gson.jar node compile.mjs $LIBS/mod-main.jar $H/stage/main 2>&1 | grep -E 'compile errors|wrote|ERROR' | head -8
echo "== stage test =="
mkdir -p $H/stage/test
cp -r $REPO/src/test/java/. $H/stage/test/
find $H/stage/test -name '*.java' -exec sed -i 's/0x1\.0p-53/1.1102230246251565E-16/g' {} +
EXTRA_CLASSPATH_JARS=$LIBS/jdk21-extra.jar,$LIBS/gson.jar,$LIBS/mod-main.jar,$LIBS/harness.jar node compile.mjs $LIBS/mod-tests.jar $H/stage/test 2>&1 | grep -E 'compile errors|wrote|ERROR' | head -8
echo "sources: $(ls $REPO/src/test/java/ru/arena/guildmarket/economy/*.java | wc -l)"
