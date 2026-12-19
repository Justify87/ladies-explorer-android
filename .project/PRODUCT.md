# Produkt und Funktionen

Fachlicher Soll-Vertrag der eigenständigen lokalen Android-App: Produktziel, Funktionen und Produktgrenzen.

**Index:** §1 Produktziel und Grenzen | §2 Suche und Filter | §3 Entdecken und Entscheidungen | §4 Profile, Medien und Kontakte | §5 Personen, Identität und Historie | §6 Gespeicherte Personen | §7 Gespeicherte Suchen | §8 Karte | §9 Einstellungen und lokale Diagnose | §10 Weitere Produktgrenzen | §11 Bestehende Regressionsreferenzen

## §1 Produktziel und Grenzen

**Zweck:** Auf einem Gerät Profile, Suchergebnisse, Personen, Medien, persönliche Entscheidungen und Historie verwalten.

**Nicht Bestandteil:**
- Separates Backend oder Synchronisierungsdienst; integrierter Messenger oder automatische Nachrichten/Anrufe.
- KI-Bildanalyse, automatische OCR-/KI-Preiserfassung oder erfundene Daten.

**Verbindliche Nutzerentscheidung vom 20.11.2026:** Die frühere Web-App ist obsolet.

- Keine Datenübernahme aus der Web-App und keine nutzerseitige Datenmigration – unabhängig von Format oder Verfahren (SQL, ZIP, Dateien, Gerätewechsel, Backup/Restore).
- Keinen Nutzerimport, keine Ersatzmigration und kein Backup-/Restore-Verfahren zur Datenmigration vorhalten oder entwickeln.
- Daten entstehen nativ in der Android-App. Interne, integritätserhaltende Schemaentwicklung derselben Android-Datenbank ist **keine** Nutzerdatenmigration. Diagnoseexporte sind kein Datenübernahmeverfahren.

## §2 Suche und Filter

### Parameter und Top 5

- Suchparameter: Ort, Rubrik, Radius 5/10/20/30/50/70/100 km, Alters-/Größenbereich, Treffpunkt, Kategorien, Merkmale, Services; Werte gemäß belegtem Quellkatalog. Kein nutzerseitiges Seitenlimit.
- Alle/Jetzt/Heute werden kanonisch abgebildet. Nur die Schnellwahl im Entdecken-Header führt in allen drei Modi unmittelbar eine Suche aus. Bei aktivem Run verwendet sie dessen ausgeführte Query; ohne aktiven Run den aktuellen Entwurf.
- Top 5: tatsächlich abgeschlossene Suchläufe zählen, pro Lauf dedupliziert und stabil sortiert; Rubrik zählt mit. Vorschau und bloße Auswahl zählen nicht, definierte Standardwerte ausgenommen.

### Aktive Suche, Vorschau und Vollständigkeit

- Aktiven Suchlauf und Filterentwurf trennen. Der Filtertext schränkt ausschließlich die sichtbaren Filterelemente ein; Gruppenbezeichnungen öffnen passende Gruppen, Wertbezeichnungen zeigen nur passende Optionen. Ausgeblendete Auswahlen bleiben unverändert; der Filtertext führt weder eine Suche aus noch ändert er gespeicherte Definitionen.
- Vorschau ist abbrechbar und leichtgewichtig, lädt nur Seite 1 (mit geprüftem API-Fallback) und speichert weder Suchläufe noch Inserate, Beobachtungen oder Medien.
- Reguläre Suche und gespeicherte Suchläufe laden alle nachweislich verfügbaren Quellseiten innerhalb des gewählten Radius. Widersprüchliche, fehlende oder unvollständige Pagination, fehlender Fortschritt und erreichte interne Schutzgrenzen bleiben als Teilresultat erkennbar.
- „Aktuelle Suche als Standard speichern“ speichert ausschließlich den explizit gerenderten gültigen Entwurf einschließlich lokaler Filter dauerhaft. App-Start und Reset verwenden den letzten erfolgreich gespeicherten Standard; ohne Standard gelten die bisherigen Ausgangswerte. Keine automatische Suche, keine Änderung einer gespeicherten Suchdefinition, Mitgliedschaft oder Quittierung. Fehler beim Speichern lassen den bisherigen Standard erhalten.
- Quellzahl und lokal sichtbare Treffer unterscheiden. Der Suchbutton kennzeichnet die aktuelle Quellvorschau, alternativ den zuletzt lokal sichtbaren Count nur bei übereinstimmendem Entwurf oder den unbekannten Wert. Ein abweichender letzter Lauf bleibt separat zugänglich. Vorschau-Count nur bei bestätigtem Radius und belastbarer Quellzahl (mindestens die Zahl erkannter Karten) zeigen; andernfalls **unbekannt**, nicht null – auch bei unbestätigtem 404.
- Erfolgreiche Suche öffnet Entdecken. Fehler oder Abbruch erhalten den letzten aktiven Lauf.
- Radius niemals automatisch aufweiten; unbekannte Quellstruktur ist kein Nulltreffer.
- Explizite Radiusabweichung auf Seite 1 ist ein Fehler. Tritt sie später auf, können bestätigte Karten als Teilresultat bleiben.
- Fehlende Radiusbestätigung ist ebenfalls ein Teilresultat. Teilresultate sind keine bestätigte Entfernung oder vollständige Ergebnismenge.
- Erster HTTP-404-Sonderfall ist leer, aber nicht radiusbestätigt; kein bestätigter Nulltreffer für Deltas.
- Reguläre Teilresultate dürfen gespeichert werden; Abbruch und Fehler ohne gültiges Teilresultat sind **kein** Sucherfolg.

