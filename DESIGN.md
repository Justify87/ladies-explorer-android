# UI- und Designvertrag

Sichtbares Soll der nativen App: Grundsätze, Designsystem, Navigation und Bildschirmmuster. Funktionen: [PRODUCT](.project/PRODUCT.md); UI-Datenfluss: [ARCHITECTURE §5](.project/ARCHITECTURE.md#5-oberfläche-und-datenfluss).

**Index:** §1 Grundsätze | §2 Farben, Typografie, Abstände | §3 Komponenten | §4 Navigation und Bildschirme | §5 Profil und Medien | §6 Zustände und Barrierefreiheit | §7 Prüfung

Alle Maße sind **Richtwerte**; sie folgen Inhalt, Schriftgröße und Insets. Verbindlich sind die als solche benannten Regeln.

## §1 Grundsätze

- Ruhig, flach, bildorientiert, kompakt. Jeder Bildschirm führt in wenigen Schritten zum Ziel: finden, bewerten, im Blick behalten.
- Eine primäre Aktion je Kontext; Nebensächliches progressiv aufklappbar, ohne vorhandene Daten zu verlieren.
- Keine Dummy-Funktionen, Entwicklungsmenüs in der normalen Oberfläche oder erfundenen Angaben.
- Animationen funktional, unterbrechbar, bei reduzierter Bewegung abgeschwächt.

## §2 Farben, Typografie, Abstände

- **Verbindlich:** Material 3 Expressive mit semantischen `MaterialTheme`-Rollen; [LadiesTheme.kt](app/src/main/java/de/justify87/ladiesexplorer/ui/LadiesTheme.kt) ist die einzige Tokenquelle. Bildschirme verwenden keine eigenen Farb-, Abstands- oder Formwerte.
- **Verbindlich:** Light und Dark gleichwertig, nativ abgestimmt; dynamische Systemfarben standardmäßig aus.
- **Farben:** neutrale `background`/`surface`/`surfaceContainer`-Flächen, Orange als `primary`, Trennung über `outlineVariant`. `Nein`, `Gefällt`, `Favorit`, Erfolg und Fehler sind unterscheidbar, als ruhige getönte Flächen mit Symbol.
- **Fotos:** Kontrast über kleine halbtransparente Icon-Flächen oder lokale Scrims, keine großflächigen Verläufe.

| Rolle | Richtwert |
| --- | --- |
| Abstandsleiter | 4 / 8 / 12 / 16 / 24 / 32 dp |
| Außenabstand | 12 dp, ab 600 dp Breite 16 dp |
| Radius Medien/Karten · Gruppen/Chips | 12–16 dp · 8–12 dp |
| Kopfzeile / Bottom-Navigation | ca. 56 / 64 dp |
| Typo Titel · Abschnitt · Text · Label · Meta | ca. 22 · 19 · 14 · 13 · 12 sp |
| Maximale Inhaltsbreite auf breiten Fenstern | ca. 600 dp |

## §3 Komponenten

- **Verbindlich:** gemeinsame, fachlich benannte Komponenten, z. B. `AppShell`, `AppHeader`, `RootNavigation`, `ViewModeSwitch`, `ProfileCard`, `ProfileHero`, `DecisionRail`, `FilterSection`, `SettingsGroup`, `StateMessage`. Gleiche Komponente = gleiche Abstände, Radien, Farben, Symbole und Zustände auf allen Bildschirmen.
- **Verbindlich:** Touchziele mindestens 48 × 48 dp, nicht überlappend; Aktivierung ändert keine Geometrie.
- `Nein` und `Gefällt` gleichrangig, `Favorit` als eigene, hervorgehobene Aktion; `Überspringen` und `Rückgängig` sekundär.
- **Symbole:** Entdecken Kompass, `Gefällt` Herz, `Favorit` Stern, `Nein` Kreuz; Gespeichert ein Sammelsymbol für alle Bewertungen.
- Listenzeilen kompakt: Thumbnail, Name, Ort/Status, direkte Aktion. Chips für Filter und Auswahl, nicht für jeden Wert.
- Bottom-Sheets für Listen zu einer Ansicht (Kartengruppen, Gruppenprofile), Dialoge nur für Entscheidungen mit Folgen (Zusammenführen, Aufräumen).

## §4 Navigation und Bildschirme

- **Verbindlich:** vier Root-Ziele `Entdecken`, `Suche`, `Gespeichert`, `Einstellungen` mit gemeinsamer Kopfzeile und Bottom-Navigation; Edge-to-Edge, Insets und IME nativ, fixierte Flächen verdecken keine Inhalte. Profile außerhalb von Entdecken haben Zurück und Mehr, keine Root-Navigation.
- **Entdecken:** Kopf mit Schnellwahl `Alle`/`Jetzt`/`Heute`, Sichtbarkeit `Unbewertete`/`Gefällt/Favorit`/`Alle` und Moduswahl `Swipe`/`Raster`/`Karte` (identisch an derselben Stelle, gleich breite Segmente). Ladefortschritt „Seite x von y“ und Teilresultat-Hinweis dezent unter dem Kopf. Keine Statistikzeile.
- **Raster:** zwei bis drei Spalten je nach Breite; Bewertung per horizontaler Geste und sichtbaren Aktionen; Tipp öffnet das Profil im Swipe-Deck, Zurück kehrt zur Kachel zurück.
- **Suche:** Filterabschnitte mit Suchfeld für Filter, ein klarer `Suchen`-Knopf am unteren Rand; darüber „Meine Suchen“ als kompakte Liste mit Ausführen per Tipp und Neuigkeitsmarke.
- **Gespeichert:** Tabs `Favoriten`/`Gefällt`/`Nein`, oben „Neu & geändert“ mit `Gelesen`-Aktion; Sortierung Datum/Name.
- **Karte:** Vollfläche mit gezählten Gruppen, eigenem Standort und Knopf „Auf meinen Standort zentrieren“; aufziehbares Sheet „Nächste zuerst“. Attributionen bleiben sichtbar.
- **Einstellungen:** eine flache Seite mit Gruppen `Anzeige`, `Hintergrundprüfung`, `Speicher`, `Über und Lizenzen`; Diagnose nur wie in [PRODUCT §9](.project/PRODUCT.md#9-einstellungen-und-diagnose).
- Back, Moduswechsel und Rotation erhalten Position und Auswahl; eine neue Suche beginnt am Anfang.

## §5 Profil und Medien

- **Zwei Zustände, ein Scrollfluss:** Hero (Medien bildfüllend, Name/Alter/Ort, Entscheidungsleiste) und Lesezustand durch Hochscrollen mit den vier Blöcken aus [PRODUCT §4](.project/PRODUCT.md#4-profil) als klar getrennte Abschnitte.
- Swipe links/rechts bewertet; seitliche Tapzonen wechseln Bilder, die Favoritenaktion hat innerhalb ihrer Fläche Vorrang. Video spielt inline mit sichtbarer Steuerung.
- Ladezustand mit Platzhalter in Medienform, Fehler mit Wiederholen; kein Layoutsprung beim Nachladen.
- Kontakte (Telefon, WhatsApp, Originalprofil) als Aktionen direkt unter der Galerie.
- Hinweis „Mögliche gleiche Person“ als dezente Karte mit Aktion `Prüfen`; Zusammenführen-Dialog zeigt Folgen und Auswahl bei Konflikten.

## §6 Zustände und Barrierefreiheit

- **Verbindlich:** Laden, Leer, Teilresultat und Fehler sind unterscheidbar. Fehler zeigen einen verständlichen Satz, eine Aktion (`Erneut versuchen`) und aufklappbare Details. Unbekannt ist nicht null.
- **Verbindlich:** Farbe trägt nie allein Bedeutung; Symbol oder Text ergänzt sie. Kontrast nach WCAG AA in Light und Dark.
- **Verbindlich:** eindeutige zugängliche Namen und Zustände für TalkBack, Tastatur und DPAD; sichtbarer Fokus. Schriftgröße bis 200 % schneidet keine Aktionen ab.
- Rückmeldungen kurzer Aktionen als Snackbar mit `Rückgängig`, wo möglich.

## §7 Prüfung

- **Verbindlich:** sichtbare Änderungen mit echten Zuständen prüfen (Laden, Leer, Teilresultat, Fehler, lange Texte, Schriftgröße 1 / 1,3 / 2, Light und Dark, schmale und breite Fenster). Keine Browser-Testautomatisierung ([D-08](.project/DECISIONS.md)).
- Die [Designreferenz](design-referenz/README.md) ist eine unverbindliche Illustration mit synthetischen Daten, kein Soll.
- Geräteausführung nur mit Nachweis behaupten ([WORKFLOWS §1](.project/WORKFLOWS.md#1-pr--und-branch-lebenszyklus)).
