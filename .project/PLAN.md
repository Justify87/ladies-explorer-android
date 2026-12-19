# Plan — Harness-Migration von process-monitor

Status: **Entwurf zur Freigabe.** Diese Datei ist der aktive Plan im Sinne des neuen Harness (`.project/PLAN.md`) und wird vor „Ready for review“ gelöscht.

## 1. Ziel und Umfang

Das Agenten-Harness aus `Justify87/process-monitor` (Stand `cc29b3b`) ersetzt das alte Harness dieses Repos vollständig. Übernommen wird das Modell, nicht der Windows-Inhalt:

- **Kernel** `AGENTS.md`: Work-Order-Regeln, Kontext-/Delegationsdisziplin, Routing-Tabelle, Kern-Invarianten.
- **Skill** `.agents/skills/work-order/SKILL.md`: Work-Order-Vorlage, Rollen `scout` / `implementer` / `reviewer`.
- **Projektordner** `.project/`: `PRODUCT.md`, `ARCHITECTURE.md`, `DECISIONS.md`, `WORKFLOWS.md`, `ROADMAP.md`, transientes `PLAN.md`; `DESIGN.md` im Repo-Root.
- **CI-Arbeitsweise**: Draft → schmale CI per `workflow_dispatch` (`scope`, `test_filter`) → Löschen von `PLAN.md` → genau ein Zero-History-Review → Ready → volle CI. Nie pushen, während der PR Ready ist.
- **Dokumentationsregeln**: §-nummerierte Verträge mit Index-Zeile, damit Work Orders nur §-Slices übergeben.

Inhalte des alten Harness (`AGENTS.md`, `docs/ROADMAP.md#pflege`, Prozessteile aus `README.md#prüfung--ci`, Pflege-Präambeln der Verträge) werden migriert, sprachlich gestrafft und dedupliziert. Fachliche Aussagen der Verträge bleiben inhaltlich unverändert.

**Sprache:** Deutsch, wie alle bestehenden Repo-Dokumente (Alternative Englisch steht zur Freigabe).

## 2. Bewusst nicht übernommen

| process-monitor | Grund |
| --- | --- |
| `.github/workflows/release.yml`, `docs/RELEASING.md`, `.github/release.yml` | Keine Distribution vorgesehen; L01 (Lizenzklärung) blockiert öffentliche Weitergabe. Als Entscheidung in `DECISIONS.md` festhalten. |
| `windows.yml`-Inhalte (Scopes `smoke`, `desktop`, `service`, `native`, `browser`) | Windows-spezifisch. Nur das Muster `scope`/`test_filter` wird auf `android.yml` übertragen. |
| `.github/dependabot.yml`, SHA-gepinnte Actions | Repo-Hygiene, kein Harness. Optionaler Folgeauftrag (§6). |
| `DESIGN.md §1–§2` (Logo, Farben) | Produktspezifisch. |

## 3. Abbildung alt → neu

| Alter Inhalt | Ziel | Behandlung |
| --- | --- | --- |
| `AGENTS.md` Präambel, „Einstieg und maßgebliche Quellen“ | `AGENTS.md` §3 Routing-Tabelle, §4 Autorität | Tabelle durch §-Routing ersetzen |
| `AGENTS.md` „Architektur- und Designvertrag“ | `AGENTS.md` §4 Invarianten | Auf 3–4 Regeln verdichten |
| `AGENTS.md` „Arbeitszyklus“ 1–7 | `.project/WORKFLOWS.md` | In PR-Lebenszyklus des neuen Modells überführen; Doppelungen mit README entfernen |
| `AGENTS.md` „Laufende Bereinigung“, „Prüfungen und CI“ | `AGENTS.md` §5 Bereinigung & Schreibregeln | Auf ≤ 15 Zeilen verdichten |
| `README.md` „Prüfung / CI“: Modi, Gate, Merge-Gate | `.project/WORKFLOWS.md` | Prozessregeln verschieben; README behält Build, lokale Prüfungen, Caches, Diagnose, Fixtures |
| `docs/ROADMAP.md` „Pflege“ inkl. Merge-Regel | `.project/ROADMAP.md` (verschlankt) + `WORKFLOWS.md` | Merge-Regel nach WORKFLOWS; Pflege auf Kernregeln + Verhältnis zu `PLAN.md` |
| Pflege-/Zuständigkeits-Präambeln in PRODUCT, ARCHITECTURE, DESIGN | entfallen bzw. `AGENTS.md` §4 | Doppelte Meta-Regeln löschen, je eine Zeile Zweck + Index behalten |
| Verstreute verbindliche Entscheidungen (z. B. Nutzerentscheidung 20.11.2026, Rust-Datenhoheit, kein Room, keine Browser-Testautomation) | `.project/DECISIONS.md` | Einzeiler `[D-xx] Chose A; rejected B because C (→ §)`; Vertragstext bleibt maßgeblich |
| `docs/` | aufgelöst | `PRODUCT`, `ARCHITECTURE`, `ROADMAP` → `.project/`; `DESIGN` → Root |

