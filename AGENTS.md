# AGENTS.md — Ausführungs- und Kontext-Kernel

Lokales Android-Hobbyprojekt (Kotlin/Compose-App, Rust-Core über UniFFI). Verbindlich für alle Agenten-Sitzungen; Verträge nur über die Routing-Tabelle in §3 gezielt lesen.

## 1. Work-Order- und Sitzungsregeln (verbindlich)

- **Ein Work Order = eine Einheit:** genau ein Ergebnis und ein zusammenhängender Abnahmeabschnitt (darin mehrere Prüfungen erlaubt). Zwei unabhängige „Fertig, wenn“-Bedingungen → in aufeinanderfolgende Orders aufteilen. Jeder Umsetzungsschritt endet in einem Commit `wo-<ID>: <summary>`.
- **Bestehender Plan:** Definiert `.project/PLAN.md` nummerierte `WO-*`, ist er der aktive Plan; Quelldateien nicht erneut vollständig lesen, nur um ihn umzuschreiben.
- **Getrennte Sitzungen:** Planung, Umsetzung und Prüfung laufen in getrennten Sitzungen. Die Prüfsitzung erhält nur Abnahmekriterien, betroffene Vertrags-§ und den Diff, nie Umsetzungsverlauf oder Begründungen.
- **Entscheidungen:** Getroffene Abwägungen stehen als Einzeiler `[D-XX] Gewählt A; verworfen B, weil C (→ §)` in [DECISIONS](.project/DECISIONS.md). Vor Architekturvorschlägen oder dem Neuverhandeln einer Abwägung die betroffenen Einträge lesen; neue nur mit Vertragsbeleg ergänzen.

## 2. Kontext und Delegation (verbindlich)

- **Zero-History-Subagents:** Subagents immer in isolierter Sitzung ohne Elternverlauf starten (höchstens die unmittelbar nötige Vorgängerausgabe weitergeben).
- **Skill-Pflicht:** Vor jedem Subagent-Start [Work-Order-Skill](.agents/skills/work-order/SKILL.md) lesen und anwenden.
- **Minimales Kontextpaket:** Nie „lies alle Docs“. Der Orchestrator übergibt einen begrenzten Work Order mit nur:
  1. `GOAL`: ein überprüfbares Ergebnis.
  2. `FILES`: exakte Pfade und Zeilenbereiche zum Lesen/Ändern.
  3. `CONTRACT_SLICES`: nur die betroffenen `§` aus PRODUCT, ARCHITECTURE, DESIGN, DECISIONS (bei reinem Refactoring/Bugfix entbehrlich).
  4. `VERIFY`: exaktes schmales Kommando (z. B. `(cd rust && cargo test --workspace --locked <name>)`).
- **Kontextdisziplin:**
  - **Lesebudget:** Dateien > 150 Zeilen nie vollständig lesen. Ziele per `rg -n`/`grep -n` finden, dann Ausschnitte ≤ 60 Zeilen lesen oder einen read-only `scout` (leichtes Modell) nur `pfad:start-ende` liefern lassen (< 100 Wörter).
  - Knappe Ausgaben: `--quiet` und schmale Testfilter; an den Elternkontext nur Fehlerzeilen, Diffs und eine Zusammenfassung < 120 Wörter.
  - Bei fehlender Evidenz oder Vertragskonflikt sofort stoppen und den konkreten Blocker ohne Spekulation melden.

## 3. Routing-Tabelle (nur passende Ausschnitte lesen)

