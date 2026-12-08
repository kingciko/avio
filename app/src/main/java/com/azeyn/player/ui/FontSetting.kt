package com.azeyn.player.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.azeyn.player.R

private fun face(regular: Int, medium: Int, semi: Int, bold: Int) = FontFamily(
    Font(regular, FontWeight.Normal),
    Font(medium, FontWeight.Medium),
    Font(semi, FontWeight.SemiBold),
    Font(bold, FontWeight.Bold)
)

/** UI faces besides the brand default [Manrope]. All SIL Open Font License. */
internal val InterFont = face(R.font.inter_regular, R.font.inter_medium, R.font.inter_semibold, R.font.inter_bold)
internal val PoppinsFont = face(R.font.poppins_regular, R.font.poppins_medium, R.font.poppins_semibold, R.font.poppins_bold)
internal val NunitoFont = face(R.font.nunito_regular, R.font.nunito_medium, R.font.nunito_semibold, R.font.nunito_bold)
internal val SpaceGroteskFont = face(R.font.space_grotesk_regular, R.font.space_grotesk_medium, R.font.space_grotesk_semibold, R.font.space_grotesk_bold)
internal val OutfitFont = face(R.font.outfit_regular, R.font.outfit_medium, R.font.outfit_semibold, R.font.outfit_bold)
internal val LexendFont = face(R.font.lexend_regular, R.font.lexend_medium, R.font.lexend_semibold, R.font.lexend_bold)
internal val FigtreeFont = face(R.font.figtree_regular, R.font.figtree_medium, R.font.figtree_semibold, R.font.figtree_bold)

/** A typeface the user can pick in Einstellungen. [MANROPE] is the shipped default. */
enum class AppFont(val id: String, val label: String, val family: FontFamily) {
    MANROPE("manrope", "Manrope", Manrope),
    INTER("inter", "Inter", InterFont),
    POPPINS("poppins", "Poppins", PoppinsFont),
    NUNITO("nunito", "Nunito", NunitoFont),
    SPACE_GROTESK("space_grotesk", "Space Grotesk", SpaceGroteskFont),
    OUTFIT("outfit", "Outfit", OutfitFont),
    LEXEND("lexend", "Lexend", LexendFont),
    FIGTREE("figtree", "Figtree", FigtreeFont)
}

/** App-wide font. Stored next to theme and accent; default is Manrope. */
object FontSetting {
    private const val PREFS = "azeyn_settings"
    private const val KEY = "app_font"

    val presets = AppFont.entries

    var current by mutableStateOf(AppFont.MANROPE)
        private set

    fun load(context: Context) {
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        current = presets.firstOrNull { it.id == id } ?: AppFont.MANROPE
    }

    fun set(context: Context, font: AppFont) {
        current = font
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, font.id).apply()
    }
}
