package app.samedream.nana.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import nana.composeapp.generated.resources.Res
import nana.composeapp.generated.resources.nana_zh
import org.jetbrains.compose.resources.Font

data class CardVisualStyle(
    val primary: Color,
    val surface: Color,
    val border: Color,
    val motifName: String,
)

object NanaColors {
    val WashiBg = Color(0xFFF7F2E8)
    val TableMat = Color(0xFFECE3D2)
    val TableMatInner = Color(0xFFE4D8C3)
    val TableMatBorder = Color(0xFFCBBBA0)
    val PaperSurface = Color(0xFFFFFCF6)
    val PaperSoft = Color(0xFFFBF6EC)
    val BorderWarm = Color(0xFFC9B496)
    val BorderStrong = Color(0xFF8C7055)

    val InkDark = Color(0xFF2F241D)
    val InkMuted = Color(0xFF6B594B)
    val InkLight = Color(0xFF978475)

    val CardBackDeep = Color(0xFF284B42)
    val CardBackAccent = Color(0xFF3A6A5E)
    val CardBackGold = Color(0xFFE5BD66)

    val Terracotta = Color(0xFFC8533B)
    val SageGreen = Color(0xFF2E7D5E)
    val SageBg = Color(0xFFE7F5EE)
    val CobaltBlue = Color(0xFF2F64A6)
    val CobaltBg = Color(0xFFEAF2FC)
    val GoldSeven = Color(0xFFC9860D)
    val GoldSevenBright = Color(0xFFF2BE3A)
    val GoldSevenBg = Color(0xFFFFF5D4)
    val AlertRed = Color(0xFFC93B3B)
    val AlertRedBg = Color(0xFFFDEBEB)
    val DisabledSurface = Color(0xFFEAE1D4)
    val DisabledText = Color(0xFF9C8B7D)

    fun cardStyleFor(value: Int): CardVisualStyle = when (value) {
        1 -> CardVisualStyle(Color(0xFFD95B6B), Color(0xFFFFF4F6), Color(0xFFE898A3), "樱瓣")
        2 -> CardVisualStyle(Color(0xFFC94A38), Color(0xFFFFF5F2), Color(0xFFE39B8F), "双果")
        3 -> CardVisualStyle(Color(0xFF2E8B57), Color(0xFFF2FBF5), Color(0xFF87C9A2), "三叶")
        4 -> CardVisualStyle(Color(0xFF2C75B8), Color(0xFFF2F8FE), Color(0xFF8CBCE8), "蓝蝶")
        5 -> CardVisualStyle(Color(0xFF7A4EB5), Color(0xFFF8F4FE), Color(0xFFB99CE0), "星花")
        6 -> CardVisualStyle(Color(0xFFD47B19), Color(0xFFFFF8EE), Color(0xFFEBB878), "蜂巢")
        7 -> CardVisualStyle(Color(0xFFB37000), Color(0xFFFFF7D9), Color(0xFFDDA11E), "七星金冠")
        8 -> CardVisualStyle(Color(0xFF1F7F8B), Color(0xFFF0FAFB), Color(0xFF7DC0C8), "海浪")
        9 -> CardVisualStyle(Color(0xFFD65E2B), Color(0xFFFFF5F0), Color(0xFFEAAB8E), "祥云")
        10 -> CardVisualStyle(Color(0xFFB8334E), Color(0xFFFFF2F5), Color(0xFFDF8B9C), "暖阳")
        11 -> CardVisualStyle(Color(0xFF3E4E9C), Color(0xFFF3F5FD), Color(0xFF9AA5DC), "弦月")
        12 -> CardVisualStyle(Color(0xFF873B78), Color(0xFFFCF3FA), Color(0xFFC992BF), "星盘")
        else -> CardVisualStyle(InkDark, PaperSurface, BorderWarm, "牌面")
    }
}

object NanaButtonStyles {
    @Composable
    fun primary(container: Color = NanaColors.Terracotta): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = container,
        contentColor = Color.White,
        disabledContainerColor = NanaColors.DisabledSurface,
        disabledContentColor = NanaColors.DisabledText,
    )

    @Composable
    fun secondary(): ButtonColors = ButtonDefaults.outlinedButtonColors(
        containerColor = NanaColors.PaperSurface,
        contentColor = NanaColors.InkDark,
        disabledContainerColor = NanaColors.DisabledSurface,
        disabledContentColor = NanaColors.DisabledText,
    )

    fun secondaryBorder(enabled: Boolean = true): BorderStroke = BorderStroke(
        width = 1.5.dp,
        color = if (enabled) NanaColors.BorderStrong else NanaColors.BorderWarm,
    )
}

private val NanaColorScheme = lightColorScheme(
    primary = NanaColors.Terracotta,
    onPrimary = Color.White,
    secondary = NanaColors.SageGreen,
    onSecondary = Color.White,
    tertiary = NanaColors.GoldSeven,
    background = NanaColors.WashiBg,
    onBackground = NanaColors.InkDark,
    surface = NanaColors.PaperSurface,
    onSurface = NanaColors.InkDark,
    outline = NanaColors.BorderStrong,
)

@Composable
fun NanaTheme(content: @Composable () -> Unit) {
    val zhFont = FontFamily(Font(Res.font.nana_zh))
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = zhFont),
        displayMedium = base.displayMedium.copy(fontFamily = zhFont),
        displaySmall = base.displaySmall.copy(fontFamily = zhFont),
        headlineLarge = base.headlineLarge.copy(fontFamily = zhFont),
        headlineMedium = base.headlineMedium.copy(fontFamily = zhFont),
        headlineSmall = base.headlineSmall.copy(fontFamily = zhFont),
        titleLarge = base.titleLarge.copy(fontFamily = zhFont),
        titleMedium = base.titleMedium.copy(fontFamily = zhFont),
        titleSmall = base.titleSmall.copy(fontFamily = zhFont),
        bodyLarge = base.bodyLarge.copy(fontFamily = zhFont),
        bodyMedium = base.bodyMedium.copy(fontFamily = zhFont),
        bodySmall = base.bodySmall.copy(fontFamily = zhFont),
        labelLarge = base.labelLarge.copy(fontFamily = zhFont),
        labelMedium = base.labelMedium.copy(fontFamily = zhFont),
        labelSmall = base.labelSmall.copy(fontFamily = zhFont),
    )

    MaterialTheme(
        colorScheme = NanaColorScheme,
        typography = typography,
        content = content,
    )
}