## 4. Ablauf

Alle Work Orders laufen **nacheinander** auf dem Branch `claude/project-thread-1y7g0l` in einem gemeinsamen Draft-PR (wird mit WO-H1 eröffnet). Jede WO ist **ein** Commit `wo-H<n>: <summary>` und wird in einem eigenen schlanken Thread umgesetzt, der nur seinen Auftragstext erhält. Der Orchestrator-Thread startet die nächste WO erst nach gemeldetem PASS.

```
H1 Struktur → H2 CI-Scope-Klassifizierung → H3 android.yml → H4 WORKFLOWS → H5 ROADMAP
   → H6 PRODUCT § → H7 ARCHITECTURE § → H8 DESIGN § → H9 DECISIONS → H10 Kernel (AGENTS + Skill)
   → R1 Review → R2 Ready/CI/Merge (nur nach Freigabe)
```

H2/H3 hängen nur von H1 ab und dürfen auf Wunsch parallel zu H6–H8 laufen (disjunkte Dateien). Default ist seriell.

## 5. Work Orders

Gemeinsame Regeln für alle Aufträge (in jedem Auftragstext enthalten): Repo `Justify87/ladies-explorer-android`, Branch `claude/project-thread-1y7g0l` vorher pullen; nur die genannten Dateien ändern; genau ein Commit; bei abgelehntem Push `git fetch origin <branch> && git merge --no-edit FETCH_HEAD`; Rückmeldung ≤ 150 Wörter (Status PASS/FAIL/BLOCKER, Commit-SHA, geänderte Dateien, Befunde). Kein Merge, kein Ready. Linkprüfung: Skript aus Anhang A nach `/tmp` kopieren und mit `python3 -I /tmp/linkcheck.py .` ausführen.

### WO-H1 — Verzeichnisstruktur umstellen

- **Ziel:** Verträge liegen in der Harness-Struktur, alle Links funktionieren.
- **Dateien:** `git mv docs/PRODUCT.md docs/ARCHITECTURE.md docs/ROADMAP.md .project/`, `git mv docs/DESIGN.md DESIGN.md`; Linkanpassungen in allen `*.md` (u. a. `README.md`, `AGENTS.md`, `design-referenz/README.md`, die verschobenen Dateien). `docs/` entfällt.
- **Abhängig von:** Freigabe dieses Plans.
- **Abnahme:** `python3 -I /tmp/linkcheck.py .` → rc 0; `grep -rnE 'docs/(PRODUCT|ARCHITECTURE|DESIGN|ROADMAP)' --include='*.md' --include='*.py' --include='*.kts' --include='*.yml' .` leer (außer diesem Plan); `python3 tools/check_architecture.py` grün; Draft-PR offen.
- **Auftragstext:**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §5 „Gemeinsame Regeln“, „WO-H1“ und Anhang A. Verschiebe mit `git mv` docs/PRODUCT.md, docs/ARCHITECTURE.md, docs/ROADMAP.md nach .project/ und docs/DESIGN.md in den Repo-Root. Passe alle relativen Links und Anker in Markdown-Dateien an, ohne Inhalte zu ändern. Prüfe mit dem Linkcheck-Skript, dem grep aus der Abnahme und `python3 tools/check_architecture.py`. Ein Commit `wo-H1: move contracts into harness layout`, push, dann Draft-PR gegen main mit Titel „Harness von process-monitor übernehmen“ und Plan-Link im Body öffnen. Antworte mit Status, SHA, PR-Nummer.

