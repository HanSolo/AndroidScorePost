# ScorePost for Android

Native Android version of ScorePost. Kotlin, Jetpack Compose, minSdk 29.

## Modules
- `:core` pure Kotlin: package format (`.scorepost`), library, repair of the settings iOS requires, and the layout of the posts. Has unit tests.
- `:app` the Android app.

## Build
1. Open this folder in Android Studio and let Gradle sync. Uses Android Gradle plugin 9.5.3 with Gradle 9.6.0.
2. Tests: `./gradlew :core:test`
3. Run `app` on a device.

## What's New (0.40)
- **Color tint** and **Colored overlay gradient** remember the last color and bring it back when switched on again.
- The colored gradient now also works with your own overlay or without one, between the photo and the overlay. **Darkness** sets its strength.

## What's New (0.39)
- A tap right after a drag is ignored, so ending a drag with a mouse cannot take the dragged item out of a multiple selection.

## What's New (0.38)
- Noise reduction is gentler: 100 % now has the effect that 60 % had before, and **Apply** sets 30 %. Photos with a stored value look a little less smoothed.

## What's New (0.37)
- Moved texts and logos keep their relative place when you choose another overlay (not for Game Day).
- Removing an overlay sets the format back to 4:5.
- A long first or last name shrinks both names, so they keep their size ratio.

## What's New (0.36)
- After importing a package, the text fields of the editor show the imported texts.
- A drag that is cut off (for example when the selection changes) keeps the new position.

## What's New (0.35)
- Text borders now sit on the edge of the letters (half inside, half outside), so gaps and holes in digits stay open. Existing posts look a little different.
- New **Border width** / **Line width** slider (20 to 200 %), for all texts together or for one text.
- Very large texts now also shrink to the height of their frame, as on iOS (not the scores).
- **Outlined** text uses the same line as the border, in the text color.

## What's New (0.34)
- When you pick a photo taken at ISO 6400 or higher, the Photo tab says so and offers **Apply**, which sets noise reduction to 30 %.

## What's New (0.33)
- The photo snaps to the middle of the canvas while you move it (cyan lines), and back to its start size when you pinch close to 100 %.
- After picking a photo, a short hint shows that it can be moved and zoomed (for the first four photos).

## What's New (0.32)
- **Noise reduction** for high-ISO photos from sports halls: a new slider below brightness and contrast on the Photo tab, saved per kind of post. It is worked out in the background, so the preview follows after a moment.

## What's New (0.31)
- Player of the Match: the first and last name now have frames of the same height, as on iOS. The sizes look as before; the selection frame of the first name is taller.

## What's New (0.30)
- While you type a slider value, the slider now follows as soon as the number is inside its range.

## What's New (0.29)
- **Big jersey number:** in Player of the Match the Number size now goes up to 300 %. Together with Visibility it makes a ghost number over the photo.

## What's New (0.28)
- **Several items at once:** in Elements (move mode), switch on **Several** next to the item names, then tap the items. Drag or use the arrows to move them together, **align** their edges or middles, **distribute** them evenly, or reset them.
- **Groups:** group items to select and move them as one. Groups are kept on this device per league and kind of post; they are not part of the package.
- **Type slider values:** tap the number next to any slider and enter the percent.
- Several items or a group snap to guides, safe zone and grid with the frame around them, and stop together at the edge.
- **Title size:** 100 % is now the same size on every kind of post (the title of a halftime post). Game Day shows about 230 % by default; your posts look as before.
- A tap on a score field selects the old number, so you can type the new one right away.
- The handle above the panel is now drag only, so quick taps on the arrows no longer change the panel height.
- **First name size:** the same percentage now gives the same size as the last name (the default shows as about 53 %). A first name size you set yourself before gets larger; reset it or lower the value.

## What's New (0.27)
- The About screen links to the privacy policy.

## What's New (0.26)
- New layout with four tabs: **Photo**, **Match**, **Style** and **Elements**. Quick mode shows Photo and Match. Settings are behind the gear button.
- **Match** has everything that changes from game to game: teams (with a swap button), scores with large plus and minus buttons, title, player or Game Day details, and "Continue as Final" after halftime.
- **Style** has the look of the whole post: looks, overlay and format, arrangement, logos, sponsors and photo look.
- **Elements**: tap a text, score, logo or sponsor in the preview to change just that one. With nothing selected you set what all texts share.
- **My looks**: save the look of a post and apply it again later. **Copy style to** puts it on another kind of post.
- **Undo and redo** for changes to looks, positions and Game Day texts, and **Hold to compare** to see the plain photo.

## What's New (0.25)
- Scores can be made much smaller: the "Score size" slider now starts at 20 % instead of 50 %.

## What's New (0.24)
- Each score can have a gradient: lighter at the top and darker at the bottom, with a shared strength (Text tab).

## What's New (0.23)
- Home and away logo can be sized on their own (Layout).
- Each score can glow in its own color, with sliders for size, spread and strength (Text tab).

## What's New (0.22)
- The title of every post and the Game Day subtitle can be rotated by 90, 180 or 270 degrees (Text tab).

## What's New (0.21)
- Date and time of a Game Day post can be switched on and off separately. Without the date, the time moves up into its place.