| Thema | Lesen |
| --- | --- |
| UI, Compose, Gesten, Barrierefreiheit, Layout | [DESIGN](DESIGN.md) betroffene §1–§7 (§3 Komponenten, §4 Navigation, §5 Profile/Medien); UI-Struktur und Datenfluss: [ARCHITECTURE §5](.project/ARCHITECTURE.md#5-oberfläche-und-navigation) |
| Produktziel und -grenzen | [PRODUCT §1](.project/PRODUCT.md#1-produktziel-und-grenzen), [§10](.project/PRODUCT.md#10-weitere-produktgrenzen) |
| Suche, Filter, Entdecken | [PRODUCT §2](.project/PRODUCT.md#2-suche-und-filter), [§3](.project/PRODUCT.md#3-entdecken-und-entscheidungen) |
| Profile, Medien, Kontakte, Personen, Historie | [PRODUCT §4](.project/PRODUCT.md#4-profile-medien-und-kontakte), [§5](.project/PRODUCT.md#5-personen-identität-und-historie) |
| Gespeicherte Personen und Suchen | [PRODUCT §6](.project/PRODUCT.md#6-gespeicherte-personen), [§7](.project/PRODUCT.md#7-gespeicherte-suchen); technisch [ARCHITECTURE §6](.project/ARCHITECTURE.md#6-gespeicherte-personen-und-suchen) |
| Karte | [PRODUCT §8](.project/PRODUCT.md#8-karte); technisch [ARCHITECTURE §9](.project/ARCHITECTURE.md#9-karte-und-sicherheitsgrenzen) |
| Einstellungen, lokale Diagnose | [PRODUCT §9](.project/PRODUCT.md#9-einstellungen-und-lokale-diagnose); technisch [ARCHITECTURE §8](.project/ARCHITECTURE.md#8-diagnoseinfrastruktur) |
| Regressionsreferenzen | [PRODUCT §11](.project/PRODUCT.md#11-bestehende-regressionsreferenzen) |
| Rust-Core, SQLite, UniFFI, Schichtengrenzen | [ARCHITECTURE §1](.project/ARCHITECTURE.md#1-verbindliche-grenzen)–[§3](.project/ARCHITECTURE.md#3-domäne-und-persistenz), Konsistenz [§7](.project/ARCHITECTURE.md#7-operations--und-konsistenzmodell) |
| Netzwerk, Quellzugriff, Medien, libmpv | [ARCHITECTURE §4](.project/ARCHITECTURE.md#4-quellzugriff-und-medien) |
| `tools/check_architecture.py`, ARC-Regeln | [ARCHITECTURE §10](.project/ARCHITECTURE.md#10-automatisierte-architekturverträge) |
| PR, CI-Dispatch, Merge, Distribution | [WORKFLOWS](.project/WORKFLOWS.md) |
| Build, lokale Prüfungen, Fixtures | [README](README.md#lokale-prüfungen) |
| Aufgabenwahl, offene Aufgaben | [ROADMAP](.project/ROADMAP.md) |
| Aktive mehrstufige Arbeit | `.project/PLAN.md`, falls vorhanden |
| Lizenz, Herkunft | [NOTICE](NOTICE), [LICENSE](LICENSE) |

## 4. Kern-Invarianten

- **Autorität:** ausdrückliche Anweisungen des Eigentümers und bestätigte Nutzerentscheidungen > aktives `.project/PLAN.md` > Verträge > Code. Zuständigkeit: PRODUCT für Fachsemantik und erlaubte Funktionen, ARCHITECTURE für Datenhoheit, Integrität und technische Grenzen, DESIGN für das sichtbare UI-Soll; je Aussage genau eine maßgebliche Stelle.
- **Soll-Treue:** Abweichungen vom Soll sind keine stillschweigenden Produktentscheidungen. Verstöße ursächlich beheben, nicht durch Doku legitimieren. Verbindliche Grenzen und Schutzprüfungen nur mit ausdrücklicher Freigabe ändern; Richtwerte und Implementierungsdetails innerhalb der Grenzen autonom anpassen. Änderungen am Soll gemeinsam mit allen betroffenen Verträgen prüfen.
- **Vertragsinhalt:** Offene Aufgaben stehen nur in ROADMAP; Historie, Prüf- und Abschlussbelege gehören in Git und PRs ([WORKFLOWS §1](.project/WORKFLOWS.md#1-pr--und-branch-lebenszyklus)). Verträge enthalten keine Aufgabenstände und keine Chronik.
- **Gestaltung:** KISS, YAGNI, nur gegenwärtigen Bedarf; vorhandene Lösungen nutzen und vereinfachen. Abgelöstes sauber entfernen (keine Shims, Archive, toten Fallbacks oder dauerhaften Parallelpfade). Nie Assertions abschwächen, Timeouts verlängern oder Pins ändern, um Fehler zu verbergen.
- **Daten und Tests:** Keine privaten Profile, Bilder, DBs oder HARs in Git; keine realen Pfade, Tokens oder Geheimnisse in Commits, Logs oder PRs. Synthetische Fixtures; keine realen Quellzugriffe in Tests. Keine Browser-Testautomatisierung ([D-08](.project/DECISIONS.md)) und keine Ersatz-Testserver.
- **Grenzen der Autonomie:** kein impliziter Merge nach `main`, keine Veröffentlichung, keine Änderung von Repo-Einstellungen. Unabhängige Änderungen getrennt halten.
- **Single Frozen Review:** Jede wesentliche Änderung erhält **einen** Zero-History-`reviewer`-Lauf auf dem eingefrorenen Kandidaten (`git diff main..HEAD`), nach grüner schmaler CI und Löschen des abgeschlossenen `PLAN.md`. Erneuter Review nur bei Codeänderung danach.
- **Abschluss:** PR-Lebenszyklus, gültiger CI-Beleg und Merge-Freigabe stehen ausschließlich in [WORKFLOWS §1](.project/WORKFLOWS.md#1-pr--und-branch-lebenszyklus) und [§3](.project/WORKFLOWS.md#3-merge-gate).

## 5. Bereinigung und Schreibregeln

- Bei jeder Änderung betroffene Implementierungen, Aufrufer, Schnittstellen, Kommentare, Tests und Doku vor dem Commit auf Notwendigkeit, Aktualität und Redundanz prüfen; abgelöste Pfade einschließlich FFI und Tests entfernen. Größere unabhängige Befunde in der ROADMAP erfassen statt mitzuändern.
- **Code:** Testhilfen testexklusiv halten. Dynamische Aufrufer, Framework-/FFI-Verträge, Serialisierung und Schemaentwicklung beachten; nicht allein wegen fehlender Textreferenzen löschen.
- **Kommentare** (auch KDoc/Rustdoc): nur nicht offensichtliches Warum, Invarianten, Sicherheit, Nebenläufigkeit/Lifecycle, externe Verträge, begründete Workarounds. Keine Historie, kein auskommentierter Code. Lizenzheader, Provenance, Direktiven, Fixtures und generierten Code erhalten; nie blind per Regex löschen.
- **Tests nach Schicht:** Rust für Fachlogik/Persistenz, JVM für UI-State/Orchestrierung, Instrumentierung für Android-Integration, Python für Architektur/CI. Beobachtbares Verhalten sichern, deterministisch, begrenzte Wartezeiten, eindeutige Fehlerursachen; Redundanz konsolidieren.
- **Doku:** Jede Aussage an genau einer Stelle, sonst verlinken. Veraltetes und Widersprüchliches im selben PR bereinigen. Neue Dokumente oder Agentenregeln nur bei dauerhaft belegtem Bedarf, vorhandene bevorzugt ersetzen.
- **Schreibweise:** ein Thema je Abschnitt; kurze atomare Regeln mit Bedingung und Konsequenz; verbindliche Regeln, Richtwerte und Ist-Stand unterscheidbar; Codebezeichner in `Backticks`, präzise §-Links; Tabellen nur für echte Zuordnungen, nummerierte Listen für Abläufe.
- **Prüfungen:** vorhandene Compiler-, Lint-, Test- und CI-Werkzeuge nutzen. Neue dauerhafte Prüfungen, Jobs oder Werkzeuge nur bei konkretem Risiko und belegtem Nutzen; Spezialdiagnosen bedarfsgesteuert; Schutzverträge nie zur Beschleunigung abschwächen.