### WO-H2 — Docs-Modus der CI auf neue Pfade erweitern

- **Ziel:** Reine Markdown-Änderungen unter `.project/` und `.agents/` werden als `docs` klassifiziert.
- **Dateien:** `tools/ci_scope.py` (Funktion um Zeile 55–60), `tools/test_ci_scope.py`.
- **Abhängig von:** H1.
- **Abnahme:** `python3 -m unittest discover -s tools -p test_ci_scope.py` grün; neue positive Fälle (`.project/PLAN.md`, `.agents/skills/work-order/SKILL.md`) und negative Fälle (`.project/x.json`, `.agents/x.py`) vorhanden; bestehende Fälle unverändert.
- **Auftragstext:**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §5 „Gemeinsame Regeln“ und „WO-H2“. In `tools/ci_scope.py` (Markdown-Pfadprüfung um Zeile 55–60) zusätzlich `.md`-Dateien unter `.project/` und `.agents/` (beliebig tief) als docs-fähig zulassen; übrige Regeln (Symlinks, Modi, gemischte Diffs) unverändert. Ergänze positive und negative Fälle in `tools/test_ci_scope.py`. Prüfe mit `python3 -m unittest discover -s tools -p test_ci_scope.py`. Ein Commit `wo-H2: classify harness markdown as docs`.

### WO-H3 — `android.yml` auf schmale CI-Iteration umstellen

- **Ziel:** Entwicklung iteriert per `workflow_dispatch` schmal; PR-Läufe nur bei Prüfbereitschaft.
- **Dateien:** `.github/workflows/android.yml`.
- **Abhängig von:** H1.
- **Inhalt:** (1) `workflow_dispatch`-Inputs `scope` (choice `all|core|android`, Default `all`) und `test_filter` (string: bei `core` Cargo-Testname, bei `android` Gradle-`--tests`-Muster für `testDebugUnitTest`); bestehende Diagnose-Inputs bleiben. (2) PR-`types` auf `[opened, reopened, ready_for_review]`; Draft-Sperre des Gates `PR build` bleibt. (3) Gate-Job wertet bei schmalem Dispatch nur die gewählten Jobs aus; nur `pull_request`-Läufe gelten weiterhin als Merge-Beleg. Jobnamen und Gate-Name unverändert.
- **Abnahme:** YAML valide (`python3 -c 'import yaml,sys;yaml.safe_load(open(sys.argv[1]))' .github/workflows/android.yml`); Dispatch auf dem Branch mit `scope=core` und gesetztem `test_filter` grün; Dispatch `scope=android` grün; Run-Links in der Rückmeldung. Polling kompakt (`gh api .../actions/runs/<id> --jq '{status,conclusion}'`), nur fehlgeschlagene Logs lesen.
- **Auftragstext:**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §5 „Gemeinsame Regeln“ und „WO-H3“. Setze die drei Punkte unter „Inhalt“ in `.github/workflows/android.yml` um (Jobs `scope`, `core`, `android`, Gate `build`; Bedingungen ab Zeile 27 und 306). Keine weiteren Dateien. Push, dann zwei Dispatch-Läufe auf dem Branch (`scope=core` mit einem existierenden Cargo-Testnamen, `scope=android`) per `gh api -X POST repos/Justify87/ladies-explorer-android/actions/workflows/android.yml/dispatches`. Poll kompakt, lies nur fehlgeschlagene Logs. Ein Commit `wo-H3: add narrow dispatch scopes and ready-only PR runs` (Fixes in denselben Commit amenden, solange nur dein Commit betroffen ist). Antworte mit Status, SHA, Run-Links.

