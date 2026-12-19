# Produkt und Funktionen

Fachlicher Soll-Vertrag der eigenständigen lokalen Android-App: Nutzerziele, Funktionen und harte Grenzen. Technik: [ARCHITECTURE](ARCHITECTURE.md), sichtbares UI: [DESIGN](../DESIGN.md).

**Index:** §1 Produktziel und Grenzen | §2 Suche und „Meine Suchen“ | §3 Entdecken und Bewertung | §4 Profil | §5 Personen und Zusammenführen | §6 Gespeichert und Neuigkeiten | §7 Hintergrundprüfung | §8 Karte | §9 Einstellungen und Diagnose | §10 Weitere Produktgrenzen

## §1 Produktziel und Grenzen

**Ziel:** Passende Profile schnell finden, zuverlässig bewerten und im Blick behalten – auf einem Gerät, flüssig und ohne Umwege.

**Harte Grenzen:**
- Alle Daten bleiben lokal auf dem Gerät. Kein Backend, keine Synchronisierung, keine Telemetrie.
- Kein Backup, kein Import, kein Export von Nutzerdaten und kein Gerätetransfer ([D-01](DECISIONS.md)). Interne Schemaentwicklung derselben Datenbank ist keine Datenübernahme; Diagnoseexporte (§9) sind kein Datenübernahmeverfahren.
- Keine erfundenen Daten: Fehlende Angaben bleiben unbekannt, keine künstlichen Scores, Entfernungen, Statuswerte oder Beträge.
- Gerätestandort nur ungefähr, im Vordergrund und nur zur Entfernungsberechnung auf der Karte (§8); nie gespeichert oder weitergegeben.
- Keine automatischen Kontakte: Anrufe, WhatsApp und Originalprofil nur durch ausdrückliche Nutzerhandlung. Kein Messenger, keine KI-Bildanalyse, keine OCR-/KI-Preiserfassung.

## §2 Suche und „Meine Suchen“

- **Parameter:** Ort, Rubrik, Radius 5/10/20/30/50/70/100 km, Alters-/Größenbereich, Treffpunkt, Kategorien, Merkmale, Services; Werte aus dem belegten Quellkatalog. Kein nutzerseitiges Seitenlimit.
- **Ablauf:** Filter einstellen → `Suchen`. Die zuletzt ausgeführten Filter sind beim nächsten Öffnen der Startzustand. Der Suchknopf zeigt keine Trefferzahl; „ca. N“ nur, wenn die Quelle die Zahl exakt belegt.
- Ein Filtertext schränkt nur die sichtbaren Filterelemente ein; er sucht nicht und ändert keine Auswahl.
- **Lokale Filter:** nur mit Fotos/Video; KI-Markierung `Alle` / `KI-markiert` / `Ohne KI-Markierung`. „Ohne KI-Markierung“ heißt nur, dass kein Marker vorliegt, nicht nachgewiesene Natürlichkeit. Keine Filter ohne belastbare Daten (z. B. Studio, FaceApp, Business), keine URL-Heuristik.
- **Ergebnisse:** Entdecken öffnet nach Seite 1; weitere Quellseiten laden im Hintergrund mit Fortschritt „Seite x von y“, ohne die Reihenfolge bereits gezeigter Karten zu ändern. Abbruch behält geladene Seiten als erkennbares Teilresultat.
- **Vollständigkeit:** Radius nie automatisch aufweiten. Fehlende Radiusbestätigung, widersprüchliche Pagination oder ausbleibender Fortschritt ergeben ein erkennbares Teilresultat. Unbekannte Quellstruktur ist kein Nulltreffer, sondern der Hinweis „Die Quelle hat sich geändert“. Fehler oder Abbruch ohne Teilresultat sind kein Sucherfolg und erhalten die bisherige Ergebnismenge.
- **Meine Suchen:** eine Liste gespeicherter Suchen: speichern, umbenennen, bearbeiten, löschen, mit einem Tipp ausführen. Umbenennen erhält Ergebnisbasis und Neuigkeiten; inhaltliche Änderung setzt die Basis zurück. Nicht mehr unterstützte Definitionen werden gekennzeichnet, nicht ausgeführt und nie stillschweigend geändert.
- **Ergebnisbasis:** Der erste vollständige, radiusbestätigte Lauf bildet die Basis ohne künstliche Neu-Treffer. Nur spätere vollständige bestätigte Läufe ändern die Mitgliedschaft; Teilresultate lösen keine Entfernungen aus. Ergebnisse offline und paginiert, ohne festes Trefferlimit.

