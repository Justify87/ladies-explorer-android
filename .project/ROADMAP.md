# Arbeitsregister

Einzige operative Quelle für offene Aufgaben, Reihenfolge, Status und Abnahme. Erledigte oder verworfene Aufgaben stehen ausschließlich in Git und den zugehörigen PRs. Maßgebliche Verträge: [PRODUCT](PRODUCT.md), [ARCHITECTURE](ARCHITECTURE.md), [DESIGN](../DESIGN.md). Arbeitsweise: [AGENTS](../AGENTS.md); PR, CI, Merge: [WORKFLOWS](WORKFLOWS.md).

## Nächster Entwicklungsschritt

REF — App-Überarbeitung gemäß [PLAN.md](PLAN.md). L01 bleibt unabhängig vor weiterer öffentlicher Distribution zu klären.

## Unabhängige Aufgaben

### L01 — Lizenzklärung

**Status:** READY.

libmpv/FFmpeg-AAR-Lizenz, enthaltene Bibliotheken und ABIs, Corresponding Source und Weiterverteilungspflichten einschließlich bereits öffentlich verfügbarer Debug-Artefakte klären ([NOTICE](../NOTICE)). Keine Lizenzfreigabe oder Behauptung eines Rechtsverstoßes allein aus der Wrapper-Lizenz. Vor weiterer öffentlicher Distribution klären, unabhängig vom lokalen Projektabschluss.

### E01 — Emulator-Smoke-Test `AppShellDeviceTest.largeTypeKeepsHeaderAndFourEqualHeightTargets` rot

**Status:** READY.

Im nächtlichen Job `Emulator smoke` (x86_64, API 36, KVM) schlägt die Assertion `Focused = 'true'` fehl; die anderen drei Tests der Klasse sind grün. Lauf mit dem Fehlschlag: [Run 50523409975](https://github.com/Justify87/ladies-explorer-android/actions/runs/50523409975). Ursache klären: echter Fokusfehler im Header bei großer Schrift oder Testannahme auf dem Emulator. Der Test bleibt im Smoke-Job; nicht abschwächen oder überspringen.

## Pflege

| Status | Bedeutung |
| --- | --- |
| `READY` | Ausführbar; aktive Bearbeitung und Prüfstand im zugehörigen PR |
| `BLOCKED` | Blocker und nächsten Schritt benennen |
| `PLANNED` | Abhängig/vorläufig, nicht freigegeben |

1. Dieses Register führt nur offene Aufgaben und ihre noch relevanten Abhängigkeiten. Neue Aufgaben ausschließlich hier erfassen.
2. Jede eigenständig ausführbare Aufgabe hat eine stabile, nie wiederverwendete ID, eine eigene Überschrift, einen maßgeblichen Status und risikogerechte Angaben zu Umfang, Akzeptanz und Prüfung.
3. `PLAN.md` enthält nur die Work-Order-Aufteilung der aktiven Aufgabe und ist kein Register; Bereinigung und Löschung nach der Planregel in [WORKFLOWS §1](WORKFLOWS.md#1-pr--und-branch-lebenszyklus).
4. Den nächsten regulären Entwicklungsschritt ausdrücklich benennen oder „Kein regulärer Entwicklungsschritt“ vermerken. Unabhängige Aufgaben nur bei einschlägigem Auftrag oder relevanter Freigabebedingung beginnen; READY allein genügt nicht.
5. Vorübergehende Bearbeitungs- und CI-Stände gehören in den PR, dauerhafte Blocker mit nächstem Schritt hierher. Bis zum Merge bleibt die integrierte Roadmap maßgeblich.
6. Abschluss im selben PR: Eintrag samt erledigter Unteraufgaben, erfüllter Abhängigkeiten und Verweisen darauf entfernen; verbleibende Abhängigkeiten und nächsten Schritt aktualisieren; gültige Erkenntnisse in die Verträge übernehmen. Leere Meilensteine entfallen.
7. Nachfolgende Aufgaben nur auf READY setzen, wenn mit dem Merge alle Voraussetzungen und Freigaben erfüllt sind; sonst PLANNED oder BLOCKED mit Grund.
8. Vom Nutzer verworfene Aufgaben ebenfalls entfernen und die Entscheidung im PR belegen.
9. Keine Chroniken, DONE-Tabellen, historischen Linksammlungen oder parallelen Register; Git und PRs bewahren die Historie. Abwesende IDs nicht ohne Auftrag wiedereröffnen.
10. Offene Blocker und Freigabebedingungen bleiben bis zur tatsächlichen Klärung erhalten. Keine Abschlussquote aus ungleich großen Aufgaben.