### WO-H4 — `.project/WORKFLOWS.md` anlegen

- **Ziel:** Eine maßgebliche Quelle für PR-Lebenszyklus, CI-Iteration, Merge-Gate.
- **Dateien:** neu `.project/WORKFLOWS.md`; `README.md` Abschnitt „Prüfung / CI“ (Zeilen ~42–106).
- **Abhängig von:** H3.
- **Inhalt:** Struktur wie process-monitor `.project/WORKFLOWS.md` (§1 PR & Branch Lifecycle, §2 Narrow CI Iteration, §3 Work Orders & Independent Verification); §3 „Release“ ersetzt durch „Distribution: keine, siehe DECISIONS“. Migriert und verdichtet: altes `AGENTS.md` „Arbeitszyklus“ 1–7 (Draft-Pflicht, Wiederaufnahme ohne Vertrauen auf alte SHA, Merge nur mit ausdrücklicher Freigabe, erwarteter HEAD beim Merge, Infrastrukturfehler → betroffene Jobs neu starten), README „CI-Ausführungsmodi“, „Gate und Artefakte“, „Merge-Gate und Branchschutz“. README behält Build, lokale Prüfungen, Build-Caches, optionale Diagnose und verlinkt WORKFLOWS statt Prozessregeln zu wiederholen.
- **Abnahme:** Jede Prozessregel steht genau einmal (README und WORKFLOWS widersprechen sich nicht); `scope`/`test_filter` und „nie pushen während Ready“ dokumentiert; Linkcheck rc 0; WORKFLOWS ≤ ~80 Zeilen.
- **Auftragstext:**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §5 „Gemeinsame Regeln“ und „WO-H4“. Vorlage: `gh api repos/Justify87/process-monitor/contents/.project/WORKFLOWS.md -H 'Accept: application/vnd.github.raw'`. Quellen zum Migrieren: Abschnitt „Arbeitszyklus“ in `AGENTS.md` (nicht verändern, wird in H10 ersetzt) und „Prüfung / CI“ in `README.md`, außerdem die Dispatch-Inputs in `.github/workflows/android.yml` (nur `on:`-Block). Schreibe `.project/WORKFLOWS.md` auf Deutsch, knapp, §-nummeriert, mit Index-Zeile. Entferne die verschobenen Prozessregeln aus README und verlinke stattdessen. Linkcheck. Ein Commit `wo-H4: add WORKFLOWS and slim README CI section`.

### WO-H5 — `.project/ROADMAP.md` verschlanken

- **Ziel:** Backlog-Register mit kurzen Pflegeregeln, klar abgegrenzt zu `PLAN.md`.
- **Dateien:** `.project/ROADMAP.md`, `.project/WORKFLOWS.md` (nur Merge-Regel ergänzen).
- **Abhängig von:** H4.
- **Inhalt:** Offene Aufgaben SEC-D2D-01 und L01 unverändert. „Pflege“ auf ≤ 10 Regeln: Status-Tabelle behalten; ROADMAP = offene Aufgaben mit stabiler ID; `PLAN.md` = WO-Aufteilung der aktiven Aufgabe, wird vor Ready gelöscht; erledigte Einträge im selben PR entfernen; keine Chroniken. Geräte-Merge-Regel nach WORKFLOWS verschieben.
- **Abnahme:** Keine Regel doppelt zwischen ROADMAP und WORKFLOWS; Aufgabeninhalte bytegleich bis auf Links; Linkcheck rc 0.
- **Auftragstext:**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §5 „Gemeinsame Regeln“ und „WO-H5“, dann `.project/ROADMAP.md` und den Inhaltsindex von `.project/WORKFLOWS.md`. Kürze den Abschnitt „Pflege“ gemäß „Inhalt“, verschiebe die Merge-Regel als eine Regel nach WORKFLOWS (§1). Aufgabeneinträge nicht inhaltlich ändern. Linkcheck. Ein Commit `wo-H5: slim ROADMAP maintenance rules`.

### WO-H6 / H7 / H8 — Verträge routbar machen (je ein Thread)