## §3 Entdecken und Bewertung

- Swipe, Raster und Karte sind drei Ansichten **derselben** Ergebnismenge mit gemeinsamer Sichtbarkeit und Bewertung. Moduswechsel sucht nicht neu und erhält die Position. Ohne ausgeführte Suche zeigt Entdecken einen erkennbar lokalen Startbestand.
- Schnellwahl `Alle` / `Jetzt` / `Heute` im Entdecken-Kopf führt unmittelbar eine Suche mit den aktuellen Filtern aus.
- **Bewertung:** genau ein Wert je Person: unbewertet, `Nein`, `Gefällt` oder `Favorit`. Favorit ist die Stufe über Gefällt: eine Person oder Anzeige, die besonders zusagt.
- Swipe links = `Nein`, rechts = `Gefällt`, Favorit per eigener Aktion; Raster bietet dieselben Aktionen ohne Profilöffnung.
- **Überspringen** bewertet nicht: Das Profil bleibt unbewertet und erscheint bei der nächsten Suche wieder.
- Rückgängig stellt die letzte Swipe-Entscheidung einschließlich vorheriger Bewertung und Deckposition wieder her. „Bewertung zurücknehmen“ (zurück auf unbewertet) im Profil.
- **Sichtbarkeit:** genau eine Auswahl im Entdecken-Kopf: `Unbewertete` · `Gefällt/Favorit` · `Alle`. Sie wird gespeichert und gilt für Swipe, Raster und Karte. `Nein`-Profile sind im Entdecken immer ausgeblendet.

## §4 Profil

- Ein gemeinsames Profil für Entdecken und alle anderen Einstiege: Hero mit Galerie, darunter vier Blöcke:
  1. **Über das Profil:** Name, Alter, Ort, belegte Verfügbarkeit/Status, Öffnungszeiten, Merkmale, Beschreibung, Dienste, Kontakte, verknüpfte Anzeigen.
  2. **Meine Notiz und Begegnungen** (§10).
  3. **Preise** (§10).
  4. **Verlauf:** Zeitleiste „Was hat sich geändert“ aus realen Übergängen.
- Vorhandene Angaben bleiben erreichbar, fehlende werden weggelassen statt als Leertext wiederholt. Quellgruppen bleiben mit ihren Werten zusammen.
- Notizen speichern automatisch; die letzte Eingabe gewinnt.
- Galerie in Quellreihenfolge; lokal archivierte Medien zuerst, sonst online, bei Fehler Platzhalter mit Wiederholen. Anzeige verändert keine Daten.
- Telefon/WhatsApp nur bei gültiger, dem Profil zugeordneter Nummer. Ort nur aus Stadt/PLZ der aktuellen Anzeige; versteckte Ortsrohwerte sind keine sichtbare Angabe.
- Ein Hinweis „Mögliche gleiche Person“ erscheint nur bei konkreter Evidenz (§5).

## §5 Personen und Zusammenführen

- Eine Person kann mehrere Quellprofile und Anzeigen besitzen. Bewertung und Notiz gehören der **Person**; Quellbeobachtungen bleiben davon getrennt. Historie zeigt nur echte Änderungen.
- Kandidaten für dieselbe Person entstehen nur aus Evidenz (Telefonnummer, Quellprofil-ID, Bildähnlichkeit). Kein automatisches Zusammenführen, kein freies manuelles Trennen.
- Zusammenführen nur nach ausdrücklicher Bestätigung mit sichtbaren Folgen. Bei abweichender Bewertung oder Notiz wählt der Nutzer im Dialog, was bleibt; Notizen lassen sich zusammenfügen.
- Das letzte Zusammenführen lässt sich rückgängig machen, solange die Zielperson danach nicht geändert wurde; sonst erscheint eine klare Meldung.

## §6 Gespeichert und Neuigkeiten

- Listen `Favoriten`, `Gefällt`, `Nein` mit Anzahl, Sortierung nach Datum oder Name; Bewertung direkt änderbar.
- **Neu & geändert** zeigt alles seit der letzten ausdrücklichen Quittierung, bei Erstnutzung die letzten 7 Tage; je gespeicherter Suche und für die Favoriten. Öffnen, Blättern oder Rückkehr quittieren nichts.
- **Statusprüfung** einzeln oder für eine Auswahl mit Fortschritt, Abbruch und Teilfehlern; nur für bewertete Personen. Abbruch behält bestätigte Teilergebnisse.

