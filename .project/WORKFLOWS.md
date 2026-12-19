# Workflows: PR, CI und Merge

Einzige maßgebliche Quelle für PR-Lebenszyklus, CI-Iteration und Merge-Gate. Index: §1 PR- und Branch-Lebenszyklus · §2 Schmale CI-Iteration · §3 Merge-Gate · §4 Distribution · §5 Work Orders und unabhängige Prüfung.

## 1. PR- und Branch-Lebenszyklus

- **Aufgabenwahl:** Je Auftrag eine freigegebene Aufgabe aus der [ROADMAP](ROADMAP.md). Vorher integrierten `main` und offene PRs prüfen; laufende Arbeit derselben Aufgabe fortsetzen, konkurrierende Änderungen am selben State/API seriell bearbeiten. Ohne freigegebenen ausführbaren Schritt beenden, keine Ersatzaufgabe wählen.
- Entwicklungs-PRs immer als **Draft** eröffnen. Vor jeder Implementierungs- oder Korrekturphase muss der PR Draft sein.
- **Ablauf Draft → Ready:**
  1. Alle `wo-*`-Commits auf dem Feature-Branch umsetzen, Draft-PR eröffnen.
  2. Schmale CI (§2) im Draft, Fehler im Draft beheben; Prüfungen risikogerecht (Fehler, Cancel, Back, Lifecycle, Integrität, positive/negative Regressionen).
  3. Code, Tests, Verträge und den bedingt vorbereiteten Roadmap-Abschluss im selben PR fertigstellen; `.project/PLAN.md` gemäß Planregel bereinigen, Kandidaten-Commit einfrieren.
  4. **Einen** unabhängigen Zero-History-Review auf dem eingefrorenen Kandidaten ausführen (§5).
  5. **Ready** setzen; das löst die volle PR-Prüfung aus (§3).
- **Planregel für Meilensteine:** Gliedert `.project/PLAN.md` eine Aufgabe in mehrere Meilenstein-PRs, bleibt die Datei bis zum letzten Meilenstein auf `main`. Jeder Meilenstein-PR entfernt vor Ready nur seine erledigten WOs; der letzte löscht die Datei. Ein einzelner PR löscht sie vor Ready.
- **Nie pushen, während der PR Ready ist.** Pushes auf einen Ready-PR starten keinen PR-Lauf. Bei Fehlern oder Basis-/HEAD-Drift: zurück auf Draft, Ursachen gesammelt beheben bzw. Basis integrieren, bei Codeänderung den Review einmal wiederholen, erneut Ready setzen. Nur der neueste Ready-Lauf auf exakt dem Kandidaten zählt.
- **PR-Beschreibung:** Aufgabe, Ausgangscommit, Änderungen, tatsächlich vorhandene Prüf-/Reviewbelege, Reste und Scope-Abweichungen. Ausstehende Prüfungen nie als erfolgreich bezeichnen. Belege und Zwischenstände in PR-Metadaten bzw. Chat, nicht als zusätzliche Commits.
- **Kein Polling bei laufender CI:** unterbrechen und PR, HEAD, Merge-Basis, Run-Link (oder „noch nicht verfügbar“), Stand und nächsten Schritt nennen.
- **Wiederaufnahme:** PR-Zustand, tatsächlichen HEAD, `main`, Merge-Kandidat und zugehörigen PR-Lauf neu ermitteln; nie allein auf Chatstand, grünes Symbol oder alte SHA vertrauen. Bereits integrierte Arbeit nur verifizieren, keine doppelte Aktion. Fehlende, abgebrochene oder überholte Läufe ursächlich klären; bei unverändertem fertigem Stand nötigenfalls Draft → Ready erneut auslösen.
- **Geräte-Merge-Regel:** Mit dem Merge eines PR sind sämtliche Geräteprüf- und Geräteabnahmeaufgaben seines integrierten Umfangs abgeschlossen; keine separaten Gerätestatus, Nachabnahmen oder Verschiebungen in spätere Meilensteine. Noch nicht implementierte Funktionen und konkrete offene Fehler bleiben reguläre Aufgaben der [ROADMAP](ROADMAP.md). Tatsächliche Geräteausführung nur bei entsprechendem Nachweis behaupten.
- **Infrastrukturfehler** (nachweislich, ohne Codebezug): nur die betroffenen Jobs desselben Laufs neu starten, ohne Änderungen. Keine Wiederholungen ohne neue Erkenntnis; nicht autonom lösbare Blocker benennen.

## 2. Schmale CI-Iteration (`.github/workflows/android.yml`)