### Lokale Filter

- Unterstützt: nur Fotos/Video, Likes/Dislikes ausblenden sowie ALL/AI/NATURAL **nur** auf vorhandenen Markern. AI bedeutet „KI-markiert“, die bestehende Definition NATURAL bedeutet „Ohne KI-Markierung“, nicht nachgewiesene Natürlichkeit. Ohne Marker bleibt die tatsächliche Bildherkunft unbekannt; gespeicherte Definitionen und Sichtbarkeitsregeln bleiben unverändert.
- STUDIO/FACEAPP/Business sind ohne belastbare Daten nicht unterstützt; keine URL-Heuristik.
- Normale und gespeicherte Suchdefinitionen verwenden dieselben lokalen Sichtbarkeitsregeln. Unter Einstellungen → Suche liegen zwei zusätzliche, unabhängig persistierte globale Ausblendungen für Likes und Dislikes. Sie wirken als logisches ODER mit den jeweiligen Ausblendungen des ausgeführten Entdecken-Runs auf Swipe, Grid und Karte, ohne Quelllauf; beide aktiv lassen nur unbewertete Treffer zu. Ausschalten hebt keine lokale Ausblendung auf. Standard beider globaler Optionen ist aus, damit vorhandene Suchstandards und Definitionen unverändert wirken. Der neutrale lokale Startbestand bleibt unbewertet. Gespeicherte Personen, Favoriten, gespeicherte Suchdefinitionen und deren eigenständige Ergebnis-/Delta-Verträge bleiben unverändert.
- Replay-Likes ist eine zusätzliche Swipe-Traversierungsregel und kann keinen aus der Mitgliedschaft ausgeblendeten Treffer zurückholen. Undo, Reset und Replay ändern die globale Einstellung nicht.

## §3 Entdecken und Entscheidungen

