# Arbeitsregister

Einzige operative Quelle für offene Aufgaben, Reihenfolge, Status und Abnahme. Erledigte oder verworfene Aufgaben stehen ausschließlich in Git und den zugehörigen PRs. Maßgebliche Verträge: [PRODUCT](PRODUCT.md), [ARCHITECTURE](ARCHITECTURE.md), [DESIGN](../DESIGN.md). Arbeitsweise: [AGENTS](../AGENTS.md); PR, CI, Merge: [WORKFLOWS](WORKFLOWS.md).

## Nächster Entwicklungsschritt

SEC-D2D-01 — Android-Gerätetransfer privater App-Daten ausschließen. L01 bleibt unabhängig vor weiterer öffentlicher Distribution zu klären.

## Reguläre Aufgaben

### SEC-D2D-01 — Android-Gerätetransfer privater App-Daten ausschließen

**Status:** READY.

Konkrete Schutzlücke: `app/src/main/AndroidManifest.xml` setzt nur `android:allowBackup="false"`; `tools/check_architecture.py` (ARC-08) prüft in Bezug auf Backup nur dieses Attribut. `CoreStore.kt` legt `ladies.sqlite` unter `context.filesDir` und die Einstellungen in den SharedPreferences `diagnostics` und `explorer` ab. Auch zugehörige private Medien, Diagnose- und sonstige App-Daten sind einzubeziehen. Bei Android 12+ kann es laut [Android-Plattformvertrag](https://developer.android.com/about/versions/12/behavior-changes-12#backup-restore) je nach Hersteller trotz deaktiviertem Backup Gerät-zu-Gerät-Übertragungen geben. Dies lässt eine vom [Produktvertrag](PRODUCT.md#1-produktziel-und-grenzen) ausgeschlossene Nutzerdatenmigration zu; ein tatsächlich erfolgter Datentransfer ist nicht belegt.

**Akzeptanz/Prüfung:** Auf unterstützten Android-Versionen (Min-API 29, Target-SDK 37) private App-Daten aus den anwendbaren Backup- und Transferpfaden ausschließen: Legacy-Regeln für API 29–30 sowie getrennte Cloud-Backup- und Gerätetransferregeln ab API 31 gemäß [Auto Backup](https://developer.android.com/identity/data/autobackup); die Anwendbarkeit der Cross-Platform-Transferregeln ab API 36.1 prüfen und erforderliche Ausschlüsse berücksichtigen. Tatsächliche Speicherorte und Regelbereiche abgleichen, `allowBackup="false"` und bestehende Schutzregeln erhalten. Quell- und gebaute APK-Konfiguration einschließlich referenzierter Regeln mit vorhandenen Architekturprüfmitteln und positiven/negativen Regressionen absichern; Hersteller-/Gerätegrenzen offenlegen, tatsächliche Geräteübertragung nur bei entsprechendem Nachweis behaupten. Keine neue Import-/Exportfunktion, keine Änderung der Lizenzaufgabe.

## Unabhängige Aufgaben

### L01 — Lizenzklärung

**Status:** READY.

libmpv/FFmpeg-AAR-Lizenz, enthaltene Bibliotheken und ABIs, Corresponding Source und Weiterverteilungspflichten einschließlich bereits öffentlich verfügbarer Debug-Artefakte klären ([NOTICE](../NOTICE)). Keine Lizenzfreigabe oder Behauptung eines Rechtsverstoßes allein aus der Wrapper-Lizenz. Vor weiterer öffentlicher Distribution klären, unabhängig vom lokalen Projektabschluss.

## Pflege

| Status | Bedeutung |
| --- | --- |
| `READY` | Ausführbar; aktive Bearbeitung und Prüfstand im zugehörigen PR |
| `BLOCKED` | Blocker und nächsten Schritt benennen |
| `PLANNED` | Abhängig/vorläufig, nicht freigegeben |

1. Dieses Register führt nur offene Aufgaben und ihre noch relevanten Abhängigkeiten. Neue Aufgaben ausschließlich hier erfassen.
2. Jede eigenständig ausführbare Aufgabe hat eine stabile, nie wiederverwendete ID, eine eigene Überschrift, einen maßgeblichen Status und risikogerechte Angaben zu Umfang, Akzeptanz und Prüfung.
3. `PLAN.md` enthält nur die Work-Order-Aufteilung der aktiven Aufgabe, ist kein Register und wird vor Ready gelöscht ([WORKFLOWS](WORKFLOWS.md#1-pr--und-branch-lebenszyklus)).
4. Den nächsten regulären Entwicklungsschritt ausdrücklich benennen oder „Kein regulärer Entwicklungsschritt“ vermerken. Unabhängige Aufgaben nur bei einschlägigem Auftrag oder relevanter Freigabebedingung beginnen; READY allein genügt nicht.
5. Vorübergehende Bearbeitungs- und CI-Stände gehören in den PR, dauerhafte Blocker mit nächstem Schritt hierher. Bis zum Merge bleibt die integrierte Roadmap maßgeblich.
6. Abschluss im selben PR: Eintrag samt erledigter Unteraufgaben, erfüllter Abhängigkeiten und Verweisen darauf entfernen; verbleibende Abhängigkeiten und nächsten Schritt aktualisieren; gültige Erkenntnisse in die Verträge übernehmen. Leere Meilensteine entfallen.
7. Nachfolgende Aufgaben nur auf READY setzen, wenn mit dem Merge alle Voraussetzungen und Freigaben erfüllt sind; sonst PLANNED oder BLOCKED mit Grund.
8. Vom Nutzer verworfene Aufgaben ebenfalls entfernen und die Entscheidung im PR belegen.
9. Keine Chroniken, DONE-Tabellen, historischen Linksammlungen oder parallelen Register; Git und PRs bewahren die Historie. Abwesende IDs nicht ohne Auftrag wiedereröffnen.
10. Offene Blocker und Freigabebedingungen bleiben bis zur tatsächlichen Klärung erhalten. Keine Abschlussquote aus ungleich großen Aufgaben.
