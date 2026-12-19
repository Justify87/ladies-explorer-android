# Architektur

Technischer Soll-Vertrag: Datenhoheit, Grenzen, Schreibmodell, Hintergrundarbeit und automatisierte Prüfungen. Fachliches Soll: [PRODUCT](PRODUCT.md).

**Index:** §1 Verbindliche Grenzen | §2 Systemübersicht | §3 Domäne und Persistenz | §4 Quellzugriff und Medien | §5 Oberfläche und Datenfluss | §6 Schreibmodell | §7 Hintergrundarbeit | §8 Diagnose | §9 Karte, Standort und Android-Grenzen | §10 Automatisierte Architekturverträge

## §1 Verbindliche Grenzen

- Eigenständige lokale Android-App mit einer APK. Kein Server, Cloud-Backend, WebView-Port oder Python-/Node-Runtime ([D-02](DECISIONS.md)).
- **Datenhoheit:** Der Rust-Core ist die einzige fachliche Autorität für Quellverarbeitung, Identität, Schreibvorgänge und SQLite ([D-03](DECISIONS.md), [D-04](DECISIONS.md)). Kotlin/Compose (Material 3) verantwortet Darstellung, Navigation, Interaktion und Lebenszyklus. Kein zweiter fachlicher Datenstore, keine zweite Profilimplementierung.
- **Typisierte Grenze:** beim Gradle-Build generiertes UniFFI/JNA; generierte Bindings und native Binaries werden weder eingecheckt noch manuell geändert ([D-07](DECISIONS.md)).
- **Netzwerk:** Quellanfragen ausschließlich über Rust (§4, [D-05](DECISIONS.md)). **libmpv:** nur lokale, von Rust validierte Dateien ([D-06](DECISIONS.md)).
- Komponenten und Klassen ab §2 beschreiben die Zielstruktur; Aufteilung innerhalb dieser Grenzen ist frei refaktorierbar.

## §2 Systemübersicht

```text
Android · MainActivity / LadiesApplication / Worker
    Compose · LadiesApp / Screens / Profil
        ViewModels je Bereich · Suche, Entdecken, Gespeichert, Profil, Karte, Einstellungen
        Repository · gemeinsame Ergebnismenge und Bewertungen auf CoreStore
        CoreStore · typisierte, abbrechbare IO-Fassade
            generierte UniFFI-Bindings / JNA
            LadiesCore · Rust
                SQLite · app-private DB
                Medienarchiv · app-private Dateien
                HTTP-Client · Quelle, APIs, Medien-CDNs

Coil 3 ── RustImageNetworkClient ── CoreStore ── Rust-HTTP
GalleryVideo ── CoreStore ── Rust-HTTP ── lokale Datei ── libmpv
MapLibre ── eigene Kartenressourcen
Externe Intents ── Dialer / WhatsApp / Originalprofil
```

| Bestandteil | Zuständigkeit |
| --- | --- |
| App | `LadiesApplication` hält `CoreStore` und stellt Coil bereit; `MainActivity`/`LadiesApp` binden Navigation und Lebenszyklus. |
| UI | `ui/`: Screens, Komponenten, ViewModels je Bereich. Keine SQLite- oder Quellen-HTTP-Verarbeitung. ViewModels kennen einander nicht; gemeinsamer Zustand liegt im Repository. |
| FFI | `core/CoreStore.kt` kapselt die private `LadiesCore`-Instanz; UI nutzt nur die Fassade, generierte Records und `RequestControl`. |
| Domäne | `rust/ladies-core/src/`: `lib.rs` API; `source/` Suche, Transport, Parser, Speicherung; Module für Entdecken, gespeicherte Suchen, Profil, Identität, Historie, Medien, Karte, Diagnose; `schema.rs` Schema und Migrationen. |

Codepfade: [Android](../app/src/main/java/de/justify87/ladiesexplorer), [Rust](../rust/ladies-core/src). Herkunft und Lizenzen: [NOTICE](../NOTICE).

## §3 Domäne und Persistenz