Gleiches Muster für `.project/PRODUCT.md` (H6), `.project/ARCHITECTURE.md` (H7), `DESIGN.md` (H8).

- **Ziel:** Vertrag ist per §-Slice adressierbar, frei von doppelten Meta-Regeln.
- **Dateien:** der jeweilige Vertrag; eingehende Links/Anker in allen `*.md` des Repos.
- **Abhängig von:** H5 (H7 nach H6, H8 nach H7, wegen gegenseitiger Anker).
- **Inhalt:** Kopf auf eine Zweckzeile + `**Index:**`-Zeile reduzieren (Muster: `§1 Titel | §2 Titel | …`); H2-Überschriften als `## §<n> <Titel>` nummerieren; Pflege-/Zuständigkeitsregeln, die künftig `AGENTS.md` §4 trägt (Autorität, „Änderungen nach AGENTS“, „offene Aufgaben nur in ROADMAP“, „Historie in Git“), entfernen und in der Rückmeldung als Stichpunkte melden, damit H10 sie aufnimmt. Fachliche Aussagen nicht ändern; offensichtliche Dopplungen innerhalb der Datei zusammenführen. ARC-IDs (H7) bleiben stabil.
- **Abnahme:** Linkcheck rc 0; `git diff --stat` zeigt nur Vertrag + Linkanpassungen; Index-Zeile entspricht den Überschriften; Rückmeldung enthält die entfernten Meta-Regeln und die finale Index-Zeile.
- **Auftragstext (für H6; H7/H8 Dateiname und Commit tauschen):**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §5 „Gemeinsame Regeln“ und „WO-H6 / H7 / H8“. Bearbeite nur `.project/PRODUCT.md` und eingehende Links darauf. Lies die Datei abschnittsweise (≤ 60 Zeilen je Lesevorgang), nummeriere H2 als `## §<n>`, ersetze den Kopf durch Zweckzeile + Index-Zeile, entferne doppelte Meta-Regeln gemäß „Inhalt“, ändere keine fachlichen Aussagen. Repariere alle Anker mit dem Linkcheck. Ein Commit `wo-H6: make PRODUCT contract routable`. Melde zusätzlich die entfernten Meta-Regeln und die Index-Zeile.

### WO-H9 — `.project/DECISIONS.md` anlegen

- **Ziel:** Settled Trade-offs als Einzeiler, damit Agenten sie nicht neu verhandeln.
- **Dateien:** neu `.project/DECISIONS.md`.
- **Abhängig von:** H8 (§-Referenzen stehen fest).
- **Inhalt:** Kopf wie process-monitor `.project/DECISIONS.md`. 8–15 Einträge `[D-01] Chose A; rejected B because C (→ PRODUCT §x)` aus bestehenden verbindlichen Aussagen, mindestens: Web-App obsolet/keine Nutzerdatenmigration (Nutzerentscheidung 20.11.2026), Rust-Core als fachliche Autorität mit UniFFI-Grenze, kein Room/SQL in Kotlin, keine zweite HTTP-Schicht, libmpv nur lokal, keine Browser-Testautomation/Ersatz-Testserver, keine Distribution/Release-Workflow bis L01. Nur Entscheidungen, die im Vertrag belegt sind; keine neuen erfinden.
- **Abnahme:** Jeder Eintrag verweist auf einen existierenden §-Anker; keine Vertragsdatei geändert; Linkcheck rc 0.
- **Auftragstext:**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §5 „Gemeinsame Regeln“ und „WO-H9“. Vorlage für Kopf und Format: `gh api repos/Justify87/process-monitor/contents/.project/DECISIONS.md -H 'Accept: application/vnd.github.raw'`. Suche die Belege per `grep -n` in `.project/PRODUCT.md`, `.project/ARCHITECTURE.md`, `DESIGN.md` (Index-Zeilen lesen, dann nur Treffer-Slices). Schreibe `.project/DECISIONS.md` gemäß „Inhalt“ auf Deutsch. Linkcheck. Ein Commit `wo-H9: seed DECISIONS log`.

