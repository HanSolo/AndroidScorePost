# Layout and rendering rules (from the iOS source)

The authoritative geometry is `reference-ios/Models/SampleTemplates.swift` (layout engine), `EditorProject.swift` (variant pipeline:
offsets, text styles, defaults), `Rendering/CanvasView.swift` (drawing order, text fitting) and `Rendering/MaskProvider.swift`
(built-in overlay). Port the numbers from there; this file only explains the structure.

## One render path
The preview and the export draw the same thing: `CanvasView` at the real pixel size of the format (e.g. 1080x1350), scaled for the
preview. Export = render that view to a PNG or JPEG. Android: one Compose `Canvas`/bitmap drawing function used for both.

Drawing order (bottom to top):
1. Background: black-to-dark gradient if no photo. Photo drawn "aspect fill" times `PhotoTransform.scale` (0.25...8), centered on
   `PhotoTransform.center` (a point of the photo, 0...1). Scale < 1 (zoomed out): a blurred (radius 60), 1.2x enlarged copy darkened by 35 % fills the canvas.
   Clamping keeps a large photo covering the canvas and a small one fully inside it. Photo look: saturation 0 for black and white;
   a color tint is a full-canvas rectangle with blend mode "color" at opacity `photoTintAmount`.
2. Overlay: built-in (generated gradient plus plates), an imported PNG, or none. `overlayHex` colors the gradient (default black).
3. Slots (texts, logos, sponsors) in list order; the sponsor logos come last (on top).

## Built-in overlay (MaskProvider.swift)
- Halftime/final/player: linear gradient from the edge where the content sits (bottom for horizontal, top for horizontalTop, left or
  right for vertical) to 45 % (or 55 %) of the canvas, alpha 0.85 x `dim` at the edge, 0 at the inner end. Plates: white alpha 0.14,
  rounded rectangles (radius 3 % of the width) behind logos and scores (not behind scores with a color box).
- Game Day: vertical gradient alpha 0.40 x `dim` (top) to 0.80 x `dim` (bottom).
- `dim` default: 1.0, Game Day 0.4.

## Slots and the content box
Positions are fractions of the canvas. The content box is either the default box of the layout engine (`defaultBox`, `playerBox`) or,
for an imported overlay, the box stored with the overlay. Orientations: `horizontal` (box at the bottom), `horizontalTop`, `verticalLeft`,
`verticalRight`. Slot kinds: homeLogo, awayLogo, homeScore, awayScore, title, dateTime, time, address, versus, separator, sponsor,
sponsor2, homeName, awayName, text1...text4 (Game Day), firstName, lastName, number, val1...val6, lab1...lab6 (player).
Every slot has a `rect` and a `SlotStyle` (fill, stroke, strokeWidth 0.035 x font size, fontScale = font size as a fraction of the slot height).

Offsets (user moves) are added to a slot group's position: a *move target* groups slots (e.g. value and label of one stat, or both team
logos of a Game Day logo group). The union rectangle of the group is used for clamping. Stable slot ids per kind matter only for SwiftUI.

## Text drawing
- Font size = slot height x fontScale x the factors from `TextStyleSettings` (see `EditorProject.variant`); text shrinks to fit the slot width.
- Scores use one shared font size (the smallest size at which every score fits), so both digits look the same. Team names (Game Day) share
  one size too; so do all stat values and all stat labels of the player post.
- Outline = stroke around filled glyphs (width 3.5 % of the font size, color `strokeHex`); "outlined" text = hollow glyphs with only the stroke.
- Optional score box (colored rectangle behind each score), Game Day `ItemStyle` (plate, skew, pill, tracking, shadow, icon, rules, two-color title).
- The jersey number of the player post is drawn at `numberOpacity` (default 0.3), behind the names.

## Player post layout (summary)
`playerSlots` in `SampleTemplates.swift`. Horizontal orientations: title row on top of the box; left 44 % names + ghost number; right the stat grid
(1-3 stats in one row, 4 = 2x2, 5-6 = 3 columns, last row centered). Vertical: title above the column; names and number in the upper 30 %; stat grid
below in 2 columns. Each stat = value (58 % of the cell height) above its label (26 %).

## Assets and processing
- Team logos: trim transparent padding, fit into a transparent square, at most 512 px (`LogoProcessor.normalizedPNG`). Sponsors: trim, keep aspect, <= 1024 px.
- Export: PNG (default) or JPEG, at the canvas pixel size. Safe zone: `CanvasFormat.safeWindow` (Instagram 3:4 grid, Stories/Reels), only a guide in the editor.
- Date formats: `Support/PostDateFormat.swift`. Everything is English.