- **Identität:** Person ist die kanonische Identität ([PRODUCT §5](PRODUCT.md#5-personen-und-zusammenführen)). `(source, external_profile_id)` und `(source, external_listing_id)` sind eindeutig. Quellsnapshots, Beobachtungen und Nutzerzustand werden getrennt gespeichert.
- **Nutzerzustand:** Bewertung als ein Wert `none | dislike | like | favorite` und Notiz je Person.
- **Tabellen (Bereiche):** Identität/Nutzerzustand (`persons`, `person_user_state`, `source_profiles`, `listings`, `person_identifiers`); Inhalt/Historie (`listing_snapshots`, `snapshot_values`, `listing_observations`, `change_events`); Medien (`media_assets`, `media_sources`, `snapshot_media`); Suche (`search_runs`, `search_results`, `saved_searches`, `saved_search_results`); Identitätsevidenz (`identity_evidence`, `identity_events`); Begegnungen/Preise (`encounters`, `encounter_services`, `price_lists`, `price_items`); `app_settings`; `listing_locations`.
- **SQLite:** app-private Datenbank `filesDir/ladies.sqlite`, `application_id = 0x4C445850`, versioniert über `user_version`. Installation und Migrationen laufen transaktional und validiert vor Freigabe des Stores; fremde, beschädigte oder neuere Schemata ergeben typisierte Fehler, echte Nutzerdaten werden nie implizit gelöscht. `foreign_keys=ON`, parametrisierte SQL-Anweisungen.
- **Historie:** Ein Profilabruf speichert Snapshot, Beobachtung und tatsächliche Feld-/Medienänderungen in einer Transaktion. Identische Inhalte erzeugen nur Beobachtungen. Rückkehr zu früherem Inhalt aktiviert dessen Snapshot als echten Übergang.
- **Identitätsevidenz:** normalisierte Telefonnummer, Quellprofil-ID und 64-bit-dHash (Abstand ≤ 8). Konflikte werden als Evidenz protokolliert, nie automatisch zusammengeführt.
- **Zusammenführen:** eine Transaktion. Vorher sichert Rust den Ausgangszustand beider Personen (nur der letzte Vorgang); Undo stellt beide wieder her, wenn die Zielperson seitdem unverändert ist. Bewertungs-/Notizkonflikte entscheidet die übergebene Nutzerauswahl. Anzeigen, Quellprofile, Kennungen, Begegnungen und Historie bleiben erhalten.

## §4 Quellzugriff und Medien

- **Netzwerkgrenze:** Alle app-internen HTTP(S)-Anfragen an die Quelle, ihre APIs, Subdomains und Medien-CDNs laufen über Rust. Kotlin hat keinen Quellen-HTTP-Client. MapLibre lädt eigene Kartenressourcen; bewusst ausgelöste Intents sind keine Quellanfragen.
- **Transport:** HTTPS, Cookie-Jar, Host-Allowlist, eigener Redirect-Handler (max. 5), 25 s je Request, 8 MiB Antwortlimit, 350 ms Pause zwischen Seiten.
- **Parser:** HTML-Seite 1 liefert Karten und Suchkonfiguration, JSON-API-Folgeseiten liefern Inhalt, Seitenzahl, Anzeigenzahl und bestätigten Radius; Deduplizierung nach Anzeigen-ID. Fehlende Radiusbestätigung, widersprüchliche Metadaten, ausbleibender Fortschritt oder erreichte Schutzgrenze ergeben `partial`. Fehlen Pflichtmerkmale einer Seite, meldet der Parser einen Strukturbruch (Fehlerkategorie „Quelle geändert“) statt eines stillen Teilresultats.
- **Seitenweise Persistenz:** Jede geladene Seite wird sofort gespeichert und erweitert die Ergebnismenge; Abbruch behält gespeicherte Seiten.
- **Profilabruf:** nur lokal bekannte Anzeigen auf erlaubten Hosts und Pfaden, keine frei eingegebene URL; HTML-ID wird gegen die erwartete ID geprüft; Medienreferenzen in Quellreihenfolge. Selektoren nur mit neuer Evidenz aus lokalen HARs und synthetischen Regressionen ändern.
- **Medienarchiv:** Bilder unter `ladies_data/media/images/`, SHA-256-dedupliziert; Format, Maße und Pixelbudget vor voller Dekodierung prüfen. Archivierung ist ein eigener Vorgang nach dem Snapshot. Aufräumen löscht Dateien und Archivreferenzen transaktional.
- **Medienabruf:** bekannte HTTPS-Hosts, keine Redirects; Bilder ≤ 12 MiB, Videos ≤ 48 MiB, ≤ 24 Mio. Pixel, 15 s je Request.
- **Bilder:** Coil 3 lädt lokale Archivdateien zuerst, sonst über `RustImageNetworkClient → CoreStore → Rust`.
- **Videos:** `GalleryVideo` lädt über Rust in eine validierte lokale Datei im App-Cache; libmpv erhält nur diesen Pfad mit `protocol_whitelist=file`, keine Konfiguration, Skripte oder externen Referenzen.

## §5 Oberfläche und Datenfluss

- Je Bereich ein ViewModel; gemeinsamer Zustand (aktuelle Ergebnismenge, Bewertungen, Sichtbarkeit) im Repository über `CoreStore`. Swipe, Raster und Karte lesen dieselbe Ergebnismenge.
- Ablauf einer Aktion: `viewModelScope.launch { core.write(); reload() }`. Der Zustand wird nach jedem Schreiben aus Rust neu gelesen, nie lokal fortgeschrieben.
- Lange Quellläufe (Suche, Statusprüfung) sind über `Job.cancel()` und `RequestControl` abbrechbar; Navigation oder `ON_STOP` brechen sichtbare Läufe ab.
- Notizen speichern entprellt (Richtwert 800 ms); die letzte Eingabe gewinnt, keine Konfliktdialoge.
- Layout, Navigation und Öffnen erzeugen weder Schreibvorgänge noch Quittierungen.

## §6 Schreibmodell

- **Rust serialisiert alle Schreibvorgänge** über eine Verbindung unter einer Sperre; jeder Schreibvorgang ist eine Transaktion. Bestätigte Commits bleiben bestehen.
- FFI-Schreibfunktionen erwarten keine bisherigen Fachwerte. **Erwartungsprüfungen** gibt es nur bei Swipe-Rückgängig (vorherige Bewertung) und beim Zusammenführen bzw. dessen Undo (Owner, unveränderte Zielperson).
- Gespeicherte Suchen: Rust schreibt Mitgliedschaft und Neuigkeiten nur aus einem vollständigen, radiusbestätigten Lauf und nur, wenn die Definition beim Commit in derselben Transaktion noch unverändert existiert. Quittierung setzt einen Zeitpunkt je Suche bzw. für die Favoriten.
- Statuswechsel nur aus bestätigten Beobachtungen ([PRODUCT §6](PRODUCT.md#6-gespeichert-und-neuigkeiten)); Statusprüfungen schreiben keine Inhalte oder Medien.
- Fehler: Ein fehlgeschlagener Schreibvorgang ändert nichts; ein Lesefehler danach wiederholt den Schreibvorgang nicht. Fehler werden als Kategorien (offline, Zeitüberschreitung, Quelle geändert, Speicher, unbekannt) mit Details an Kotlin geliefert.

## §7 Hintergrundarbeit

- Tägliche Prüfung als WorkManager-`PeriodicWorkRequest` mit Constraints unbegrenztes Netz und Akku nicht niedrig.
- Der Worker nutzt dieselben Rust-Pfade wie die manuelle Ausführung gespeicherter Suchen und Statusprüfung, quittiert nichts und läuft unter denselben Netzwerk- und Schreibgrenzen.
- Benachrichtigungen erfordern `POST_NOTIFICATIONS`; die Abfrage erfolgt beim Einschalten. Benachrichtigungen enthalten nur Anzahl bzw. Profilnamen und öffnen die App per explizitem Intent.

## §8 Diagnose

- Rust-Tracing je `LadiesCore` und Android-Logs in `filesDir/diagnostics/ladies-debug.log` (Rotation ca. 1,5 MB); INFO mit Gesamtdauern, DEBUG mit Teilphasen; Fehler mit kontrollierten Kategorien statt externer Freitexte.
- HTTP-Aufzeichnung in `filesDir/diagnostics/ladies-http.jsonl` nur in vorhandenen Rust-HTTP-Pfaden, ohne zusätzliche Requests: Textbody ≤ 2 MiB, Sitzung ≤ 25 MiB, bei Limit oder Schreibfehler Stopp; Neustart deaktiviert, Löschen entfernt.
- HAR 1.2 mit realen Zeiten; Cookies, Auth-/Token-Header, sensitive Parameter und URL-Credentials maskiert. Export per SAF; FileProvider nur für unveränderliche Cache-Snapshots. Analyse: [README](../README.md#lokale-diagnose).

## §9 Karte, Standort und Android-Grenzen

- **Karte:** MapLibre mit Stil `https://tiles.openfreemap.org/styles/liberty`; native View-Lebenszyklus genau einmal gebunden. Kamera und Auswahl bleiben innerhalb einer Ergebnismenge erhalten.
- **Ortsgruppen:** Rust liefert für die aktuelle Ergebnismenge Gruppen (belegter Ort/PLZ-Bereich, Anzahl, Koordinate, optional Luftlinie zu einem übergebenen Standort), sortiert nach Entfernung, ohne Standort nach Anzahl.
- **Profilorte:** `listing_locations` mit Evidenzschlüssel, Koordinate, Genauigkeit und Herkunft; Aufbereitung offline aus GeoNames Deutschland ([Quelle](https://github.com/symerio/postal-codes-data/blob/3a94317a6192e7e576c078538dfe665048d42edf/data/geonames/DE.txt), `rust/ladies-core/data/de-postal.tsv`): zuerst PLZ-Bereich, dann eindeutiger Stadtbereich. Keine externen Geocoder, keine versteckten Adressen.
- **Gerätestandort:** einmalig im Vordergrund über `LocationManager`, ungefähr (`ACCESS_COARSE_LOCATION`), nach Berechtigungsabfrage. Er wird nur als Funktionsargument an Rust übergeben, nie gespeichert, protokolliert oder gesendet ([D-09](DECISIONS.md)).
- **Private Daten:** DB, Medien, Diagnose und Player-Dateien im App-Sandbox-Bereich. `allowBackup="false"` und Ausschluss aller Domains aus Cloud-Backup und Gerätetransfer ([D-01](DECISIONS.md)).
- **Manifest:** höchstens `ACCESS_COARSE_LOCATION`; kein `ACCESS_FINE_LOCATION`, kein `ACCESS_BACKGROUND_LOCATION`. Externe Aktionen nur über explizite Intents.

## §10 Automatisierte Architekturverträge

`tools/check_architecture.py` mit Regressionstests sichert nur diese harten Grenzen; APK-Regeln gelten für das tatsächlich gebaute ARM64-Debug-APK ([README](../README.md#prüfung--ci)).

| Regel | Prüfbarer Vertrag |
| --- | --- |
| ARC-01 | Quellen-HTTP nur im Rust-Core; genau ein Coil-Netzwerkadapter über `CoreStore`; MapLibre und explizite Intents zulässig. |
| ARC-02 | Keine SQLite-/Room-/SQL-APIs oder entsprechenden Abhängigkeiten im Android-Produktionscode. |
| ARC-04 | Generierte UniFFI-Quellen und native Binaries nicht eingecheckt; ARM64-Engine/JNA im Debug-APK enthalten. |
| ARC-07 | `GalleryVideo` übergibt libmpv nur lokale Dateien (`protocol_whitelist=file`), ohne Konfiguration, Skripte oder externe Referenzen. |
| ARC-08 | Keine privaten DB-/Archiv-/Exportpfade eingecheckt. APK: Backup aus, Backup-/Transferausschluss gesetzt, höchstens `ACCESS_COARSE_LOCATION`, kein Hintergrundstandort. |

Die Prüfungen sind konservative Regressionen, keine vollständige Typ-/Datenflussanalyse und keine Aussage über SDK-Laufzeitverhalten. Fachverträge sichern Rust- und JVM-Tests nach [AGENTS §5](../AGENTS.md#5-bereinigung-und-schreibregeln).
