# Ladies Explorer Android

Native, lokal genutzte Android-App mit Kotlin, Jetpack Compose / Material 3 Expressive, Rust, UniFFI und SQLite. Die App verwaltet ihren eigenen nativen Datenbestand; Produktgrenzen siehe unten. Kein separater Server, kein Python-/Flask-/Node.js-Runtime, keine Cloud-Datenbank.

## Produkt

Entdecken, Suche, Profile, Medien, Personen, gespeicherte Suchen, Karte und lokale Diagnose. Verbindlicher Funktionsumfang und Grenzen: [PRODUCT.md](.project/PRODUCT.md). Offene Aufgaben, Reihenfolge und Abnahmekriterien stehen im [Arbeitsregister](.project/ROADMAP.md); abgeschlossene Arbeiten und Prüfbelege in Git und den zugehörigen PRs.

## Aktive Weiterentwicklung

Den nächsten ausführbaren Schritt dem [Arbeitsregister](.project/ROADMAP.md) entnehmen. Einstieg für Agenten: [AGENTS.md](AGENTS.md).

## Designreferenz

[Design Reference v3](design-referenz/README.md) ist die offline nutzbare, synthetische HTML/CSS-Illustration der ursprünglichen visuellen Richtung. Sie ist kein aktuelles Soll; insbesondere native Pure-Flächen, Formen und Interaktionshierarchie richten sich nach dem weiterentwickelten Designvertrag. Verbindliches UI-/UX-Soll: [DESIGN](DESIGN.md); technischer Ist-Stand: [ARCHITECTURE](.project/ARCHITECTURE.md); offene Aufgaben: [ROADMAP](.project/ROADMAP.md). Die Referenz ist keine WebView-App und führt keine echten Quellenzugriffe aus.

## Architektur

Technische Architektur und Grenzen: [ARCHITECTURE.md](.project/ARCHITECTURE.md). Gradle baut die native Bibliothek und Bindings für das APK.

## Build und Installation

### Voraussetzungen

- Java 21, Android SDK Platform 37.0 (Paket `platforms;android-37.0`), NDK 29.0.14206865, Rust 1.99.0 und cargo-ndk 4.1.2.
- Maßgebliche Konfiguration: [Gradle-App-Build](app/build.gradle.kts), [Android-Versionen](gradle/libs.versions.toml), [Rust-Toolchain](rust/rust-toolchain.toml), [CI-Workflow](.github/workflows/android.yml). Android Studio kann das Repository direkt öffnen.

### Lokaler Debug-Build (macOS/Linux)

```sh
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
./gradlew :app:assembleDebug -Pladies.abis=arm64-v8a
```

### APK und Installation

