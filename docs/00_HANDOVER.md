# ScorePost für Android: Übergabe an einen neuen Chat

Stand: 22.12.2026. Autor der iOS-App: Gerrit Grunwald (eu.hansolo). Dieses Paket enthält alles, was ein neuer Chat braucht,
um eine Android-Version von ScorePost zu bauen. **Zuerst diese Datei lesen, dann `01_PACKAGE_FORMAT_SPEC.md` und `02_LAYOUT_AND_RENDERING.md`.**

## 1. Was ScorePost ist
Eine iOS-App (SwiftUI, SwiftData, iOS 18+) für Teamfotografen im Sport (Basketball, Volleyball, Eishockey, Fußball, Handball, bald Korbball).
Aus einem Spielfoto, einem Overlay, Teamlogos und Text entstehen Instagram-fertige Bilder:
**Halftime-Stand, Endstand, Game Day und Player of the Match.** Die Bilder werden nur in der Fotomediathek gespeichert (kein Posten aus der App).
Kein Account, keine Werbung, kein Tracking, UI nur Englisch. Bundle-ID `eu.hansolo.ScorePost`, die App ist bei Apple im Review bzw. im Store.

**Der wichtigste Arbeitsablauf (bestimmt das ganze Design):** Pro Team werden Halftime-, Final- und Game-Day-Vorlagen *einmal* gestaltet.
Im Spiel ändern sich nur Spielstand und Foto. Deshalb gibt es einen **Quick-Modus** (nur Photo, Match, Settings) und einen **Design-Modus** (alle Werkzeuge).
Alles ist **pro Liga** getrennt (eigene Teamliste, Fotos, Looks, Positionen), weil Fotografen mehrere Teams/Sportarten betreuen.

## 2. Ziel des Android-Projekts
- Eigenständige **native Android-App** (Kotlin, Jetpack Compose, Material 3), **nicht** ein Abklatsch der iOS-Oberfläche. Plattformtypische Bedienung.
- **Zwei unabhängige Codebasen** (bewusste Entscheidung): neue Features werden je Plattform gebaut.
- **Paketaustausch** `.scorepost` zwischen iOS und Android in beide Richtungen (Teams, Logos, Overlays, Sponsoren, Schriften, Layouts). Details in `01`.
- Zielgruppe: Fotografen, die am MacBook arbeiten, aber ein Android-Handy haben, und Fotografen anderer Sportarten (z. B. Korbball in den Niederlanden).

## 3. Funktionsumfang in Stufen (Vorschlag, bitte mit dem Nutzer bestätigen)
**Stufe 1 (Kern, zuerst fertig machen und testen lassen)**
- Ligen und Teams mit Logo-Import (zuschneiden, quadratisch, max. 512 px); Liga-Umschalter
- Post-Typen Halftime und Final: Foto wählen, zoomen/verschieben (auch verkleinern mit unscharfem Hintergrund), Spielstand, Titel
- Eingebautes Overlay mit Dunkelheits-Regler, eigene PNG-Overlays importieren; vier Anordnungen; Formate 4:5, 3:4, 1:1, 1.91:1, 16:9, 9:16
- Schriften (5 mitgelieferte in `assets/`, eigene importieren), Farben, Umriss, Score-Boxen
- Speichern in die Galerie (MediaStore), PNG oder JPEG
- Paket-Import/Export (`01`)

**Stufe 2**
- Game Day (Logos nebeneinander/gestapelt/frei, Datum/Uhrzeit/Adresse, Design-Tab mit Plates, Icons, Textzeilen, Startlooks)
- Player of the Match (Vorname, Nachname, Nummer, 0 bis 6 Statistiken, getrennte Schrift/Größe/Umriss je Teil)
- Sponsoren (zwei), Verschieben aller Elemente mit Hilfslinien/Raster, Foto-Look (S/W, Tönung)

**Stufe 3**
- Dateien-/Ordner-Auswahl mit RAW-Vorschau und Sterne-Filter (siehe Risiken), Sicherheitszone für Instagram-Raster, Intro-Tour

## 4. Entscheidungen des Nutzers (nicht rückgängig machen, ohne zu fragen)
- UI **nur Englisch**, keine Sprachumschaltung, Autokorrektur in allen Textfeldern **aus** (beliebige Sprachen, Namen).
- Titel-hinter-Motiv-Freistellung wurde ausprobiert und verworfen.
- Datum/Uhrzeit: wählbares Format, unabhängig von der Sprache.
- Quick-/Design-Modus ist Kernkonzept. Der Speichern-Button sitzt bei iOS unten rechts in der Werkzeugleiste.
- Tab-Reihenfolge iOS: Photo, Match, Layout, Text, Design (nur Game Day), Settings.
- Keine App-Funktion postet selbst. Teamlogos werden nicht mitgeliefert.