| Quellbeobachtung | Status |
| --- | --- |
| Gültige Suchkarte oder erkannte Detailseite mit erwarteter ID | `ACTIVE` |
| 404/410 auf demselben Profilpfad | `UNAVAILABLE` |
| Detailseite ohne ID, falsche ID, Prüfseite, Timeout, Transportfehler | unverändert, als unbekannt angezeigt |

- Nur bestätigte Beobachtungen ändern den Status; Statuszeit ist die letzte Bestätigung. Statusprüfung ändert weder Reihenfolge noch Medien.

## §7 Hintergrundprüfung

- Optional, standardmäßig an: einmal täglich, nur bei unbegrenztem Netz und ausreichendem Akku. Führt die gespeicherten Suchen aus und prüft den Status der Favoriten.
- Benachrichtigung „N neue Treffer“ bzw. „Favorit X wieder aktiv“; Tipp öffnet „Meine Suchen“ bzw. das Profil. Die Prüfung quittiert nichts.
- Berechtigung für Benachrichtigungen wird beim Einschalten abgefragt; ohne sie läuft die Prüfung still.

## §8 Karte

- Die Karte zeigt die aktuelle Entdecken-Ergebnismenge als **Ortsgruppen** mit Anzahl. Hineinzoomen trennt Gruppen; gleich liegende Anzeigen bleiben eine gezählte Gruppe, ohne künstlich versetzte Koordinaten.
- Mit Standortfreigabe: eigener Standort, „Auf meinen Standort zentrieren“ und eine aufziehbare Liste „Nächste zuerst“ (Ort, Luftlinie, Anzahl). Ohne Freigabe funktioniert die Karte ohne Entfernungen, Liste nach Anzahl.
- Tipp auf eine Gruppe zeigt deren Profile; Öffnen startet das gewählte Profil im Swipe-Deck, Zurück kehrt zur Karte zurück.
- Profilorte nur aus belegtem PLZ-/Stadtbereich, ausdrücklich ungefähr. Keine versteckten Adressen, keine externen Geocoder, keine Ersatzkoordinaten. Nicht zuordenbare Profile bleiben ohne Gruppe.
- Gruppen und Liste sind Orientierung, keine Treffpunkte: keine Navigation, kein Routing, keine manuellen Marker, keine Offline-Kachelpakete. Bei Kachelfehler bleiben Gruppen und Liste nutzbar.

## §9 Einstellungen und Diagnose

- Eine flache Seite mit den Gruppen `Anzeige` · `Hintergrundprüfung` · `Speicher` · `Über und Lizenzen`.
- **Speicher:** Verbrauch von Datenbank, Bildern und Videos; Aufräumen „Bilder von Nein-Profilen entfernen“ und „Bilder von Anzeigen, die über 90 Tage nicht gesehen wurden, entfernen“ mit Ergebnis „x MB frei“. Favoriten und Gefällt werden nie aufgeräumt.
- **Über und Lizenzen:** Version und Lizenzhinweise aus [NOTICE](../NOTICE).
- **Fehler** erscheinen verständlich (offline, Zeitüberschreitung, Quelle geändert, Speicher, unbekannt) mit aufklappbaren Details.
- **Diagnose** nur im Debug-Build oder nach siebenmaligem Tippen auf die Version: Log INFO, optional DEBUG, kein TRACE, TXT-Export; HTTP-Aufzeichnung `Aus` (Standard nach jedem Neustart), `Metadaten` oder zusätzlich Textantworten; begrenzte Sitzung, Löschen schaltet ab; HAR-1.2-Export nur bewusst, vertrauliche Header/Parameter maskiert. Keine Medienbodies, kein Replay, kein Proxy, keine Kartenkacheln.

## §10 Weitere Produktgrenzen

- **Begegnungen** gehören einer Person (optional einer ihrer Anzeigen): Zeitpunkt, optionale Dauer, Preis, Bewertung 1–5, Notiz und persönliche Leistungszeilen; anlegen, korrigieren, löschen.
- **Preise** nur manuell als datierte Preislisten in EUR; neue Liste erhält die frühere, die neueste ist kein Nachweis aktueller Gültigkeit. Bezahlte Beträge nur aus Begegnungen, getrennt bezeichnet. Keine automatische Übernahme zwischen Begegnung, Preisliste und Quelle ([D-10](DECISIONS.md)).
- **Nicht vorgesehen:** App-Sperre, Durchschnittspreise je Ortsgruppe, globale Statistik, globaler Verlauf, eigenständiger Medienbrowser. Neue Erweiterungen nur bei konkretem Bedarf und ausdrücklichem Auftrag ([D-11](DECISIONS.md)).
