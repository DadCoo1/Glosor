package se.dadcoo.glosor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import se.dadcoo.glosor.R

object Palette {
    val Desk = Color(0xFFF3EBDD)
    val DeskDark = Color(0xFFE6DAC4)
    val Paper = Color(0xFFFFFDF6)
    val PaperShade = Color(0xFFF1EADB)
    val Rule = Color(0xFFA9C9E6)
    val Margin = Color(0xFFE07A72)
    val Ink = Color(0xFF243447)
    val Pencil = Color(0xFF5C6670)
    val Green = Color(0xFF2F5D50)
    val Kan = Color(0xFF4E9A6B)
    val Osaker = Color(0xFFE0A030)
    val KanInte = Color(0xFFC8524B)
}

val Hand = FontFamily(Font(R.font.patrick_hand))

@Composable
fun GlosorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Palette.Green,
            onPrimary = Color.White,
            secondary = Palette.Osaker,
            background = Palette.Desk,
            surface = Palette.Paper,
            onSurface = Palette.Ink,
            onBackground = Palette.Ink,
            surfaceVariant = Palette.PaperShade,
            error = Palette.KanInte,
        ),
        content = content,
    )
}
