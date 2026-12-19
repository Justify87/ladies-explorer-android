---
name: work-order
description: Work-Order-Vorlage des Repos für Umsetzungsschritte als eine Einheit und isolierte Prüfsitzungen.
---
# Work-Order-Protokoll

Diese Vorlage gilt für Umsetzungs- und Prüfarbeit, auch für Subagents. Jeder Work Order ist eigenständig und begrenzt. Nie ganze Vertragsdateien, vollständige Logs oder Gesprächsverläufe in einen Umsetzungs- oder Prüfkontext geben.

Planung, Umsetzung und Prüfung laufen in getrennten Sitzungen. Die Prüfsitzung erhält nur Abnahmekriterien, betroffene Vertragsausschnitte und den Diff, ohne Begründungen der Umsetzungssitzung.

## 1. Zuschnitt vor dem Start

1. **Ein Work Order = eine Einheit:** genau **ein** Ergebnis und **ein** Satz Abnahmekriterien. Zwei unabhängige „Fertig, wenn“-Bedingungen → zwei aufeinanderfolgende Work Orders.
2. **Ziele zuerst lokalisieren:** `rg -n`/`grep -n` ausführen oder einen read-only `scout` (leichtes Modell, Zero-History) starten, damit der Order exakte `pfad:start-ende`-Bereiche enthält, statt blind suchen zu lassen oder Dateien > 150 Zeilen in die Elternsitzung zu laden.
3. **Verweise statt Kopien:** `pfad:start-ende`, Symbolnamen und 2–5 kurze Vertragspunkte aus `.project/PRODUCT.md`, `.project/ARCHITECTURE.md`, `DESIGN.md` oder `.project/DECISIONS.md` übergeben, nie ganze Abschnitte oder redundante Codeblöcke.
4. **Commit je Schritt:** Jeder Umsetzungs-Order endet mit einem atomaren Commit, dessen Betreff die Order-ID nennt.
5. **Rolle passend zur Sitzung:**
   - `scout`: read-only Code-/Log-Suche auf leichtem Modell; liefert nur `pfad:start-ende`-Verweise (< 100 Wörter).
   - `implementer`: setzt eine Einheit im festen Dateiumfang um, führt schmale Selbstprüfungen aus und erstellt einen atomaren Commit mit Order-ID. Die unabhängige Prüfung bleibt eine eigene Sitzung.
   - `reviewer`: einmalige isolierte Zero-History-Prüfung auf dem eingefrorenen Kandidaten (nach grüner schmaler CI und gelöschtem `.project/PLAN.md`); erhält **nur** Abnahmekriterien, betroffene Vertrags-§ und `git diff`, nie Begründungen oder Verlauf der Umsetzung.

## 2. Schmale Prüfkommandos (`VERIFY`)

- Rust-Core: `(cd rust && cargo test --workspace --locked <name>)`
- JVM-Tests: `./gradlew :app:testDebugUnitTest --tests <Muster> -Pladies.abis=arm64-v8a`
- Architekturverträge: `python3 tools/check_architecture.py`
- CI-Scope: `python3 -m unittest discover -s tools -p test_ci_scope.py`
- Ohne lokales Android-SDK: CI-Dispatch mit `scope`/`test_filter` gemäß [WORKFLOWS §2](../../../.project/WORKFLOWS.md#2-schmale-ci-iteration-githubworkflowsandroidyml).

## 3. Verbindliche Vorlage

```text
Work Order: WO-<ID> — <kurzer Titel einer Einheit>
Rolle: <scout | implementer | reviewer> (isolierte Zero-History-Sitzung)

Kontextausschnitt:
- Zieldateien: <exakte Pfade + Zeilenbereiche>
- Vertrag & Entscheidungen: <2–5 exakte §-Regeln aus PRODUCT/ARCHITECTURE/DESIGN + passende Einzeiler aus DECISIONS>
- Vorhandene Helfer/Typen: <relevante Signaturen oder Invarianten zur Wiederverwendung>

Aufgabe (ein Ergebnis):
- <eine atomare Änderung oder ein Prüfziel>

Grenzen:
- NICHT ändern: <Dateien/Module außerhalb des Umfangs>
- Keine neuen Abhängigkeiten, keine abgeschwächten Tests/Timeouts, keine ausufernden Ausgaben.

Abnahme & Ausgabe:
- Fertig, wenn: <ein Abnahmeabschnitt mit den nötigen Prüfungen plus schmalen Prüfkommandos>
- Commit (nur implementer): nach Grün lokal `wo-<ID>: <kurze Zusammenfassung>` committen.
- NUR zurückgeben (< 150 Wörter):
  1. Status: PASS | FAIL | BLOCKER
  2. Geändert/Geprüft: `<pfad>:<zeilen>` (und Commit-SHA, falls committet)
  3. Befunde: <Stichpunkte, keine Rohdaten>
```

## 4. Abzulehnende Muster

- Nie zwei unabhängige Ergebnisse in einem Work Order.
- Nie „siehe oben“, „wie besprochen“ oder „lies die Verträge“.
- Nie den vollständigen Elternverlauf an einen Subagent geben.
- Nie Umsetzungsbegründungen an eine `reviewer`-Sitzung geben.
- Keine zusätzlichen Review-Läufe vor grüner schmaler CI, außer ausdrücklich verlangt.