- Ausgabe: `app/build/outputs/apk/debug/`. Für x86_64-Emulatoren die passende ABI bauen.
- Ohne lokale Android-/Rust-Toolchain: [GitHub Actions](https://github.com/Justify87/ladies-explorer-android/actions) → Android and Rust → Run workflow (Branch auswählen). Nach erfolgreichem manuellem Lauf steht `ladies-explorer-android-arm64-debug` 7 Tage zum Download bereit.
- Debug besitzt eine eigene Application-ID; Debug und Release lassen sich getrennt installieren.

## Prüfung / CI

Der [Android-and-Rust-Workflow](.github/workflows/android.yml) prüft in **Core and contracts** und **Android integration** unabhängig Rust fmt/test/clippy, Quellen- und APK-Architekturverträge, native synthetische Fixtures, ARM64-Rust/UniFFI, Debug- und Instrumentierungstest-APK, JVM-Tests und Lint. Gradle führt die Aufgaben gemeinsam mit `--continue` aus. Cargo.lock ist maßgeblich. Instrumentierungstests werden gebaut, nicht automatisch auf einem Gerät ausgeführt.

Auslöser, schmale Dispatch-Läufe (`scope`, `test_filter`), `docs`-/`full`-Klassifizierung, Artefakte, Merge-Gate und Branchschutz regelt ausschließlich [WORKFLOWS](.project/WORKFLOWS.md).

### Build-Caches

Gradle Enhanced Caching und getrennte Host-/Android-Rust-Caches werden verwendet. Der Host-Job nutzt `Swatinem/rust-cache`; Android nutzt `actions/cache/restore` und `actions/cache/save`, getrennt nach effektivem Rust-/Host-Compiler, NDK/API und Build-/Cargo-Konfiguration. Der Fallback bleibt auf dieselbe native Toolchain beschränkt. Nur nach erfolgreichem Build und mit vorhandenen Android-Release- und Host-Debug-Abhängigkeiten wird ein fehlender Cache gespeichert; Cargo entfernt zuvor die eigenen Workspace-Artefakte. Unbenutzte vorinstallierte Rust-Versionen sind kein Android-Cache-Input. Externe Fork-PRs schreiben nicht in die Caches. SDK/NDK werden nur bei fehlender oder ungültiger Installation nachinstalliert. Der Gradle Configuration Cache bleibt im regulären Build deaktiviert.

`cargoBuild<Variant>` und `uniffiBindgen<Variant>` nutzen bei `-Pladies.nativeCache=true` auf kontrollierten GitHub-hosted Linux-X64-Runnern den Gradle-Task-Output-Cache. Eingaben umfassen Rust-Workspace/Ressourcen, Lockfile, Toolchain, definierte Umgebung, Compiler-/Linker-/libc-Versionen, Rust-Targets, relevante NDK/API/ABI-/Generatoridentitäten und für Bindings die tatsächlichen Bibliotheksbytes. Die Runner-Image-Version ist nur Aktivierungsvoraussetzung, kein Cache-Key; unveränderte Tool-Versionsstrings können Änderungen an Host-Headern/Systembibliotheken nicht vollständig abbilden. Bei Verdacht `-Pladies.nativeCache=false` verwenden. Lokal bzw. in unkontrollierter Umgebung bleibt normale Cargo-Wiederverwendung ohne Gradle-Output-Cache/UP-TO-DATE für diese Tasks erhalten. Maßgeblich ist [app/build.gradle.kts](app/build.gradle.kts).

### Optionale CI-Diagnose

Optionale Diagnosewerkzeuge, ausschließlich per manuellem Start (beide Inputs standardmäßig false; zulässige Scopes: [WORKFLOWS §2](.project/WORKFLOWS.md#2-schmale-ci-iteration-githubworkflowsandroidyml)):

- `verify_native_cache=true`: [Native Cache-Probe](tools/verify-native-cache.sh) mit separatem Checkout, Wiederherstellung, Bytevergleich und Input-Invalidierungen; gemeinsamer Probe-Cache schreibgeschützt.
- `measure_android_build=true`: [Build-Messung](tools/measure-android-build.sh) mit Gradle-Cache-Key- und Cargo-Fingerprint-Diagnostik, Kotlin-/Gradle-Berichten und isoliertem Configuration-Cache-Experiment.

### Lokale Prüfungen

**CI-Scope und Architektur:**

```sh
python3 -m unittest discover -s tools -p test_ci_scope.py
python3 -m unittest discover -s tools -p test_check_architecture.py
python3 tools/check_architecture.py
```

**Rust-Formatierung, Tests und Lint:**

```sh
(cd rust && cargo fmt --all -- --check && cargo test --workspace --locked && cargo clippy --workspace --all-targets --locked)
```

**Android-Build, Test-APKs, JVM-Tests und Lint:**

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug -Pladies.abis=arm64-v8a --stacktrace --continue --profile
```

Die CI prüft die in [ARCHITECTURE.md](.project/ARCHITECTURE.md#10-automatisierte-architekturverträge) beschriebenen Architekturverträge im bestehenden Core-Job und am tatsächlich erzeugten ARM64-Debug-APK vor dem Upload. Lokal nach dem Build: `python3 tools/check_architecture.py --apk app/build/outputs/apk/debug/app-debug.apk --apkanalyzer "$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" --aapt2 /pfad/zum/sdk/build-tools/version/aapt2`. Prüfgrenzen und konkrete Regeln stehen im verlinkten Architekturvertrag.

Eine grüne CI beweist keine funktionierende reale Website-Suche oder native Geräte-UX. Geräteprüfaufgaben werden nach der [Geräte-Merge-Regel](.project/WORKFLOWS.md#1-pr--und-branch-lebenszyklus) abgeschlossen; nach Installation unter Einstellungen Datenbankstatus (Schema v3) kontrollieren.

## Lokale Diagnose

- Unter Einstellungen → Diagnose INFO/DEBUG-Log oder HTTP-Aufzeichnung bewusst aktivieren; TXT/HAR speichern oder teilen. Firefox DevTools → Netzwerk → HAR importieren.
- Headerzeit umfasst Verbindung und Redirects, nicht isolierte Serverwartezeit/TTFB. HAR stellt sie aggregiert als `wait` dar; DNS-/TCP-/TLS-Einzelphasen nicht erfinden.
- Pagination-Pause ist keine Parserzeit; Cachetreffer erzeugen keine Requests.
- Messungen mit Ausgangscommit, Operation und Bedingungen belegen. Keine privaten Profile, Antworten, HARs oder Logs in Git.

## Synthetische Testdaten

Die CI erzeugt eine isolierte native Android-v3-Testdatenbank ohne Nutzerimport oder Migration:

```sh
python3 tools/m05-reference.py /tmp/m05-reference --clock 2026-11-18T12:00:00+00:00
(cd rust && M05_REFERENCE_DB=/tmp/m05-reference/ladies.sqlite cargo test --workspace --locked m05_native_reference_fixture -- --ignored)
```

Acht künstliche Personen, neun Inserate, 18 Snapshots, Präferenz-/Favorit-Kombinationen, geometrische Medien, example.invalid; `scenarios.json` enthält stabile IDs und Szenarien. Aktuelle Watchlist: Uhrzeit weglassen. Der opt-in-Rust-Test öffnet diese native Datenbank und prüft Schema, Medienpfad, Präferenz, Notiz, Snapshot-Anzahl und Fremdschlüssel, keine Geräte-UI. Zielverzeichnis neu, keine echten Daten überschreiben; ausschließlich Testdaten. Spezifische Regressionsverträge: [ARCHITECTURE](.project/ARCHITECTURE.md#10-automatisierte-architekturverträge), visuelle Prüfung: [DESIGN](DESIGN.md#7-prüfung-und-gestaltungsspielraum).

## Dokumentation

| Dokument | Zuständigkeit |
| --- | --- |
| [ARCHITECTURE.md](.project/ARCHITECTURE.md) | Native Architektur, SQLite, Identität, Historie, Medien, UI-Datenflüsse |
| [ROADMAP.md](.project/ROADMAP.md) | Einziges Register offener Aufgaben |
| [DESIGN.md](DESIGN.md) | Übergreifender UI-/UX- und Designvertrag |
| [PRODUCT.md](.project/PRODUCT.md) | Produkt, Features, fachliches Soll und Grenzen |
| [WORKFLOWS.md](.project/WORKFLOWS.md) | PR-Lebenszyklus, CI-Iteration und Merge-Gate |
| [DECISIONS.md](.project/DECISIONS.md) | Festgelegte Architektur- und Produktentscheidungen |
| [AGENTS.md](AGENTS.md) | Ausführungs-Harness für Agenten |

Bei fachlichen Änderungen die zuständige Dokumentation im selben PR aktualisieren. Historische Meilensteinberichte sind über Git verfügbar. Keine zusätzlichen parallelen Spezifikationen.

## Lizenz

Apache-2.0; [LICENSE](LICENSE), [NOTICE](NOTICE). Attribution und native Weiterverteilungspflichten siehe NOTICE; etwaige offene Lizenzklärungen stehen im [Arbeitsregister](.project/ROADMAP.md).