- Jobs: `CI scope`, `Core and contracts`, `Android integration` und das stets ausgewertete Gate `build` (bei PR-Läufen `PR build`).
- `Emulator smoke` läuft nur nightly (`schedule`) und bei `workflow_dispatch` mit `emulator_smoke=true`; er ist kein Gate, `build` läuft bei `schedule` nicht. Er startet einen x86_64-Emulator mit KVM und führt `AppShellDeviceTest` aus.
- PR-Läufe starten nur bei `opened`, `reopened` und `ready_for_review`; Drafts überspringen Scope, Core und Android, das Gate schlägt für Drafts bewusst fehl. Neuere PR-Läufe brechen ältere ab, manuelle Läufe nicht.
- Fehler nie mit vollen Läufen iterieren. Stattdessen `workflow_dispatch` auf dem Branch mit schmalen Inputs:
  - `scope`: `all` (Standard), `core` (Core and contracts) oder `android` (Android integration).
  - `test_filter`: Cargo-Testname bei `scope=core`, Gradle-`--tests`-Muster für `testDebugUnitTest` bei `scope=android`. Bei `scope=all` unzulässig.
  - Diagnose-Inputs `verify_native_cache` und `measure_android_build` nur bei `scope=all` oder `android` (Werkzeuge: [README](../README.md#optionale-ci-diagnose)).
- Klassifizierung: `docs` bei vollständig verifiziertem reinem Diff regulärer `.md`-Dateien im Root, unter `docs/`, `.project/`, `.agents/` (beliebig tief) oder direkt unter `tools/`; Core und Android werden dann übersprungen. Alles andere, gemischte Diffs, Typ-/Moduswechsel und manuelle Starts sind `full`. Keine Pfadfilter oder Skip-Commit-Nachrichten.
- **Kompaktes Polling:** kein ungefiltertes `gh run watch` im Kontext. Status per `gh api repos/{owner}/{repo}/actions/runs/{id}/jobs` auf Namen und `conclusion` reduzieren; nur Logs fehlgeschlagener Steps lesen, auf den Fehlerausschnitt (~80 Zeilen) begrenzt.
- Artefakte: `ladies-explorer-android-arm64-debug` nur bei `workflow_dispatch` mit Android-Job (7 Tage); `android-ci-reports` mit Gradle-Profilen, JVM-/Lint-Berichten und Diagnose (7 Tage). PR-Läufe prüfen die APK, speichern sie nicht. **Nur APKs mit grünem Gate sind CI-validiert.**
- Screenshots: Roborazzi-JVM-Tests schreiben bei jedem PR-Lauf PNGs nach `app/build/outputs/roborazzi/` (Artefakt `android-ci-reports`). Emulator-Smoke: Artefakt `emulator-smoke` mit Screenshot und Testbericht (7 Tage).

## 3. Merge-Gate

- **Nur `pull_request`-Läufe zählen als Merge-Beleg.** Manuelle Läufe, Draft-, abgebrochene oder übersprungene Gates gelten nicht. Erforderlich ist ein erfolgreicher Lauf des Workflows `Android and Rust` auf dem aktuellen Kandidaten: PR gegen `main`, nicht Draft, tatsächlicher PR-HEAD, aktueller Basiscommit und geprüfter Merge-Commit mit genau diesen Eltern (protokolliert von `CI scope`). Alle Job-Ergebnisse prüfen: `PR build=success`, bei `docs` Core/Android übersprungen, bei `full` erfolgreich. Nach jeder Änderung oder Basisänderung neu prüfen.
- **Branchschutz `main`** ohne Admin-/App-Bypass: PR erforderlich, Statuscheck `PR build` aus GitHub Actions, aktuelle Basis (strict), keine Force-Pushes oder Löschung; keine menschlichen Approvals oder Merge Queue nötig ([Settings → Rules](https://github.com/Justify87/ladies-explorer-android/rules)). Ist der Schutz nicht nachweisbar, keine sichere Integration behaupten und den Eigentümer informieren.
- **Merge nur mit ausdrücklicher aufgabenbezogener Freigabe** (auch im Auftrag möglich; deckt notwendige Korrekturen im selben Umfang). Ohne Freigabe Ready-Stand bereitstellen und melden.
- Vor dem Merge Basis, HEAD und Gate erneut prüfen und mit **erwartetem HEAD** mergen (`sha` im Merge-Aufruf). Danach integrierten Git-Tree mit dem geprüften Kandidaten und den Roadmap-Zustand abgleichen; bei Abweichung nicht als verifiziert melden. Keine zusätzliche CI allein für den Merge. Geräteprüfungen: Geräte-Merge-Regel in §1.

## 4. Distribution

Release per `workflow_dispatch` von `Release` auf `main` (Entscheidung: [DECISIONS](DECISIONS.md)):

1. `tools/release_version.py` ermittelt die Version aus dem jüngsten Tag `vX.Y.Z`: `type!:`/`BREAKING CHANGE` → major, `feat:` → minor, sonst patch (optionales Präfix `wo-<id>: `); Input `bump` überschreibt. Ohne Tag: `0.1.0`. `versionCode = major*10000 + minor*100 + patch`. Ohne Commits seit dem Tag bricht der Lauf ab.
2. Build von `assembleRelease` (arm64) mit `ladies.versionName`/`ladies.versionCode`; signiert nur mit den Secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`, sonst mit dem Debug-Schlüssel (installierbar, aber ohne stabile Signatur: Update über frühere Releases erfordert Deinstallation).
3. Erst nach erfolgreichem Build: Tag `vX.Y.Z` auf dem Lauf-Commit und GitHub-Release als **Draft und Prerelease** mit APK und generierten Notizen. Veröffentlichen erfolgt manuell durch den Eigentümer, frühestens nach [ROADMAP L01](ROADMAP.md#l01--lizenzklärung).

Der Release-Lauf führt keine Tests aus; Grundlage ist ein `main`-Stand mit grünem PR-Gate (§3). Manuelle Debug-APK-Builds per `android.yml` bleiben möglich.

## 5. Work Orders und unabhängige Prüfung

Zuschnitt, Sitzungstrennung, `wo-`-Commits, Entscheidungsformat und Single Frozen Review regelt [AGENTS](../AGENTS.md#1-work-order--und-sitzungsregeln-verbindlich) (§1, §4); Vorlage: [Work-Order-Skill](../.agents/skills/work-order/SKILL.md). Im PR-Ablauf liegt der Review zwischen grüner schmaler CI und Ready (§1).