- Swipe, Grid und Karte sind drei Ansichten **derselben ausgeführten Ergebnismenge** mit gemeinsamen Filtern, Listing-/Personenidentitäten, Präferenzen und Favoriten. Den neutralen, sichtbar lokalen Startbestand nicht mit einem aktiven Lauf vermischen; auch er besitzt eine gemeinsame Mitgliedschaft unabhängig vom Swipe-Fortschritt.
- Eindeutige Inserate und stabile Reihenfolge; Moduswechsel startet keine neue Suche und erhält die gültige Position.
- Like/Dislike und Favorit sind unabhängig. Der Swipe-Hero bietet die unabhängige Favoritenaktion, die Präferenz über Rail oder Geste; erst die bestätigte Entscheidung erlaubt Weitergehen. Sichtbare Anordnung und Medienpräsentation bestimmt [DESIGN](../DESIGN.md#5-profile-und-medien).
- Später bleibt sessionlokal.
- Undo stellt den vorherigen **vollständigen** Präferenzzustand und den gültigen Deckschritt wieder her; Präsentationswiederherstellung siehe [DESIGN](../DESIGN.md#gesten-und-präsentation).
- Reset/Replay starten Traversierung neu, ohne persistierte Entscheidungen zu löschen.
- Standalone-Präferenz, Neutral-Rücksetzung und Favorit erzeugen keine Deck-Visits.
- Grid erlaubt Like/Dislike ohne Profilöffnung durch horizontale Geste und zugängliche nicht-gestische Aktionen einschließlich Neutral-Rücksetzung. Die bestätigte Präferenz wird gemeinsam projiziert; kein exklusives Grid-Ausblenden. Der letzte gültige Grid-Commit ist innerhalb des aktuellen Grid-Kontexts per erwartungsgeprüftem Undo rückgängig zu machen, ohne Deck-Visit. Bei Writefehler bleibt der fachliche Zustand unverändert; bei Readfehler gilt der bestehende Recovery-Vertrag.
- Technische Kontext- und Commit-Sicherheit: [ARCHITECTURE](ARCHITECTURE.md#7-operations--und-konsistenzmodell).

## §4 Profile, Medien und Kontakte

- Swipe und Standalone zeigen den gemeinsamen Profilumfang: Identität, Name/Alter/Ort, belegte Verfügbarkeit/Status, Öffnungszeiten, Merkmale, Beschreibung, Dienste, belegte Filterübereinstimmung (Ja/Nein/Unbekannt), Präferenz/Favorit, Medien, Kontakte, Analyse, Notizen, Verlauf, Snapshotvergleich und verknüpfte Anzeigen.
- Alle tatsächlich vorhandenen Informationen bleiben erreichbar; fehlende optionale Angaben nicht erfinden oder als leere Erklärung wiederholen. Quellgruppen und ihre Werte bleiben zusammen.
- Der gemeinsame Profilabschnitt zur Filterübereinstimmung verwendet ausschließlich den beim Öffnen gültigen ausgeführten Run oder den zugehörigen gültigen gespeicherten Ergebnisbestand, niemals den Entwurf oder einen zufällig anderen Run. Ohne gültige Mitgliedschaft und Owner-/Snapshot-Zuordnung keine Match-Anzeige. Belegte passende, nicht passende und unbekannte Werte bleiben unterscheidbar; Alternativen derselben Filtergruppe bilden ein Kriterium, unbekannte Evidenz zählt nicht als Treffer. Eingeschränkte Alters-/Größenbereiche und wirksame lokale Sichtbarkeitsregeln zählen wie die ausgewählten Quellfilter. Der Suchumkreis ist keine belegte Einzelentfernung; ohne solche Evidenz bleibt die Entfernung unbekannt. Kein künstlicher Score.
- Galerie in Quellreihenfolge. Lokale archivierte Medien zuerst, dann Remote-Fallback; bei Fehler Platzhalter.
- Reine Anzeige verändert weder Archiv noch Datenbestand. Eingebettete Videos und Darstellungsmodi nach [DESIGN](../DESIGN.md#5-profile-und-medien).
- Verknüpfte Anzeigen verwenden externe Original-URLs. Telefon und WhatsApp sind unmittelbar nach der Galerie nur bei gültiger, dem sichtbaren Profil zugeordneter Telefonnummer zugänglich. Telefon, WhatsApp und Originalprofil nur durch ausdrückliche Nutzerhandlung; keine automatischen Aktionen.
- Der Detailort stammt aus Stadt und gegebenenfalls PLZ des aktiven Listing-Snapshots. Versteckte Orts-Rohwerte bleiben technische Evidenz, keine zusätzliche sichtbare Ortsangabe. Fehlende Angaben nicht durch andere Personen, Inserate oder unbelegte Ortswerte ersetzen.
- Neu/bekannt, Video und Aktivität nur anhand von Evidenz. Vergleich ausdrücklich auslösen; keine künstlichen Scores oder Datenfelder für Mockups.

## §5 Personen, Identität und Historie

- Eine Person kann mehrere Quellprofile und Inserate besitzen. Präferenz, Favorit und Notiz gehören der **Person**; Quellenbeobachtungen und Nutzerzustand bleiben getrennt.
- Historie zeigt reale Übergänge; identische Inhalte erzeugen keine künstlichen Änderungen.
- Identitätskandidaten basieren auf vorhandener Evidenz. Kein automatisches Zusammenführen, kein freier manueller Merge/Split.
- Explizite Merge-Bestätigung in **beiden** Profilkontexten zeigt die Konsequenzen.

**Merge blockieren:**
- Fehlende Evidenz oder manuell getrennte Inserate.
- Widersprüchliche explizite LIKE-/DISLIKE- oder Wiederholungsinteresse-Entscheidungen: vor einem neuen Merge-Versuch ausdrücklich auflösen.
- Ungespeicherte Notizen betroffener Personen.

**Nach bestätigtem Merge:**
- Daten und historische Zuordnungen erhalten. Aktuelles Listing möglichst halten, andernfalls in gültigen Kontext mit Hinweis wechseln; kein Undo-Step.
- Personennotiz bleibt getrennt von Begegnungsnotiz. Notizkonflikte ausdrücklich lösen; keine stillen Überschreibungen oder Umdeutung von Entwürfen.

## §6 Gespeicherte Personen

- Favoriten/Likes/Dislikes mit korrekter Personenzuordnung, Counts und Datum-/Namenssortierung.
- Watchlist „Neu & geändert“: 36 h, zuerst drei Einträge, ausklappbar und ohne Duplikate.
- Explizite Einzel-/Batchstatusprüfung zeigt Fortschritt, Abbruch und Teilfehler; sie ist nur bei **weiterhin gültiger gespeicherter LADIES-Mitgliedschaft** zulässig.

| Quellenbeobachtung | Fachlicher Status / Wirkung |
| --- | --- |
| Gültige Suchkarte | Bestätigt `ACTIVE` |
| Erkannte 200-Detailseite mit erwarteter ID | Bestätigt `ACTIVE` |
| Direkte 404/410-Antwort auf demselben Profilpfad | Bestätigt `UNAVAILABLE` |
| Unterstützte Detailseite ohne ID | Kann Inhalte liefern, Status bleibt `UNKNOWN`; explizite Prüfung zählt als Fehler |
| Falsche ID/Pfad, Prüfseite, Timeout oder Transportfehler | **Kein** Beweis für Inaktivität und kein bestätigter `UNAVAILABLE`-Wechsel |

- Nur bestätigte Quellenbeobachtungen ändern Status; Statuszeit ist die letzte bestätigte Quellenbeobachtung. Profil und gespeicherte Personen zeigen nicht belegte Statuswerte (auch historische INACTIVE/REMOVED) als unbekannt statt als bestätigte Nichtverfügbarkeit.
- Status-only ändert weder Inhalts-/Personenreihenfolge noch archivierte Medien.
- Abbruch erhält bereits bestätigte Teilresultate.

## §7 Gespeicherte Suchen

### Definition und Bearbeitung

- Definitionen erstellen, bearbeiten, laden, ausführen, umbenennen und löschen; gemeinsamer Filter/Editor.
- Unterstützte lokale Filter bleiben bei Änderung **nur** der Quellenparameter sichtbar und unverändert, sofern nicht ausdrücklich bearbeitet.
- Umbenennen erhält Ergebnisbasis und Historie; inhaltliche Änderung setzt die Basis zurück.
- Nicht unterstützte Definitionen sichtbar kennzeichnen. Ausführung und inhaltliche Bearbeitung sind gesperrt, Definition niemals stillschweigend ändern.
- Vorhandene Ergebnisse öffnen, umbenennen, löschen und ausdrücklich quittieren bleiben möglich.

### Ergebnisbasis und Mitgliedschaft

- Der erste **vollständige, radiusbestätigte** Lauf bildet die Basis ohne künstliche Neu-Treffer.
- Nur spätere vollständige bestätigte Läufe verändern die Mitgliedschaft. Teilresultate und unbestätigte 404 dürfen keine falschen Entfernungen auslösen.
- Ergebnisse nach stabiler Inserat-ID, offline und paginiert; kein 1.000-Treffer-Limit.

### Neuigkeiten, Revision und Fehler

- Neuigkeiten werden **nur durch ausdrückliche Quittierung** als gelesen markiert; Öffnen, Reload, Pagination, Rückkehr oder andere Mutationen quittieren nichts.
- Keine veralteten Deltas, Fehlermeldungen oder Aktionen gegen eine inzwischen geänderte Definition.
- Version, Definitionsbytes, Commit-, Fehler- und Ack-Grenzen: [ARCHITECTURE](ARCHITECTURE.md#gespeicherte-suchen).

## §8 Karte

- Kartenmarker ausschließlich für geografisch zuordenbare Listings der gemeinsamen Entdecken-Mitgliedschaft; kein separater DB-weiter Bestand oder Karten-Favoritenfilter. Öffnen eines Kartenprofils oder einer Grid-Kachel startet das exakt ausgewählte Listing im regulären Swipe-Deck; Android-Back erhält den Ursprung einschließlich gültigem Scrollanker bzw. Kamera und Auswahl. Standalone-Profile außerhalb Entdecken bleiben unverändert.
- Standortinformationen bei regulärer Suche und Profilbeobachtung lokal aufbereiten und mit dem belegten Ort des Listings dauerhaft speichern. Bestehende Daten automatisch bedarfsgesteuert nachpflegen, auch außerhalb der Kartenoberfläche; kein manueller Auflösungsschritt.
- Bestverfügbare belegte Genauigkeit verwenden: konkrete Position nur mit zulässiger, ausdrücklicher Quellenbasis; derzeit ausschließlich ungefähre deutsche PLZ-/Ortsbereiche oder Stadtbereiche. Keine versteckten Adressen, kein GPS/Gerätestandort, keine Ersatzkoordinaten. Keine Profilinformationen an externe Geocoder.
- Nur verlässlich zuordenbare Orte kartieren; widersprüchliche oder mehrdeutige Ortsbelege nicht als genaue Lage darstellen. Vorhandene gültige Koordinaten und Herkunft erhalten. Nicht zuordenbare Profile bleiben ohne Marker; gleich positionierte Profile lassen sich gemeinsam auswählen.
- Automatische Aufbereitung begrenzt, abbrechbar und ohne Netzwerkzugriff; bereits vorbereitete Ortslagen ohne Abwarten der restlichen Aufbereitung anzeigen. Ausgeführter Run, lokale Standort-/Datenänderungen, Präferenzen, Undo und globale Ausblendungen aktualisieren dieselbe Kartenmitgliedschaft ohne manuellen Reload oder Quelllauf. Bei Kartenstil-/Kachelfehler bleiben die lokal kartierten Profile zugänglich; Kartenkacheln sind cacheabhängig.
- Cluster zeigen die exakte Anzahl geografisch zugeordneter Listings; Hineinzoomen löst räumlich trennbare Gruppen in kleinere Cluster und einzelne Marker auf. Exakt gleich positionierte Listings bleiben als gezählte Gruppe erkennbar und über eine gemeinsame Auswahl erreichbar; keine künstlich versetzten Koordinaten.
- Marker sind keine Treffpunkte/Navigationsziele. Ausgeschlossen: manuelle Marker, Routing, Treffpunkte und Offline-Kachelpakete.

## §9 Einstellungen und lokale Diagnose

- Einstellungen: Suche (globale Ergebnissichtbarkeit), Entdecken (Replay-Likes) und Diagnose und Fehlerbehebung (DB-/Core-Status, Logging, HTTP-Aufzeichnung, Status-/Exportfunktionen) als eigenständige Untermenüs. Keine Telemetrie.
- INFO und optional DEBUG, **kein TRACE**. Reale Operations-/Netzwerk-/Verarbeitungszeiten, sichtbare Fehler und TXT-Export.
- HTTP-Aufzeichnung ausschließlich bewusst: **Aus** (Standard nach jedem Neustart), Metadaten oder zusätzlich geeignete Textantworten.
- Eine begrenzte Sitzung bleibt erhalten; Löschen entfernt sie und schaltet Aufnahme aus. HAR 1.2 ist speicher-/teilbar mit realen Werten und erkennbaren Auslassungen/Fehlern, ohne erfundene Einzelzeiten.
- Keine Medienbodies, zusätzlichen Requests, Replay, Mitschnitt fremder Apps, Proxy oder MapLibre-Kacheln.
- Vertrauliche Header und Parameter maskieren. Übrige Inhalte können personenbezogen sein: nur bewusster Export, keine automatische Weitergabe.
- Technische Grenzen: [ARCHITECTURE](ARCHITECTURE.md#8-diagnoseinfrastruktur).

## §10 Weitere Produktgrenzen

### Persönliche Begegnungen und Preise

- Begegnungen gehören einer Person; ein optionales Inserat muss ihr zugeordnet sein. Zeitpunkt, optionale Dauer, Grund-/Gesamtpreis, Gesamt-/Sympathiebewertung (1–5), Begegnungsnotiz und einfache persönliche Leistungszeilen können bewusst erfasst, korrigiert und gelöscht werden. Personennotiz, Präferenz, Favorit, Quellinformationen und Begegnungsdaten bleiben unabhängig.
- Angebotspreise werden ausschließlich manuell als datierte Preislisten in EUR erfasst. Eine neue Liste erhält die frühere Liste; Korrekturen und bestätigtes Löschen sind möglich. Die neueste erfasste Liste ist kein Nachweis aktueller Gültigkeit. Tatsächlich bezahlte Beträge werden ausschließlich aus Begegnungen abgeleitet und getrennt bezeichnet.
- Fehlende Angaben bleiben unbekannt und werden im Profil ohne pauschale Leertexte weggelassen; keine erfundenen Beträge, Bewertungen oder automatische Übernahme zwischen Begegnung, Preisliste und Quelle. Keine Pflicht, alle vorhandenen Schemafelder zu verwenden.
- Begegnungen und Preislisten sind im gemeinsamen Profil bedarfsorientiert zugänglich; keine zusätzliche Root-Navigation oder zweite Profilimplementierung. Alle persönlichen Daten bleiben lokal, ohne neuen Netzwerkzugriff.

### Nicht vorgesehene Erweiterungen

Globale Statistik, globaler Verlauf, eigenständiger Medienbrowser und weitere Karten-/Geocoding-Funktionen sind nicht Teil des bestätigten Umfangs. Bestehende Medienarchivierung und Quellhistorie bleiben unverändert; Kartenfunktionen gemäß dem Abschnitt [Karte](#8-karte). Neue Erweiterungen erst bei konkretem Bedarf und ausdrücklichem Auftrag; keine Legacy-Parität um ihrer selbst willen.

## §11 Bestehende Regressionsreferenzen

P-/X-IDs bleiben für laufende Arbeiten auffindbar, keine neue Nummerierungspflicht. Maßgeblich sind aktuelle Abschnitte statt historische Legacy-Pfade. [Historische Matrix](https://github.com/Justify87/ladies-explorer-android/blob/5ee73da667ccbc11e0b8e26d97566f155d447b5e/docs/M05-PARITY.md).

| IDs | Zuständiger Vertrag |
| --- | --- |
| P01 P02 P03 P07 P15 P19 P21 P24 P27 P28 P34 P40 P46 P47 P48 P50 | [DESIGN](../DESIGN.md): Shell, Navigation, Profile, Grid, Gesten, Accessibility |
| P05 P06 P08 P09 P10 P11 P12 P13 P14 | [Suche und Filter](#2-suche-und-filter) |
| P20 P22 P25 P26 P49 | [Entdecken und Entscheidungen](#3-entdecken-und-entscheidungen); P49 auch DESIGN |
| P16 P17 P18 P29 P32 P45 | [Profile, Medien und Kontakte](#4-profile-medien-und-kontakte); Identität/Historie unten |
| P30 P31 | [Personen, Identität und Historie](#5-personen-identität-und-historie) |
| P33 P35 P36 | [Gespeicherte Personen](#6-gespeicherte-personen) |
| P37 P38 P39 | [Gespeicherte Suchen](#7-gespeicherte-suchen) |
| P04 | [Karte](#8-karte) |
| P23 P42 P43 P44 P51 | [ARCHITECTURE](ARCHITECTURE.md): Prefetch, Netzwerk, Medien, ARC, Operationsmodell |
| P41 | [Prüfung/CI](../README.md#prüfung--ci), [Geräte-Merge-Regel](WORKFLOWS.md#1-pr--und-branch-lebenszyklus) |
| X01 X04 | [Produktziel und Grenzen](#1-produktziel-und-grenzen) |
| X02 X03 X06 X07 X08 | [Weitere Produktgrenzen](#10-weitere-produktgrenzen), [Produktziel und Grenzen](#1-produktziel-und-grenzen); keine Nutzerdatenmigration |
| X05 | [Personen, Identität und Historie](#5-personen-identität-und-historie) |
| X09 | [Profile, Medien und Kontakte](#4-profile-medien-und-kontakte) |
| X10 | [Suche und Filter](#2-suche-und-filter) |
| X11 | [DESIGN](../DESIGN.md) |