### WO-H10 — Kernel: `AGENTS.md`, Skill, `CLAUDE.md`

- **Ziel:** Neues Harness ersetzt das alte vollständig.
- **Dateien:** `AGENTS.md` (komplett neu), neu `.agents/skills/work-order/SKILL.md`, neu `CLAUDE.md` (eine Zeile `@AGENTS.md`, damit Claude Code den Kernel lädt).
- **Abhängig von:** H9; Rückmeldungen von H6–H8 (entfernte Meta-Regeln, Index-Zeilen) werden vom Orchestrator in den Auftrag eingefügt.
- **Inhalt `AGENTS.md`:** Struktur von process-monitor `AGENTS.md` §1–§4, auf Deutsch und Android angepasst, plus §5:
  - §1 Work-Order- & Sitzungsregeln (Commit `wo-<ID>: …`, Plan/Umsetzung/Prüfung getrennt, DECISIONS-Format).
  - §2 Kontext & Delegation (Zero-History-Subagents, Skill-Pflicht, Work-Order-Felder, Read-Budget ≤ 150 Zeilen / ≤ 60-Zeilen-Slices, knappe Ausgaben, Stopp bei fehlender Evidenz).
  - §3 Routing-Tabelle: UI/Compose/Gesten/A11y → `DESIGN.md §…`; Fachverhalten je Bereich → `PRODUCT.md §…`; Rust-Core/SQLite/UniFFI/Netzwerk/Medien/Diagnose → `ARCHITECTURE.md §…`; `tools/check_architecture.py`/ARC-Regeln → ARCHITECTURE § Architekturverträge; CI/PR/Merge → `WORKFLOWS.md`; Aufgabenwahl → `ROADMAP.md`; aktive Arbeit → `PLAN.md`; Lizenz → `NOTICE`.
  - §4 Kern-Invarianten: Autorität (Eigentümer > `PLAN.md` > Verträge > Code), KISS/YAGNI, verbindliche Architekturgrenzen nur mit Freigabe ändern und Verstöße ursächlich beheben, keine privaten Profile/DBs/HARs/Bilder in Git, synthetische Fixtures, Single Frozen Review, Draft bis fertig, kein Merge ohne ausdrückliche Freigabe; dazu die von H6–H8 gemeldeten Meta-Regeln, soweit noch nicht abgedeckt.
  - §5 Bereinigung & Schreibregeln: Verdichtung von „Laufende Bereinigung“ und „Prüfungen und CI“ des alten `AGENTS.md` (Code, Kommentare, Tests nach Schicht, Doku „eine Aussage an einer Stelle“, Schreibweise, neue Prüfungen nur bei belegtem Nutzen) in ≤ 15 Zeilen.
- **Inhalt Skill:** process-monitor `SKILL.md` auf Deutsch; `VERIFY`-Beispiele: `(cd rust && cargo test --workspace --locked <name>)`, `./gradlew :app:testDebugUnitTest --tests <Muster> -Pladies.abis=arm64-v8a`, `python3 tools/check_architecture.py`, `python3 -m unittest discover -s tools -p test_ci_scope.py`, CI-Dispatch `scope`/`test_filter` gemäß WORKFLOWS, wenn lokal kein Android-SDK vorhanden ist. Contract-Slices aus PRODUCT/ARCHITECTURE/DESIGN/DECISIONS.
- **Abnahme:** Altes `AGENTS.md` vollständig ersetzt; jede Regel aus Spalte „Alter Inhalt“ in §3 dieses Plans ist entweder im neuen Harness auffindbar oder bewusst verworfen (Liste in der Rückmeldung); `AGENTS.md` ≤ ~90 Zeilen; Routing verweist nur auf existierende §; Linkcheck rc 0.
- **Auftragstext:**
  > Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l (pullen). Lies in `.project/PLAN.md` nur §3, §5 „Gemeinsame Regeln“ und „WO-H10“. Vorlagen: `gh api repos/Justify87/process-monitor/contents/AGENTS.md` und `.../contents/.agents/skills/work-order/SKILL.md` (jeweils mit `-H 'Accept: application/vnd.github.raw'`). Zu migrieren: aktuelles `AGENTS.md`. Für das Routing nur die Index-Zeilen von `.project/PRODUCT.md`, `.project/ARCHITECTURE.md`, `DESIGN.md`, `.project/WORKFLOWS.md` lesen. Zusätzlich aufzunehmende Meta-Regeln aus H6–H8: <ORCHESTRATOR FÜGT EIN>. Schreibe `AGENTS.md`, `.agents/skills/work-order/SKILL.md` und `CLAUDE.md` gemäß „Inhalt“ auf Deutsch. Linkcheck. Ein Commit `wo-H10: replace agent harness kernel`. Melde die Liste bewusst verworfener alter Regeln.

