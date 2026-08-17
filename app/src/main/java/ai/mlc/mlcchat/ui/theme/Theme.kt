package ai.mlc.mlcchat.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// 使用明亮、清爽、安全的亮色主题
private val GuardianColorScheme = lightColorScheme(
    primary = ShieldBlue,
    onPrimary = Color.White,
    primaryContainer = ShieldLightBlue,
    onPrimaryContainer = ShieldBlue,
    
    secondary = SafeGreen,
    onSecondary = Color.White,
    secondaryContainer = SafeLightGreen,
    onSecondaryContainer = SafeGreen,
    
    error = WarningOrange,
    onError = Color.White,
    errorContainer = WarningLightRed,
    onErrorContainer = WarningOrange,
    
    background = BgWhite,
    onBackground = TextMainDark,
    surface = CardWhite,
    onSurface = TextMainDark,
)

@Composable
fun MLCChatTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // 状态栏变白，图标变黑，极其清爽
            window.statusBarColor = CardWhite.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = true
        }
    }

    MaterialTheme(
        colorScheme = GuardianColorScheme,
        typography = Typography,
        content = content
    )
}