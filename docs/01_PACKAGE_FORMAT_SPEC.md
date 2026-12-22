# ScorePost package format (.scorepost), format version 1

Status: derived from the iOS source (`reference-ios/Services/TransferPackage.swift`, `TransferService.swift`, the Codable
models). The iOS app is the reference. Everything below was read from the code, not captured from a real export;
`examples/sample.scorepost` was built by hand from the same rules. **Verify with a real export before relying on it.**

## 1. Container

```
"SPK1" (4 bytes ASCII) | N (8 bytes, big endian) | manifest (N bytes, UTF-8 JSON) | blob 0 | blob 1 | ...
```
`manifest.blobSizes` lists the size of each blob, in order. Images (PNG) and fonts (TTF/OTF) are blobs, referenced from the
manifest by their index (`logo`, `icon`, `file`). Reader rule: `format` greater than the supported version = refuse ("update the app").
Reference implementation: `examples/scorepost_io.py`. File extension `.scorepost`.

## 2. Swift Codable conventions the JSON follows

| Swift type | JSON |
|---|---|
| struct | object; **properties that are nil are left out** (not `null`) |
| `String`-raw enum (`LayoutOrientation`, `CanvasFormat`, `LogoSize`, `TemplateKind`) | the raw string |
| enum with cases, no raw type (`MaskChoice`) | `{"builtIn":{}}`, `{"noOverlay":{}}`, `{"custom":{"_0":{MaskRef}}}` |
| `UUID` | string, upper case written, read case-insensitively |
| `Date` (manifest only) | ISO 8601 string, e.g. `2026-12-22T10:00:00Z` |
| `Data` (`settings` values) | **base64 string**; decoded it is JSON (see section 4) |
| `[String: X]` | object |
| `Double` | number (may be whole, e.g. `0.0`) |

Unknown keys must be ignored when reading, **and kept when writing back** (an Android app without Game Day styles must still
preserve them, otherwise a round trip through Android loses data on iOS). Simplest: keep the decoded settings as a generic JSON tree.
New fields must always be optional so old readers keep working (iOS has done this throughout: a non-optional new field wipes stored data).

## 3. Manifest

```
format: Int (1)            created: Date
leagues: [League]          overlays: [Overlay]       sponsors: [Sponsor]
icons: [Icon]?  (may be missing)                     fonts: [Font]
blobSizes: [Int]
League  { id, name, sortOrder, icon: blobIndex?, teams: [Team], settings: {key: base64 JSON},
          gameDayDate: Double? (seconds since 1970), homeTeam: UUID?, awayTeam: UUID? }
Team    { id, name, city, logo: blobIndex? }              logo = square PNG, trimmed, at most 512 px
Overlay { id, name, file: blobIndex, format: CanvasFormat raw, orientation: LayoutOrientation raw, box: [x, y, w, h] }
Sponsor { id, name, file }                                PNG, aspect ratio kept, trimmed, at most 1024 px
Icon    { id, name, file }                                own Game Day icons (PNG)
Font    { fileName, file }                                imported user fonts (TTF/OTF)
```
`box` and all positions are fractions (0...1) of the canvas. The bundled fonts are NOT in packages (every app has them).
Not in packages: photos, scores, teams' selected photos. (Scores live in `ScoreStore`, photos in session stores.)

Import behaviour on iOS (see `TransferService.swift`): items are matched by id, else by name (leagues, teams: name+city, overlays:
name+format+orientation, sponsors: name), and the imported id is adopted. "Overwrite" or "only add new" is the user's choice.
Android should do the same, otherwise two devices set up separately end up with duplicates.

If an entry is skipped as a duplicate, or an existing entry gets the imported id, every reference to the old id
(`sponsorID`, `sponsor2ID`, the overlay id in `mask`, `icon:<uuid>`) must be rewritten.

With an imported overlay, the **overlay's** `orientation` wins over the `orientation` of the look.

## 4. League settings (the `settings` object)

Keys (each value: base64 of a JSON document):

| key | JSON shape |
|---|---|
| `ScorePost.looks` | `{ "<kind>": KindLook }`, kind = `halftime`, `final`, `gameDay`, `player` |
| `ScorePost.textOffsets` | `{ "<offsetKey>": {"dx":Double,"dy":Double} }`, halftime/final/player only |
| `ScorePost.gameDaySetups` | `{ "<home team UUID or 'none'>": GameDaySetup }` |
| `ScorePost.player` | `PlayerInfo` |

### Required fields (important)
Swift's synthesized decoder ignores default values: a missing non-optional property makes the **whole** document fail,
and iOS then silently uses defaults for everything in it. Always write:

| Object | Required |
|---|---|
| KindLook | `mask`, `orientation` |
| TextStyleSettings (if `text` is present) | `fillHex`, `strokeHex`, `outline`, `textScale`, `scoreScale` |
| MaskRef | `id`, `name`, `fileName`, `format`, `orientation`, `box` (`x`, `y`, `width`, `height`) |
| Offset | `dx`, `dy` |
| GameDaySetup | `logosVertical`, `address`, `offsets` |
| PlayerInfo | `firstName`, `lastName`, `number`, `statCount`, `labels`, `values` |
| Manifest | `format`, `created`, `leagues`, `overlays`, `sponsors`, `fonts`, `blobSizes` (also when empty) |

Write UUIDs in upper case (the `gameDaySetups` keys are compared as strings) and `created` without fractions of a second.

iOS does **not** keep unknown data: the import skips unknown settings keys, and unknown fields are lost as soon as iOS
saves that document again.