### R1 — Abschluss-Review (Zero-History)

- **Vorher (Orchestrator):** `.project/PLAN.md` löschen (Commit `wo-R0: remove completed plan`), schmale CI-Läufe aus H3 grün.
- **Auftragstext:**
  > Du bist `reviewer` in einer Sitzung ohne Vorgeschichte. Repo Justify87/ladies-explorer-android, Branch claude/project-thread-1y7g0l. Prüfe ausschließlich `git diff origin/main...HEAD` gegen diese Abnahmekriterien: (1) Altes Harness vollständig ersetzt, keine widersprüchlichen Prozessregeln zwischen `AGENTS.md`, `.project/WORKFLOWS.md`, `.project/ROADMAP.md`, `README.md`. (2) Fachliche Aussagen in PRODUCT/ARCHITECTURE/DESIGN unverändert (nur Nummerierung, Kopf, Meta-Regeln, Links). (3) Alle Links/Anker gültig. (4) `tools/ci_scope.py`-Tests grün, `android.yml` behält Gate `PR build` und Draft-Sperre. (5) Keine privaten Daten, keine neuen Abhängigkeiten. Ändere nichts. Antwort ≤ 150 Wörter: PASS/FAIL, Befunde mit `pfad:zeile`.

### R2 — Ready, volle CI, Merge

In frischer schlanker Sitzung (Repo, PR-Nummer, erwarteter HEAD): Draft → Ready, PR-Lauf `PR build` abwarten, Ergebnis melden. **Merge nur nach ausdrücklicher Freigabe durch den Eigentümer.**

## 6. Optionale Folgeaufträge (nicht Teil dieser Migration)

- `.github/dependabot.yml` für `github-actions` und SHA-Pinning der Actions wie in process-monitor.
- Inhaltliche Verdichtung der großen Verträge (ARCHITECTURE ≈ 68 KB, DESIGN ≈ 44 KB) auf process-monitor-Niveau; eigener Plan, da fachliches Risiko.

## Anhang A — Linkcheck (nicht einchecken)

```python
import re,sys,pathlib
root=pathlib.Path(sys.argv[1]).resolve()
def slug(h):
    h=re.sub(r'[`*_]','',h.strip().lower()); h=re.sub(r'[^\w\- ]','',h); return h.replace(' ','-')
def anchors(p):
    out=set(); seen={}
    for l in p.read_text(encoding='utf-8').splitlines():
        m=re.match(r'#{1,6}\s+(.*)',l)
        if m:
            s=slug(m.group(1)); n=seen.get(s,0); seen[s]=n+1; out.add(s if n==0 else f"{s}-{n}")
    return out
bad=0
for md in root.rglob('*.md'):
    if any(x in md.parts for x in ('.git','build','target','node_modules')): continue
    for t in re.findall(r'\]\(([^)\s]+)\)',md.read_text(encoding='utf-8')):
        if re.match(r'[a-z]+:',t): continue
        path,_,frag=t.partition('#'); tgt=(md.parent/path).resolve() if path else md
        if not tgt.exists(): print(f"{md.relative_to(root)}: missing {t}"); bad+=1; continue
        if frag and tgt.suffix=='.md' and frag not in anchors(tgt): print(f"{md.relative_to(root)}: anchor {t}"); bad+=1
sys.exit(1 if bad else 0)
```