## What's New (0.20)
- Every text can have its own size, color, outline, border and font, in all four post types (Text tab).
- Game Day has a second extra line.
- Game Day dates can use an own pattern and be written in English, German, Dutch, French, Spanish or Italian.

## What's New (0.19)
- Overlays and icons can be renamed in the Library: press and hold the entry.
- The Library remembers which sections are open.
- Deleting a league also removes the photos kept for it.

## What's New (0.18)
- Quick and Design mode. Quick shows Photo, Match and Settings, Design adds Layout, Text and, for Game Day, Design.
  Save sits at the right of the tool bar. The panel has three heights: tap or drag its handle.
- Arranging happens on Layout and Design: tap an item (again for the one below), drag anywhere to move it, use the
  arrows for single steps, double tap to reset. Grid with 2.5, 5 or 10 %.
- The photo can be moved further, up to the middle of the post. Double tap resets it. Game Day keeps a photo per
  home team.
- Brightness and contrast now belong to the kind of post, as on iOS, and travel with the package. Values set in
  0.16 or 0.17 are not taken over.
- Player of the Match: own color per part, a box behind the title. "From logo" colors. "Reset all text settings".
- Library: league icons, move a team, remove a logo, delete overlays, sponsors, fonts and icons by pressing and
  holding. New About page.
- Imported overlays: the area for logos and scores is detected.
- A .scorepost file can be opened from a file manager.
- Stars of Sony RAW files are read; the file browser has a thumbnail size slider.

## What's New (0.17)
- Double tap the label of a slider (for example "Brightness 30%") to put it back to its default. Labels of
  changed sliders are highlighted. The overlay editor has a "Reset area" button for its four sliders.
- This replaces the reset buttons of 0.16, which gives the sliders more room.

## What's New (0.16)
- Teams work without a logo: the team name is shown in its place, in up to three rows, and a logo can be added
  later. Note that ScorePost on iOS does not yet import new teams that have no logo.
- Every slider has a reset button that puts it back to its default.

## What's New (0.15)
- Brightness and contrast sliders on the Photo tab, for photos taken in dim gyms. They change only the current
  photo, are not part of the .scorepost package and start at zero again with a new photo.

## What's New (0.14)
- A note appears when a RAW file only has a small preview (for example many Sony ARW files), because the post
  may then look soft.

## What's New (0.13)
- A short intro on the first start. "Show intro" in the Library tab opens it again.

## What's New (0.12)
- Files button: browse a folder of your choice, including camera folders, with thumbnails and star ratings, and
  filter by stars. RAW files (tested with Nikon Z9 NEF) use their embedded full-size preview. Stars are read from
  the photo or from an .xmp file next to it. Newest files (by file date) come first.

## What's New (0.11)
- Instagram safe zone (Layout tab): dims what the 3:4 profile grid cuts off, or what the Story and Reel
  interface covers on 9:16. While it is shown, moved items snap to its edges. It is not part of the saved image.

## What's New (0.10)
- New Photo tab, for every kind of post: black and white, a color tint with adjustable strength and the
  color of the built-in overlay.

## What's New (0.9)
- New Player of the Match post: first and last name, number and up to six statistics with your own labels.
- Own font, size and outline for each part, and how strongly the big number shows.
- The system font is now upright, as on iPhone.

## What's New (0.8)
- New Game Day post: title, date and time, address, both teams and a sponsor, with its own photo.
- Text tab: four own lines, team names, "vs", "at", "@" or your own word, date and time formats.
- Logos side by side, stacked or placed one by one.
- Starting looks (Plates, Clean, Two-tone) and a design of its own for each text: color, size, spacing,
  plate, lines and icons, including your own pictures.

## What's New (0.7)
- Move mode: drag title, scores, logos and sponsors in the preview. Items snap to the middle, to each other
  and, if switched on, to a grid. Reset puts everything back.
- Add, rename and delete sponsor logos (Library > Sponsors).

## What's New (0.6.1)
- Fixed the size sliders; each now shows its value in percent.

## What's New (0.6)
- New Design panel: fonts, text and score colors, outline, score boxes and outline-only scores.
- Size of title and scores, logo size, logos above the scores, line between the scores.
- Choose up to two sponsor logos and set their size.
- Import your own TrueType and OpenType fonts.

## What's New (0.5)
- New Layout panel: overlay, arrangement, title and darkness of the built-in overlay.
- Import your own PNG overlays and set where logos and scores go.
- Save as PNG or JPEG.

## What's New (0.4)
- Export your library as a `.scorepost` package and import it on iPhone or iPad.

## What's New (0.3)
- Create Halftime and Final posts: pick a photo, choose the teams, enter the score.
- Zoom and move the photo with your fingers; zoomed out, a blurred copy fills the background.
- Your imported overlays, fonts, colors, sponsors and positions are applied as on iOS.
- Save the post as PNG to Pictures/ScorePost.



Bundled fonts and their licenses: `app/src/main/assets/fonts/FontLicenses.txt`.

## What's New (0.2)
- Leagues and teams are stored on the device, with a league switcher.
- Add, edit and delete teams; logos are trimmed and squared like on iOS.
- Import `.scorepost` packages ("Overwrite" or "Only add new"), including overlays, sponsors, fonts and layouts.
- Duplicate sponsors in a package no longer break the layouts that use them.