## 5. Vorschlag für die Technik (alles [Likely], im neuen Chat prüfen)
- Kotlin, Jetpack Compose, Material 3, minSdk ca. 26, ein Modul zum Start.
- Zeichnen: eine Compose-`Canvas`/Bitmap-Funktion für Vorschau und Export (wie `CanvasView` bei iOS). Umrisstext über `Paint` (STROKE), Hohltext über
  `Paint.getTextPath`. Unscharfer Hintergrund: `RenderEffect`/`Modifier.blur` (Android 12+) oder Fallback.
- Daten: Room für Ligen, Teams, Sponsoren, Icons, Overlays; die Layout-Einstellungen **pro Liga als rohe JSON-Datei** (genau die Struktur aus `01`),
  damit nichts beim Austausch verloren geht. kotlinx.serialization mit `JsonElement`, unbekannte Felder erhalten.
- Fotos: Photo Picker; Speichern: MediaStore; Pakete: Storage Access Framework / Share-Intent (`.scorepost` als eigener MIME-Typ).
- Schriften: `Typeface.createFromFile`/Resources; Referenz im Paket ist der PostScript-Name (Tabelle in `01`).

## 6. Risiken und offene Punkte
- **RAW (NEF/CR3/ARW) mit Sternen:** Android hat keinen eingebauten Decoder wie Apple. Realistisch: eingebettete JPEG-Vorschau aus der RAW-Datei lesen
  und die Sterne aus den XMP-Daten; eine Bibliothek wie LibRaw wäre schwer. Deshalb Stufe 3.
- **SF Symbols** (Game-Day-Icons) gibt es nicht: eigene Icon-Tabelle (Material Symbols oder eigene Vektoren), `IconCatalog.swift` nennt die Namen je Sportart.
- **Paketformat ist aus dem Quellcode abgeleitet**, nicht gegen einen echten Export geprüft. Der Nutzer soll ein echtes `.scorepost` von der iOS-App exportieren und
  mitgeben; die Beispielpakete hier sind handgebaut.
- **Layout-Parität:** Positionen sind Anteile der Leinwand, die Regeln stehen in `SampleTemplates.swift`. Zahlen 1:1 übernehmen, nicht neu erfinden.
- Auf iOS wurde bis jetzt nichts automatisch getestet; alles wurde manuell in Xcode geprüft. Ein Compiler stand dem Assistenten nie zur Verfügung.
- Korbball (Niederlande) kann andere Statistik-Beschriftungen und Begriffe brauchen: die Labels sind frei editierbar, aber Voreinstellungen je Sportart wären nützlich.

## 7. Arbeitsweise mit dem Nutzer
- Sprache **Deutsch, Du-Form**. Konfidenz-Tags `[Certain]`, `[Likely]`, `[Guessing]` vor Aussagen. Die unbequeme Wahrheit zuerst, ohne Einleitung.
  Nicht nachgeben, nur weil er nachfragt; nur bei neuen Informationen. Er schreibt Deutsch oder Englisch.
- Der Assistent kann `:core` (reines Kotlin) kompilieren und testen, `:app` nicht (kein Android-SDK). Der Nutzer baut in Android Studio
  und gibt Fehlermeldungen zurück. Ehrlich sagen, was nicht kompiliert wurde.
- Lieferung als Zip der Dateien; zu jeder sichtbaren Änderung README und Store-Text („What's New") anpassen.
- Typen immer explizit angeben (beim Nutzer als Präferenz für Swift gespeichert; in Kotlin bei längeren Ausdrücken sinnvoll).
- Erst nachdenken und Entwurf besprechen, dann bauen, wenn der Nutzer das sagt („Du brauchst noch keine Code-Änderung vornehmen“).

## 8. Inhalt dieses Pakets
| Pfad | Zweck |
|---|---|
| `01_PACKAGE_FORMAT_SPEC.md` | Dateiformat `.scorepost`, alle JSON-Strukturen, Schlüssel der Offsets, Importregeln |
| `02_LAYOUT_AND_RENDERING.md` | Zeichenreihenfolge, Overlay-Werte, Textregeln, Player-Layout |
| `examples/` | `scorepost_io.py` (Lesen/Schreiben), `make_sample_package.py`, `sample.scorepost` (handgebaut) |
| `reference-ios/` | Swift-Quellcode als Referenz (Modelle, Layout-Engine, Rendering, Transfer), README, App-Store-Texte |
| `assets/` | 5 mitgelieferte Schriften mit Lizenzen, App-Icon |
| *(fehlt)* | Screenshots der iOS-App und ein echter Paket-Export: bitte vom Nutzer nachreichen |

## 9. Text zum Einfügen als erste Nachricht im neuen Chat
> Ich möchte die iOS-App ScorePost (Dateien im Anhang) als native Android-App neu bauen. Lies zuerst `00_HANDOVER.md`, dann `01_PACKAGE_FORMAT_SPEC.md` und
> `02_LAYOUT_AND_RENDERING.md`. Die Swift-Dateien in `reference-ios/` sind nur Referenz für Logik und Zahlen. Wir fangen mit Stufe 1 an. Bitte schlage zuerst
> eine Projektstruktur und die Reihenfolge der Arbeitsschritte vor und frage mich, was unklar ist, bevor du Code schreibst.
