package se.dadcoo.glosor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import se.dadcoo.glosor.R

object Palette {
    // Havet – appens blå färgskala
    val Desk = Color(0xFFEAF4FB)
    val DeskDark = Color(0xFFCFE4F3)
    val Ocean = Color(0xFF1E6FA8)
    val Deep = Color(0xFF0B3C5D)
    val Aqua = Color(0xFF3FB6C8)
    val Foam = Color(0xFFF5FAFE)

    // Papper och penna
    val Paper = Color(0xFFFFFDF8)
    val PaperShade = Color(0xFFEFF3F6)
    val Rule = Color(0xFFA9C9E6)
    val Margin = Color(0xFF5FA8D8)
    val Ink = Color(0xFF0B2E4A)
    val Pencil = Color(0xFF587085)

    // Franskt genus
    val Masc = Color(0xFF1E6FA8)
    val Fem = Color(0xFFC2185B)

    // Gloskortens högar (text/accent)
    val Kan = Color(0xFF1E7A45)
    val Osaker = Color(0xFF9A6400)
    val KanInte = Color(0xFFB0303B)

    // Gloskortens högar (papper)
    val KanPaper = Color(0xFFDDF1E4)
    val OsakerPaper = Color(0xFFFDF1CC)
    val KanIntePaper = Color(0xFFFADFE1)
}

val Hand = FontFamily(Font(R.font.patrick_hand))

@Composable
fun GlosorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Palette.Ocean,
            onPrimary = Color.White,
            secondary = Palette.Aqua,
            background = Palette.Desk,
            surface = Palette.Foam,
            surfaceContainer = Palette.Foam,
            surfaceContainerLow = Palette.Foam,
            secondaryContainer = Palette.DeskDark,
            onSurface = Palette.Ink,
            onBackground = Palette.Ink,
            surfaceVariant = Palette.PaperShade,
            error = Palette.KanInte,
        ),
        content = content,
    )
}
