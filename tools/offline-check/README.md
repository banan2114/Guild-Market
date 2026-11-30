# Офлайн-проверка модульных тестов

Воспроизводимая цепочка для среды **без доступа к Maven Central / maven.fabricmc.net /
services.gradle.org**, где невозможны полная сборка Gradle, `runClient` и worldSmoke.
Это НЕ замена канонической проверки `./gradlew test` (JUnit 5.11.4) — границы честно
описаны в `docs/TESTING.ru.md`.

## Что здесь

- `setup.sh` — скачивает Temurin 21 JRE (jdk4py, PyPI), javac-wasm (`@browserrun/java`,
  npm) и исходники Gson 2.10.1 (codeload.github.com); собирает SDK java.base с
  **оригинальным** module-info из classlib пакета, extra-jar прочих модулей, gson.jar
  и JUnit-совместимую оснастку. Всё кладёт в `/tmp`.
- `mksdk.py` — парсер jimage (`lib/modules` JRE) и сборка SDK/extra-jar.
- `compile.mjs` — драйвер javac-wasm (`createCompiler/setSdk/addJarFile/addSourceFile/
  onDiagnostic/compile/getOutputJar`).
- `syntax-check.mjs` — синтаксическая проверка клиентских/адаптерных исходников
  (ошибки символов Minecraft ожидаемы; синтаксических быть не должно).
- `shim/` — минимальные `org.junit.jupiter.api` (Test/Executable/Assertions/io.TempDir)
  и `runner.TestRunner` (reflection-запуск, @TempDir на метод). Семантика утверждений
  повторяет JUnit для используемого подмножества.
- `stub/` — `net.fabricmc.loader.api.FabricLoader` (config dir из
  `-Dguildmarket.testConfigDir`).
- `build.sh` — staging-копии исходников main (без Minecraft-адаптеров) и test с заменой
  `0x1.0p-53` на точный десятичный эквивалент (обход известного бага wasm-javac:
  hex-литералы компилируются в NaN). **Исходники репозитория не меняются.**
- `run.sh` — прогон всех тестовых классов, печатает `==== RESULT: n passed, m failed ====`.

## Запуск

```sh
sh tools/offline-check/setup.sh
/tmp/harness/build.sh && /tmp/harness/run.sh
# ==== RESULT: 189 passed, 0 failed ====
```

Путь репозитория переопределяется `GM_REPO=/path/to/repo`.

## Известные границы

- Minecraft-адаптеры (`GuildMarket.java`, `network/`, `client/`, `smoke/`) офлайн не
  компилируются (нужны зависимости Minecraft); для них — `syntax-check.mjs`.
- Дефект hex-литералов принадлежит опубликованному wasm-javac, а не репозиторию;
  на настоящем javac/Gradle отсутствует.
- До релиза обязательны полная сборка Gradle, настоящий JUnit-прогон, `runClient
  -PuiSmoke` и worldSmoke в загруженном одиночном мире.