### KindLook
`mask` MaskChoice (required), `orientation` (horizontal, horizontalTop, verticalLeft, verticalRight), `separator`, `text` TextStyleSettings,
`showLogos`, `logoSize` (small, medium, large), `showTitle`, `showDateTime`, `showAddress`, `title`, `sponsorID`, `sponsorScale`
(fraction of canvas width, default 0.22), `sponsor2ID`, `sponsor2Scale`, `logosAbove`, `dim` (0...1), `photoMono`, `photoTintHex`,
`photoTintAmount`, `overlayHex`.
`MaskRef` = `{id, name, fileName, format, orientation, box:{x,y,width,height}}`. **`fileName` is device-local.** iOS resolves the
overlay by `id` (`EditorProject.refreshMasks`): the file name is rewritten to the local one, and if neither the id nor the file
exists the choice falls back to the built-in overlay. Android should write its own file name and resolve by `id`.

### TextStyleSettings
`fillHex`, `strokeHex`, `outline`, `textScale`, `scoreScale` are always written by iOS (non-optional there); the rest are optional:
`fontName` (PostScript name; empty string = system font), `scoreFontName`, `scoreFillHex`, `scoreBox`, `scoreBoxHex`,
`homeScoreFillHex`, `awayScoreFillHex`, `homeScoreBoxHex`, `awayScoreBoxHex`, `homeScoreOutlined`, `awayScoreOutlined`,
`textOutlined`, `dateScale`, `vsScale`, `addressScale`, `dateStyle`, `timeStyle`, `dateLanguage` (unused), `nameScale`, `labelScale`,
`numberOpacity`, `parts` `{ "title"|"first"|"last"|"number"|"value"|"label": {fontName?, scale?, outlined?} }`.
Bundled font PostScript names: `Anton-Regular`, `ArchivoBlack-Regular`, `BigShoulders-Bold`, `Orbitron-Bold`, `Tektur-Medium`
(the TTFs are in `assets/`; licenses in `assets/FontLicenses.txt`). Imported fonts are referenced by their PostScript name too.

### Offsets
Value = fraction of canvas width (`dx`) and canvas height (`dy`) added to the slot's default position.
- Halftime/final/player key: `"<kind>|<format>|<target>"` plus, **only for** `homeLogo`, `awayLogo`, `homeScore`, `awayScore`,
  `divider`: `"|<orientation>"` and an extra `A` when the logos are above the scores (`logosAbove` active), e.g.
  `final|portrait4x5|homeScore|horizontalA`.
- Game Day (inside `GameDaySetup.offsets`): `"<format>|<target>"`; the stacked logo group is `logoGroupV`; free logos
  (`homeLogo`, `awayLogo`, `divider`) get `|H` or `|V` (side by side / stacked start layout).
- Targets (`MoveTarget`): title, dateTime, time, address, logoGroup, sponsor, sponsor2, text1...text4, homeLogo, awayLogo,
  homeScore, awayScore, divider, firstName, lastName, number, stat1...stat6.
- Formats: portrait4x5 (1080x1350), portrait3x4 (1080x1440), square (1080x1080), landscape (1080x566), wide16x9 (1200x675), story (1080x1920).
- Clamping: logos and sponsors stay completely on the canvas; texts keep their center between 5 % and 95 % (x) and 3 % and 97 % (y).
  See `EditorProject.clamped`.

### GameDaySetup (per home team)
`logosVertical`, `logosFree`, `freeVersus`, `address`, `styles` `{ "title"|"date"|"time"|"address"|"versus"|"names"|"text1".."text4": ItemStyle }`,
`extraTexts` [4 strings], `extraOn` [4 bools], `namesMode` (off, below, above), `versusMode` (vs, at, symbol, custom), `versusCustom`,
`dateText`, `timeText`, `offsets`.
`ItemStyle`: `fillHex`, `fill2Hex`, `outline2`, `plateHex`, `plateBorderHex`, `plateOpacity`, `skew`, `pill`, `plateWide`, `tracking`,
`uppercase`, `shadow`, `icon`, `iconOriginal`, `iconAfter`, `rules`, `scale`.
`icon` is either an **SF Symbol name** (iOS only: Android needs its own table, see `reference-ios/Models/IconCatalog.swift` for the
names per sport) or `"icon:<uuid>"` = an own icon from `manifest.icons`.
Date style raw values (`TextStyleSettings.dateStyle`): numeric, short, usNumeric, usShort, dayFirstSlash, iso, long, longDayFirst,
weekdayLong, weekdayShort. Time: h24, h12. Everything is English only.

### PlayerInfo
`{firstName, lastName, number, statCount (0...6), labels[6], values[6]}`. All strings, free text. Defaults for labels:
PTS, REB, AST, EFF, STL, BLK.

## 5. What an Android app needs to do for compatibility

1. Read/write the container and manifest exactly as above; ignore unknown keys; **preserve** unknown settings keys and fields.
2. Treat `settings` as opaque JSON where Android has no feature for a part (round trip safe).
3. Use the same file for logos (square PNG, <= 512 px), sponsors (<= 1024 px), overlays (full-canvas PNG with transparency, for exactly one format).
4. Match items by id, then by name when importing.
5. Test both ways: iOS export -> Android import -> Android export -> iOS import, and compare the layouts.

## 6. Open points (decide in the Android project)
- A real iOS export is needed as a test fixture (the sample was built by hand).
- Maybe put a `"platform"` and `"appVersion"` field into the manifest (optional, backward compatible).
- Layout parity: positions are fractions, so layouts match if both apps use the same slot rules (see `02_LAYOUT_AND_RENDERING.md` and `SampleTemplates.swift`).
