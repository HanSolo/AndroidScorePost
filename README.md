# ScorePost for Android

Native Android version of ScorePost. Kotlin, Jetpack Compose, minSdk 29.

## Modules
- `:core` pure Kotlin: package format (`.scorepost`), library, repair of the settings iOS requires, and the layout of the posts. Has unit tests.
- `:app` the Android app.

## Build
1. Open this folder in Android Studio and let Gradle sync. Uses Android Gradle plugin 9.5.3 with Gradle 9.6.0.
2. Tests: `./gradlew :core:test`
3. Run `app` on a device.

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
