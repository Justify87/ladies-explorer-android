# PLAN — REF: App-Überarbeitung „schnell, robust, schlank“

Aktiver Plan nach [AGENTS §1](../AGENTS.md#1-work-order--und-sitzungsregeln-verbindlich). Grundlage: Prüfübersicht „Ladies Explorer – Prüfung aus Nutzersicht“ (22 Funde, unten F01–F22) und die Eigentümerentscheidungen vom 19.12.2026.

## 1. Eigentümerentscheidungen (19.12.2026, verbindlich)

| # | Entscheidung | Folge |
| --- | --- | --- |
| E1 | Kein Backup, kein Import, kein Export. | D-01 bleibt inhaltlich; Gerätetransfer wird ausgeschlossen (WO-03). |
| E2 | Hintergrundsuche mit Benachrichtigung: ja. | WO-13. |
| E3 | Favorit = Person/Anzeige, die besonders zusagt (Stufe über Gefällt). | WO-08. |
| E4 | Interaktive Karte bleibt, Nutzen und Bedienung deutlich besser: Nähe, Häufungen, Ø-Preis je Gruppe falls verfügbar. | WO-16, WO-17. |
| E5 | Verträge und Konsistenzmodell verschlanken, Schutzprüfungen dürfen wegfallen. | WO-01, WO-02, WO-05, WO-06. |
| E6 | Komplettes Refactoring erlaubt; Ziel: robust, flüssig, konsistent, modern-schlankes Design, schnell zum Ziel. | gesamter Plan |

**Annahmen (vom Eigentümer bei Freigabe zu bestätigen oder zu korrigieren):**
- A1 „Später“ entfällt als eigener Zustand; stattdessen „Überspringen“: Profil bleibt unbewertet und erscheint bei der nächsten Suche wieder.
- A2 „Nähe“ ohne GPS: ein manuell gesetzter Bezugsort (PLZ oder Ort) in den Einstellungen; keine Standortberechtigung (D-09 bleibt).
- A3 Ø-Preis je Gruppe nur aus den manuellen Preislisten (D-10 bleibt), Vergleichsbasis eine feste Leistungsdauer (Standard 1 Stunde); ohne Werte kein Preis.
- A4 App-Sperre: verdeckte Vorschau immer, Biometrie-/Geräte-PIN-Sperre optional; neutraler App-Name/Icon verworfen (YAGNI).

## 2. Abdeckung der Funde

| Fund | Kurz | Umsetzung |
| --- | --- | --- |
| F01 | Kein Backup | Verworfen gemäß E1; Gerätetransfer schließen: WO-03 |
| F02 | Keine App-Sperre | WO-04 |
| F03 | Bildarchiv wächst unbegrenzt | WO-19 |
| F04 | Zu viele Suchbegriffe/-zustände | WO-10 |
| F05 | Warten bis Suchende | WO-11 |
| F06 | NATURAL missverständlich | WO-10 (Beschriftung „Ohne KI-Markierung“) |
| F07 | Vier Bewertungsarten | WO-08 |
| F08 | „Später“ vergisst sich | WO-08 (A1) |
| F09 | Likes ausblenden an drei Stellen | WO-09 |
| F10 | Karte mit begrenztem Nutzen | WO-16, WO-17 |
| F11 | Technische Profilsektionen | WO-14 |
| F12 | Zusammenführen endgültig | WO-15 |
| F13 | Notizkonflikt-Dialoge | WO-06 |
| F14 | Alles nur manuell | WO-13 |
| F15 | „Neu & geändert“ fest 36 h | WO-12 |
| F16 | Drei Untermenüs, viel Entwicklerwerkzeug | WO-18 |
| F17 | Keine Über-/Lizenzseite | WO-18 |
| F18 | Rohe Fehlertexte | WO-20 |
| F19 | Überdimensioniertes Konsistenzmodell | WO-05, WO-06 |
| F20 | Riesiges zentrales ViewModel | WO-07 |
| F21 | Regelwerk bremst Nutzwert | WO-01, WO-02 |
| F22 | Abhängigkeit vom Quell-HTML still | WO-20 |

## 3. Ablauf, Meilensteine und PRs

- Je Meilenstein ein Draft-PR gegen `main`; Lebenszyklus, CI und Merge nach [WORKFLOWS](WORKFLOWS.md). Merge nur mit Eigentümerfreigabe.
- Je WO ein eigener schlanker Thread mit genau dem Auftragstext aus §4; Commit `wo-<ID>: …` auf dem Meilenstein-Branch. Kein WO beginnt vor Merge seiner Abhängigkeiten in den Meilenstein-Branch bzw. nach `main`.
- `PLAN.md` bleibt bis zum letzten Meilenstein auf `main`; jeder Meilenstein-PR entfernt seine erledigten WOs hier, der letzte löscht die Datei (Regel wird in WO-01 in WORKFLOWS übernommen).
- Ein Zero-History-Review je Meilenstein-PR auf dem eingefrorenen Kandidaten.
- Tests: Jede WO entfernt Tests abgelösten Verhaltens und sichert neues Verhalten schmal in der passenden Schicht ([AGENTS §5](../AGENTS.md#5-bereinigung-und-schreibregeln)).

| Meilenstein | WOs | Ergebnis |
| --- | --- | --- |
| M1 Fundament | 01–04 | schlanke Verträge, reduzierte Prüfungen, Datenschutz |
| M2 Architektur | 05–07 | einfaches Schreibmodell, kleine ViewModels |
| M3 Kernflows | 08–12 | Bewerten, Sichtbarkeit, Suche, Neuigkeiten |
| M4 Beobachten und Profil | 13–15 | Hintergrundprüfung, Profil, Zusammenführen |
| M5 Karte | 16–17 | Nähe, Häufungen, Ø-Preis |
| M6 Einstellungen und Feinschliff | 18–21 | flache Einstellungen, Speicher, Fehler, Design-Durchgang |

Abhängigkeiten: WO-01 → alle. WO-05 → WO-06 → WO-07 → alle UI-WOs ab WO-08. WO-08 → WO-09. WO-10 → WO-11. WO-12 → WO-13. WO-16 → WO-17. WO-18 → WO-19. WO-21 zuletzt. WO-02, WO-03, WO-04 nur nach WO-01, untereinander unabhängig.

## 4. Work Orders

Gemeinsame Grenzen aller WOs: keine realen Quellzugriffe in Tests, keine privaten Daten in Git, keine abgeschwächten Assertions/Timeouts; neue Abhängigkeiten nur, wo der WO sie nennt. Lesebudget nach [AGENTS §2](../AGENTS.md#2-kontext-und-delegation-verbindlich). UI-WOs gestalten jeden berührten Bildschirm gleich nach dem Designsystem aus DESIGN (WO-01); WO-21 gleicht nur Reste an. Rückgabe < 150 Wörter: Status, Commit-SHA, geänderte Pfade, Befunde.

### WO-01 — Verträge auf Zielbild neu schneiden (M1)

- **Ziel:** PRODUCT, ARCHITECTURE, DESIGN, DECISIONS, WORKFLOWS beschreiben das Zielbild aus §1 knapp und widerspruchsfrei.
- **Bereiche:** `.project/PRODUCT.md`, `.project/ARCHITECTURE.md`, `DESIGN.md`, `.project/DECISIONS.md`, `.project/WORKFLOWS.md`, `.project/ROADMAP.md`, `AGENTS.md` §3 (nur Links).
- **Auftrag:** PRODUCT auf Nutzerziele und harte Grenzen kürzen (≤ 120 Zeilen): lokal, keine Telemetrie, keine erfundenen Daten, kein GPS, kein Backup/Import/Export (E1), Bewertung Nein/Gefällt/Favorit + Überspringen (E3, A1), Hintergrundprüfung mit Benachrichtigung (E2), Karte mit Bezugsort, Häufungen, Ø-Preis (E4, A2, A3), App-Sperre (A4), Neuigkeiten „seit letztem Besuch“. ARCHITECTURE auf Datenhoheit (Rust/SQLite/UniFFI), Netzwerkgrenze, libmpv-Grenze, Hintergrundarbeit und ein einfaches Schreibmodell kürzen (≤ 150 Zeilen): Rust serialisiert Schreibvorgänge, UI liest nach jedem Schreiben neu, Erwartungsprüfungen nur bei Swipe-Undo und Zusammenführen. DESIGN auf Richtwerte und Designsystem (Farben, Typo, Abstände, Komponenten, Navigation) kürzen (≤ 100 Zeilen), keine Pixel-/Prozentpflichten. DECISIONS: D-01 präzisieren (kein Backup/Import/Export), D-08 bis D-12 prüfen, neue Einträge für E2–E5. WORKFLOWS: PLAN-Regel für mehrere Meilenstein-PRs (§3). ROADMAP: „Nächster Schritt: REF gemäß PLAN.md“, SEC-D2D-01 entfernen (geht in WO-03 auf), L01 behalten.
- **Abnahme:** Jede Aussage an genau einer Stelle; keine Verweise auf entfallene Begriffe (Run-Token, Drain, Generation, Vorschau-Count, Später, Top 5); `python3 -m unittest discover -s tools -p test_ci_scope.py` grün; reiner Doku-Diff.

### WO-02 — Architekturprüfungen verschlanken (M1)

- **Ziel:** `tools/check_architecture.py` prüft nur noch die harten Grenzen aus der neuen ARCHITECTURE §10.
- **Bereiche:** `tools/check_architecture.py`, `tools/test_check_architecture.py`, `.github/workflows/android.yml` (nur falls Aufrufe entfallen), `tools/m05-reference.py` (entfernen, falls ohne Nutzer).
- **Auftrag:** Behalten: Quell-HTTP nur in Rust (ARC-01), keine SQL/Room in Kotlin (ARC-02), keine eingecheckten Bindings/Binaries (ARC-04), libmpv nur lokale Dateien (ARC-07), keine Standortberechtigung und Backup aus im APK (Teil ARC-08). Streichen: kompilierte Signaturprüfung ARC-03, ARC-05/ARC-06 und übrige ARC-08-Feinregeln, sofern WO-01 sie nicht mehr fordert. Tests entsprechend kürzen.
- **Abnahme:** `python3 tools/check_architecture.py` und `python3 -m unittest discover -s tools -p 'test_*.py'` grün; jede verbleibende Regel hat einen positiven und negativen Test; ARCHITECTURE §10 und Skript stimmen überein.

### WO-03 — Gerätetransfer privater Daten ausschließen (M1)

- **Ziel:** Keine App-Daten in Cloud-Backup oder Gerät-zu-Gerät-Transfer (E1).
- **Bereiche:** `app/src/main/AndroidManifest.xml`, neue `app/src/main/res/xml/data_extraction_rules.xml` und `backup_rules.xml`, ARC-08-Teil in `tools/check_architecture.py`.
- **Auftrag:** `allowBackup="false"` behalten; `dataExtractionRules` (API 31+, cloud-backup und device-transfer alle Domains ausschließen) und `fullBackupContent` (API 29–30) setzen; Cross-Platform-Transfer (API 36.1) prüfen und ggf. ausschließen. Prüfung im Skript ergänzen (positiv/negativ).
- **Abnahme:** Skript-Tests grün; Manifest im gebauten APK enthält die Regeln (CI `scope=android`); Herstellergrenzen im PR offengelegt.

### WO-04 — Verdeckte Vorschau und optionale App-Sperre (M1)

- **Ziel:** Inhalte sind in der App-Übersicht verdeckt; optional sperrt Biometrie/Geräte-PIN die App beim Öffnen und nach 5 min im Hintergrund.
- **Bereiche:** `MainActivity.kt`, `ui/AppShell.kt`, Einstellungsablage in `core/CoreStore.kt` (SharedPreferences), neue Abhängigkeit `androidx.biometric` in `gradle/libs.versions.toml` und `app/build.gradle.kts`.
- **Auftrag:** `FLAG_SECURE` dauerhaft setzen; Schalter „App sperren“ (Standard aus); Sperrbildschirm mit `BiometricPrompt` (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL`); bei fehlender Gerätesicherung Schalter deaktiviert mit Hinweis.
- **Abnahme:** JVM-Test für die Sperrlogik (Zeitgrenze, Schalter); `./gradlew :app:testDebugUnitTest --tests '*AppLock*' -Pladies.abis=arm64-v8a` bzw. CI `scope=android` mit Filter grün.

### WO-05 — Rust: einfaches Schreibmodell (M2)

- **Ziel:** Rust-Core führt alle Schreibvorgänge seriell aus; FFI-Schreibfunktionen verlangen keine erwarteten Fachwerte mehr außer bei Swipe-Undo und Zusammenführen.
- **Bereiche:** `rust/ladies-core/src/lib.rs`, `operation.rs`, `discovery.rs`, `saved_search.rs`, `identity.rs`, `profile_detail.rs`; Kotlin-Aufrufer nur so weit, dass es kompiliert (`core/CoreStore.kt`, `ui/MainViewModel.kt`).
- **Auftrag:** Erwartungs-/Revisionsparameter (Owner, Präferenz, Favorit, Notiz, Generation) aus Schreib-APIs entfernen; eine Schreibsperre bzw. Warteschlange um die Verbindung; `RequestControl`-Cancel nur für lange Quellläufe behalten. Abgelöste Fehlervarianten und Tests entfernen.
- **Abnahme:** `(cd rust && cargo test --workspace --locked)` grün; Kotlin kompiliert (CI `scope=android`); keine Erwartungsparameter außerhalb Undo/Merge (`rg -n expected rust/ladies-core/src` belegt).

### WO-06 — Kotlin: Admission, Drain und Generationen entfernen (M2)

- **Ziel:** UI-Aktionen schreiben direkt über CoreStore und laden danach den betroffenen Zustand neu; keine Tokens, Generationen oder Drain-Logik außer Swipe-Undo.
- **Bereiche:** `ui/MainViewModel.kt`, `ui/*State.kt`, `ui/StandaloneProfileOperations.kt`, `ui/SwipeProjectionInvalidation.kt`, `ui/ProfileNoteState.kt`, `ui/ProfilePreferenceOperation.kt`, zugehörige Tests unter `app/src/test`.
- **Auftrag:** Pro Aktion: `viewModelScope.launch { core.write(); reload() }`; laufende Suche abbrechbar über `Job.cancel()`. Notizen automatisch speichern (Debounce ~800 ms, letzte Eingabe gewinnt), Konfliktdialoge entfernen (F13). Abgelöste Klassen, Tests und Kommentare löschen.
- **Abnahme:** `./gradlew :app:testDebugUnitTest -Pladies.abis=arm64-v8a` grün (CI `scope=android`); `rg -n 'Generation|Drain|Admission|Token' app/src/main` ohne Treffer außer Swipe-Undo.

### WO-07 — MainViewModel nach Bereichen aufteilen (M2)

- **Ziel:** Je Bereich ein ViewModel (Suche, Entdecken, Gespeichert, Profil, Karte, Einstellungen); keines > 400 Zeilen.
- **Bereiche:** `ui/MainViewModel.kt`, `ui/LadiesApp.kt`, `ui/AppShell.kt`, `ui/ShellRoute.kt`, betroffene Tests.
- **Auftrag:** Verhaltensgleich aufteilen; gemeinsamer Zustand (aktuelle Ergebnismenge, Bewertungen) über ein schmales gemeinsames Repository auf CoreStore statt Querverweisen zwischen ViewModels. `MainViewModel` entfällt.
- **Abnahme:** JVM-Tests grün (CI `scope=android`); `MainViewModel.kt` gelöscht; `wc -l app/src/main/java/**/ui/*ViewModel.kt` je ≤ 400.

### WO-08 — Bewertung: Nein / Gefällt / Favorit, Überspringen (M3)

- **Ziel:** Drei Bewertungen plus Überspringen; Favorit ist die Stufe über Gefällt; Neutral nur als „Bewertung zurücknehmen“ im Profil (F07, F08, E3, A1).
- **Bereiche:** `rust/ladies-core/src/schema.rs` (Migration), `discovery.rs`, `lib.rs`; `ui/SwipeProfile.kt`, `ui/DiscoveryScreen.kt`, `ui/DiscoveryGridScreen.kt`, `ui/SwipeDeckState.kt`, Profilaktionen.
- **Auftrag:** Präferenz als ein Wert `none|dislike|like|favorite`; Schema-Migration: bisher Favorit → `favorite` (auch bei Dislike), sonst Präferenz übernehmen. „Später“ und seinen Sitzungszustand entfernen, „Überspringen“ bewertet nicht. Swipe: links Nein, rechts Gefällt, Favorit-Knopf; Grid-Aktionen gleich.
- **Abnahme:** Rust-Test der Migration (alle vier Ausgangskombinationen) und der Präferenzwerte grün; JVM-Test Deck (Überspringen, Undo) grün.

### WO-09 — Eine Sichtbarkeitssteuerung im Entdecken (M3)

- **Ziel:** Genau eine Stelle „Zeige: Unbewertete · mit Gefällt/Favorit · Alle“ im Entdecken-Kopf (F09).
- **Bereiche:** `ui/DiscoveryChrome.kt`, `ui/DiscoveryState.kt`, `ui/SearchFilterEditor.kt`, Einstellungen (globale Ausblendung, Replay-Likes), Rust-Filter in `discovery.rs`.
- **Auftrag:** Lokalen Suchfilter „Likes ausblenden“, globale Einstellung und „Likes erneut zeigen“ entfernen; Auswahl wird gespeichert und gilt für Swipe, Grid und Karte. Dislikes immer ausgeblendet.
- **Abnahme:** Rust- oder JVM-Test der drei Modi grün; keine weiteren Ausblendschalter (`rg -n 'hideLiked|replayLikes'` leer).

### WO-10 — Suche vereinfachen und „Meine Suchen“ (M3)

- **Ziel:** Filter einstellen → Suchen; letzte Suche ist Start beim nächsten Öffnen; Top 5 und gespeicherte Suchen bilden eine Liste „Meine Suchen“ (F04, F06).
- **Bereiche:** `ui/SearchScreen.kt`, `ui/SearchState.kt`, `ui/SearchFilterEditor.kt`, `ui/SavedSearchScreen.kt`, `ui/SavedSearchState.kt`, `rust/ladies-core/src/saved_search.rs`, `source/filter.rs`, `source/filter_catalog.json` (nur Beschriftung).
- **Auftrag:** Entwurf/Vorschau-Count/„Als Standard speichern“ entfernen; Suchknopf ohne Zahl (optional „ca. N“ nur wenn exakt aus Quelle bekannt). Zuletzt ausgeführte Filter automatisch persistieren. „Meine Suchen“: speichern, umbenennen, löschen, mit einem Tipp ausführen; Top-5-Speicher entfällt (Migration: Top-5-Einträge werden gespeicherte Suchen). NATURAL sichtbar als „Ohne KI-Markierung“.
- **Abnahme:** Rust-Test Migration Top 5 → gespeicherte Suchen und Persistenz letzte Suche; JVM-Test Suchablauf grün.

### WO-11 — Ergebnisse nach der ersten Seite zeigen (M3)

- **Ziel:** Entdecken öffnet nach Seite 1; weitere Seiten laden im Hintergrund mit Fortschritt „Seite x von y“ (F05).
- **Bereiche:** `rust/ladies-core/src/source/network.rs`, `source/storage.rs`, `lib.rs` (Seitenfortschritt als Callback oder Abfrage), `ui/SearchState.kt` bzw. Such-ViewModel, `ui/DiscoveryChrome.kt`.
- **Auftrag:** Seitenweise persistieren und Ergebnismenge nach jeder Seite erweitern, ohne Reihenfolge bereits gesehener Karten zu ändern; Pause zwischen Seiten (350 ms) und Seitengrenze bleiben; Abbruch behält geladene Seiten als Teilresultat mit sichtbarem Hinweis.
- **Abnahme:** Rust-Test mit synthetischen Seiten (Fortschritt, stabile Reihenfolge, Abbruch nach Seite 2); JVM-Test Navigation nach Seite 1 grün.

### WO-12 — Neuigkeiten „seit deinem letzten Besuch“ (M3)

- **Ziel:** „Neu & geändert“ zeigt alles seit der letzten ausdrücklichen Quittierung statt fester 36 h (F15).
- **Bereiche:** `rust/ladies-core/src/saved_search.rs`, `history.rs`, Gespeichert-Oberfläche.
- **Auftrag:** Zeitfenster durch gespeicherten Quittierungszeitpunkt je gespeicherter Suche/Favoritenliste ersetzen; Erstnutzung: letzte 7 Tage. Quittierung bleibt ausdrücklich.
- **Abnahme:** Rust-Test: Änderung nach 3 Tagen ohne Besuch erscheint; nach Quittierung nicht mehr.

### WO-13 — Hintergrundprüfung mit Benachrichtigung (M4)

- **Ziel:** Optional täglich (Standard an, nur bei unbegrenztem Netz und ausreichendem Akku) gespeicherte Suchen ausführen und Favoriten-Status prüfen; Benachrichtigung „N neue Treffer“ bzw. „Favorit X wieder aktiv“ (F14, E2).
- **Bereiche:** neue Abhängigkeit `androidx.work`; neuer Worker unter `app/src/main/java/.../core/`; `core/CoreStore.kt`; Manifest (`POST_NOTIFICATIONS`); Rust-Einstieg für „alle gespeicherten Suchen prüfen“ in `saved_search.rs`/`lib.rs`; Einstellung „Hintergrundprüfung“ mit Intervall (täglich/12 h).
- **Auftrag:** `PeriodicWorkRequest` mit Constraints; Worker nutzt dieselben Rust-Pfade wie die manuelle Prüfung, quittiert nichts; Tipp auf Benachrichtigung öffnet „Meine Suchen“ bzw. das Profil. Berechtigungsabfrage beim Einschalten.
- **Abnahme:** JVM-Test des Workers mit `work-testing` und Fake-CoreStore (Benachrichtigungsinhalt, keine Quittierung); Rust-Test des Sammellaufs mit synthetischen Daten.

### WO-14 — Profil auf vier Blöcke reduzieren (M4)

- **Ziel:** Profil zeigt: Über das Profil · Meine Notiz und Begegnungen · Preise · Verlauf (Zeitleiste „Was hat sich geändert“); Identitätsanalyse nur bei konkretem Hinweis „Mögliche gleiche Person“ (F11).
- **Bereiche:** `ui/ProfilePanels.kt`, `ui/ProfileComponents.kt`, `ui/ProfilePanelState.kt`, `ui/ProfilePresentation.kt`, `ui/HistoryPresentation.kt`, `ui/ProfileDetailScreen.kt`; Rust nur falls die Zeitleiste ein neues Lesemodell braucht (`history.rs`).
- **Auftrag:** Sektionen „Analyse/Identität“, „Archivierte Bildreferenzen“, „Geteilte Assets“ und Snapshot-Vorher/Nachher entfernen bzw. in Zeitleiste und Hinweis überführen.
- **Abnahme:** JVM-Test der Profilsektionen (vier Blöcke, Hinweis nur bei Treffer) grün; entfernte Komponenten und Tests gelöscht.

### WO-15 — Zusammenführen rückgängig machen, Konflikte per Auswahl (M4)

- **Ziel:** Das letzte Zusammenführen lässt sich rückgängig machen; Konflikte (Bewertung, Notiz) werden im Dialog ausgewählt statt blockiert (F12).
- **Bereiche:** `rust/ladies-core/src/identity.rs`, `schema.rs`, `lib.rs`; Zusammenführen-Dialog in `ui/StandaloneProfileOperations.kt` bzw. Profil-ViewModel.
- **Auftrag:** Vor dem Merge Ausgangszustand beider Personen in einer Undo-Tabelle sichern (nur letzter Merge); Undo stellt beide wieder her, solange keine spätere Änderung an der Zielperson erfolgte, sonst klare Meldung. Dialog: „Welche Bewertung/Notiz behalten?“ (Notizen optional zusammenfügen).
- **Abnahme:** Rust-Tests Merge → Undo (Gleichheit vorher/nachher), Undo nach Folgeänderung abgelehnt, Konfliktauswahl wirkt.

### WO-16 — Rust: Ortsgruppen mit Entfernung und Ø-Preis (M5)

- **Ziel:** Core liefert für die aktuelle Ergebnismenge Ortsgruppen (Ort/PLZ-Bereich, Anzahl, Koordinate, Entfernung zum Bezugsort, Ø-Preis und Anzahl Preiswerte) (E4, A2, A3).
- **Bereiche:** `rust/ladies-core/src/map.rs`, `prices.rs`, `lib.rs`; Bezugsort-Speicher (Einstellung, aufgelöst über vorhandene lokale GeoNames-Daten).
- **Auftrag:** Bezugsort setzen/lesen (PLZ oder Ort, lokal aufgelöst, kein Netz); Gruppierung nach belegtem Ort; Entfernung Luftlinie; Ø-Preis aus jüngster Preisliste je Person für die Vergleichsdauer (Standard 60 min), nur wenn vorhanden. Sortierung „nächste zuerst“.
- **Abnahme:** Rust-Tests: Gruppierung, Entfernung, Ø-Preis mit 0/1/n Werten, unbekannter Bezugsort.

### WO-17 — Karte: Bedienung und Nutzen (M5)

- **Ziel:** Karte zeigt Häufungen mit Anzahl und Ø-Preis, Bezugsort-Marker, und eine aufziehbare Liste „Nächste zuerst“; Tipp auf Gruppe zeigt deren Profile (F10, E4).
- **Bereiche:** `ui/MapScreen.kt`, `ui/MapMarkerImages.kt`, Karten-ViewModel, Einstellung Bezugsort.
- **Auftrag:** MapLibre-Cluster durch Core-Gruppen ersetzen bzw. speisen; Bottom-Sheet mit Gruppenliste (Ort, Entfernung, Anzahl, Ø-Preis); „Auf Bezugsort zentrieren“; Gruppe öffnet Profile im Swipe-Deck. Code kürzen, wo MapLibre-Cluster-Sonderlogik entfällt.
- **Abnahme:** JVM-Test Karten-ViewModel (Gruppenliste, Sortierung, Auswahl) grün; `MapScreen.kt` ≤ 500 Zeilen.

### WO-18 — Einstellungen flach, Über und Lizenzen (M6)

- **Ziel:** Eine Einstellungsseite mit Gruppen Anzeige · Privatsphäre · Hintergrundprüfung · Karte (Bezugsort) · Speicher · Über und Lizenzen; Diagnose (Logs, HTTP-Aufzeichnung, HAR) nur im Debug-Build oder nach siebenmal Tippen auf die Version (F16, F17).
- **Bereiche:** Einstellungs-UI (in `ui/LadiesApp.kt`/`ui/AppShell.kt` bzw. eigenes Settings-ViewModel), `NOTICE`, neue Lizenzseite.
- **Auftrag:** Untermenüs auflösen; Lizenzseite mit Version und Hinweisen zu libmpv/FFmpeg, MapLibre, GeoNames aus `NOTICE`; Diagnosebereich verstecken, Funktion unverändert.
- **Abnahme:** JVM-Test Sichtbarkeit Diagnosebereich (Release verborgen, Freischaltung); Lizenztexte stimmen mit `NOTICE` überein.

### WO-19 — Speicheranzeige und Aufräumen (M6)

- **Ziel:** Einstellungen zeigen Speicherverbrauch (DB, Bilder, Videos) und bieten „Bilder von Nein-Profilen entfernen“ sowie „Bilder von Inseraten, die > 90 Tage nicht gesehen wurden, entfernen“ (F03).
- **Bereiche:** `rust/ladies-core/src/media.rs`, `schema.rs`, `lib.rs`; Speicher-Gruppe der Einstellungen.
- **Auftrag:** Größen aus Archiv ermitteln; Aufräumen löscht Dateien und Archivreferenzen transaktional, Favoriten und Gefällt nie; Ergebnis „x MB frei“.
- **Abnahme:** Rust-Tests: Größenberechnung, Aufräumen schont Favorit/Gefällt, keine verwaisten Referenzen.

### WO-20 — Verständliche Fehler und Quellenänderung (M6)

- **Ziel:** Nutzer sehen verständliche Meldungen mit aufklappbaren Details; erkennt der Parser eine geänderte Quellstruktur, erscheint „Die Quelle hat sich geändert, Suche eingeschränkt“ statt stiller Teilresultate (F18, F22).
- **Bereiche:** Fehlertypen in `rust/ladies-core/src/lib.rs` und `source/parse.rs`; zentrale Fehlerabbildung in Kotlin (neue Datei `ui/ErrorText.kt`), Aufrufstellen mit „Fehler: …“.
- **Auftrag:** Fehlerkategorien (offline, Zeitüberschreitung, Quelle geändert, Speicher, unbekannt) im Core; Parser meldet Strukturbruch, wenn Pflichtmerkmale auf einer Seite fehlen; Kotlin bildet Kategorie → Text ab.
- **Abnahme:** Rust-Test Strukturbruch mit synthetischem HTML; JVM-Test der Abbildung; `rg -n '"Fehler: ' app/src/main` leer.

### WO-21 — Design-Durchgang und Abschluss (M6)

- **Ziel:** Alle Bildschirme folgen dem schlanken Designsystem aus DESIGN (einheitliche Abstände, Typo, Komponenten, Leer-/Lade-/Fehlerzustände); tote Pfade entfernt; `PLAN.md` gelöscht.
- **Bereiche:** `ui/LadiesTheme.kt`, `ui/ScreenFormComponents.kt`, alle Screens; `design-referenz/` (entfernen oder aktualisieren); `.project/ROADMAP.md`.
- **Auftrag:** Theme-Tokens zentral, Abweichungen in Screens beseitigen; ungenutzten Code/Ressourcen/Tests entfernen (Android-Lint „unused“); ROADMAP-Abschluss vorbereiten.
- **Abnahme:** Volle CI im Ready-PR grün; Lint ohne neue Warnungen; Zero-History-Review ohne blockierende Befunde.
