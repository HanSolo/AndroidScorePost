package eu.hansolo.scorepost

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LogoColor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The most striking color of a logo; null for black and white logos. */
private fun colorOf(file: File): String? {
    val logo: Bitmap = BitmapFactory.decodeFile(file.path) ?: return null
    val small: Bitmap = Bitmap.createScaledBitmap(logo, 32, 32, true)
    val pixels = IntArray(32 * 32)
    small.getPixels(pixels, 0, 32, 0, 0, 32, 32)
    return LogoColor.dominantHex(pixels)
}

/** The color of the logo of the home team, for the "From logo" buttons. */
@Composable
internal fun homeLogoColor(model: LibraryViewModel, library: Library, league: LeagueEntry): String? {
    val name: String? = library.fileName(league.teams.find { it.id == league.homeTeam }?.logo)
    val color: String? by produceState<String?>(null, name) {
        value = name?.let { withContext(Dispatchers.IO) { colorOf(model.logoFile(it)) } }
    }
    return color
}
