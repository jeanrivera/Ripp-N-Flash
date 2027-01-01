@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.otaripper.android

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OtaRipperTheme(vm.themeMode, vm.fontMode, vm.accentColorHex) {
                AppRoot(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshPermissions()
    }
}

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF9D3D),
    onPrimary = Color(0xFF2A1700),
    primaryContainer = Color(0xFF4A2B00),
    onPrimaryContainer = Color(0xFFFFDDB8),
    secondary = Color(0xFFD6C3AE),
    tertiary = Color(0xFF9ED0A8),
    background = Color(0xFF10131A),
    onBackground = Color(0xFFE7E1DC),
    surface = Color(0xFF161B24),
    onSurface = Color(0xFFE7E1DC),
    surfaceVariant = Color(0xFF222A36),
    onSurfaceVariant = Color(0xFFC9C2BA),
    error = Color(0xFFFFB4AB),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB85C00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDDB8),
    onPrimaryContainer = Color(0xFF3A1E00),
    secondary = Color(0xFF6D5D4B),
    tertiary = Color(0xFF386A44),
    background = Color(0xFFFAF8F5),
    onBackground = Color(0xFF1D1B18),
    surface = Color.White,
    onSurface = Color(0xFF1D1B18),
    surfaceVariant = Color(0xFFF0EAE2),
    onSurfaceVariant = Color(0xFF4D453D),
    error = Color(0xFFBA1A1A),
)

private val AmoledColors = darkColorScheme(
    primary = Color(0xFFFF9D3D),
    onPrimary = Color(0xFF2A1700),
    primaryContainer = Color(0xFF3B2200),
    onPrimaryContainer = Color(0xFFFFDDB8),
    secondary = Color(0xFFC7C2BA),
    onSecondary = Color(0xFF302E2A),
    secondaryContainer = Color(0xFF24211D),
    onSecondaryContainer = Color(0xFFE8E0D6),
    tertiary = Color(0xFF8FE0A8),
    onTertiary = Color(0xFF06391C),
    background = Color(0xFF000000),
    onBackground = Color(0xFFE8E6E3),
    surface = Color(0xFF080808),
    onSurface = Color(0xFFE8E6E3),
    surfaceVariant = Color(0xFF151515),
    onSurfaceVariant = Color(0xFFB5BBC4),
    error = Color(0xFFFFB4AB),
    outline = Color(0xFF555B63),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF050505),
    surfaceContainer = Color(0xFF0B0B0B),
    surfaceContainerHigh = Color(0xFF121212),
    surfaceContainerHighest = Color(0xFF191919),
)

private val MidnightColors = darkColorScheme(
    primary = Color(0xFF7CC4FF),
    onPrimary = Color(0xFF00243F),
    primaryContainer = Color(0xFF0E3A5C),
    onPrimaryContainer = Color(0xFFCDE7FF),
    secondary = Color(0xFF9FB4D0),
    onSecondary = Color(0xFF0A1F33),
    secondaryContainer = Color(0xFF1A3048),
    onSecondaryContainer = Color(0xFFD6E4F7),
    tertiary = Color(0xFF9ADBB0),
    onTertiary = Color(0xFF00391F),
    background = Color(0xFF060B16),
    onBackground = Color(0xFFDDE6F5),
    surface = Color(0xFF0B1424),
    onSurface = Color(0xFFDDE6F5),
    surfaceVariant = Color(0xFF152238),
    onSurfaceVariant = Color(0xFFA9B8CF),
    error = Color(0xFFFFB4AB),
    outline = Color(0xFF4E617A),
    surfaceContainerLowest = Color(0xFF040810),
    surfaceContainerLow = Color(0xFF08101D),
    surfaceContainer = Color(0xFF0E192B),
    surfaceContainerHigh = Color(0xFF142238),
    surfaceContainerHighest = Color(0xFF1A2C46),
)

private val AccentPresets = listOf(
    "#FF9D3D", "#4F8CFF", "#34C759", "#AF52DE", "#FF453A", "#FF2D92", "#00C7BE", "#FFD60A"
)

private fun parseAccentColor(hex: String): Color? {
    val s = hex.trim().removePrefix("#")
    if (!Regex("^[0-9a-fA-F]{6}$").matches(s)) return null
    return try { Color(android.graphics.Color.parseColor("#$s")) } catch (_: Throwable) { null }
}

private fun colorToAccentHex(color: Color): String {
    val argb = android.graphics.Color.argb(
        255,
        (color.red * 255f).roundToInt().coerceIn(0, 255),
        (color.green * 255f).roundToInt().coerceIn(0, 255),
        (color.blue * 255f).roundToInt().coerceIn(0, 255)
    )
    return String.format(Locale.US, "#%06X", 0xFFFFFF and argb)
}

private fun applyAccent(base: ColorScheme, accent: Color): ColorScheme {
    val onAccent = if (accent.luminance() > 0.55f) Color(0xFF1A1A1A) else Color.White
    val container = lerp(base.surface, accent, 0.22f)
    val onContainer = if (container.luminance() > 0.55f) Color(0xFF1F1A14) else Color.White
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = container,
        onPrimaryContainer = onContainer
    )
}

val ThemeOptions = listOf(
    "system" to R.string.theme_system,
    "light" to R.string.theme_light,
    "dark" to R.string.theme_dark,
    "amoled" to R.string.theme_amoled,
    "midnight" to R.string.theme_midnight,
    "dynamic" to R.string.theme_dynamic,
)

private val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

val FontOptions = listOf(
    "jetbrains_mono" to R.string.font_jetbrains,
    "system" to R.string.font_system,
    "monospace" to R.string.font_monospace,
    "sans" to R.string.font_sans,
    "serif" to R.string.font_serif,
)

val LanguageOptions = listOf(
    "system" to R.string.lang_system,
    "en" to R.string.lang_english,
    "ru" to R.string.lang_russian,
    "es" to R.string.lang_spanish,
    "pt-BR" to R.string.lang_portuguese,
    "fr" to R.string.lang_french,
    "de" to R.string.lang_german,
    "zh-CN" to R.string.lang_chinese,
    "zh-TW" to R.string.lang_traditional_chinese,
    "ja" to R.string.lang_japanese,
    "ko" to R.string.lang_korean,
    "hi" to R.string.lang_hindi,
    "ar" to R.string.lang_arabic,
    "id" to R.string.lang_indonesian,
)

@Composable
fun OtaRipperTheme(
    themeMode: String = "system",
    fontMode: String = "jetbrains_mono",
    accentHex: String = "",
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        "light" -> false
        "dark", "amoled", "midnight" -> true
        else -> systemDark
    }
    val scheme = when (themeMode) {
        "light" -> LightColors
        "dark" -> DarkColors
        "amoled" -> AmoledColors
        "midnight" -> MidnightColors
        "dynamic" -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) DarkColors else LightColors
            }
        }
        else -> if (systemDark) DarkColors else LightColors
    }
    val accent = parseAccentColor(accentHex)
    val finalScheme = if (accent != null) applyAccent(scheme, accent) else scheme
    val family = when (fontMode) {
        "jetbrains_mono" -> JetBrainsMono
        "system" -> FontFamily.Default
        "monospace" -> FontFamily.Monospace
        "sans" -> FontFamily.SansSerif
        "serif" -> FontFamily.Serif
        else -> JetBrainsMono
    }
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family),
    )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }
    MaterialTheme(colorScheme = finalScheme, typography = typography, content = content)
}

@Composable
private fun AppRoot(vm: AppViewModel) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showAccentPicker by remember { mutableStateOf(false) }
    val notifPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            try { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) } catch (_: Throwable) {}
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text(stringResource(R.string.theme_font_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(stringResource(R.string.theme_label), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((mode, label) in ThemeOptions) {
                            FilterChip(
                                selected = vm.themeMode == mode,
                                onClick = { vm.selectThemeMode(mode) },
                                label = { Text(stringResource(label), fontSize = 12.sp) }
                            )
                        }
                    }
                    HorizontalDivider()
                    Text(stringResource(R.string.accent_label), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.accent_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccentSwatch(
                            color = null,
                            selected = vm.accentColorHex.isBlank(),
                            contentDescription = stringResource(R.string.accent_default)
                        ) { vm.selectAccentColor("") }
                        for (hex in AccentPresets) {
                            AccentSwatch(
                                color = parseAccentColor(hex) ?: MaterialTheme.colorScheme.primary,
                                selected = vm.accentColorHex.equals(hex, ignoreCase = true),
                                contentDescription = hex
                            ) { vm.selectAccentColor(hex) }
                        }
                    }
                    OutlinedButton(
                        onClick = { showAccentPicker = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Box(
                            Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(parseAccentColor(vm.accentColorHex) ?: MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.accent_custom), fontSize = 12.sp)
                    }
                    HorizontalDivider()
                    Text(stringResource(R.string.font_label), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((mode, label) in FontOptions) {
                            FilterChip(
                                selected = vm.fontMode == mode,
                                onClick = { vm.selectFontMode(mode) },
                                label = { Text(stringResource(label), fontSize = 12.sp) }
                            )
                        }
                    }
                    HorizontalDivider()
                    Text(stringResource(R.string.language_label), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((mode, label) in LanguageOptions) {
                            FilterChip(
                                selected = vm.languageMode == mode,
                                onClick = {
                                    vm.selectLanguage(mode)
                                    (context as? Activity)?.recreate()
                                },
                                label = { Text(stringResource(label), fontSize = 12.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text(stringResource(R.string.done)) }
            }
        )
    }

    if (showAccentPicker) {
        AccentPickerDialog(
            initialColor = parseAccentColor(vm.accentColorHex) ?: MaterialTheme.colorScheme.primary,
            onDismiss = { showAccentPicker = false },
            onApply = { color ->
                vm.selectAccentColor(colorToAccentHex(color))
                showAccentPicker = false
            }
        )
    }

    vm.uiMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.clearMessage() },
            title = { Text(stringResource(R.string.app_name)) },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { vm.clearMessage() }) { Text(stringResource(R.string.ok)) } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            if (vm.workingFolder.isBlank()) stringResource(R.string.no_working_folder_top)
                            else vm.workingFolder,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { showThemeDialog = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_theme),
                            contentDescription = stringResource(R.string.appearance),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    RootChip(vm.rootStatus, Modifier.padding(end = 12.dp))
                }
            )
        },
        bottomBar = {
            val navColors = NavigationBarItemDefaults.colors(
                indicatorColor = Color.Transparent
            )
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    colors = navColors,
                    icon = { NavIcon(R.drawable.ic_tab_extractor, tab == 0) },
                    label = { NavLabel(stringResource(R.string.tab_extractor)) }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    colors = navColors,
                    icon = { NavIcon(R.drawable.ic_tab_arb, tab == 1) },
                    label = { NavLabel(stringResource(R.string.tab_arb)) }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    colors = navColors,
                    icon = { NavIcon(R.drawable.ic_tab_flasher, tab == 2) },
                    label = { NavLabel(stringResource(R.string.tab_flasher)) }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    colors = navColors,
                    icon = { NavIcon(R.drawable.ic_tab_root, tab == 3) },
                    label = { NavLabel(stringResource(R.string.tab_root_patch)) }
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    colors = navColors,
                    icon = { NavIcon(R.drawable.ic_tab_about, tab == 4) },
                    label = { NavLabel(stringResource(R.string.tab_about)) }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> ExtractorScreen(vm)
                1 -> ArbScreen(vm)
                2 -> FlasherScreen(vm)
                3 -> RootPatchScreen(vm)
                else -> UpdatesScreen(vm)
            }
        }
    }
}

@Composable
private fun AccentSwatch(
    color: Color?,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(color ?: MaterialTheme.colorScheme.surfaceVariant)
            .border(if (selected) 3.dp else 1.dp, borderColor, CircleShape)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        if (color == null) {
            Text("↺", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AccentPickerDialog(
    initialColor: Color,
    onDismiss: () -> Unit,
    onApply: (Color) -> Unit,
) {
    val initialArgb = android.graphics.Color.argb(
        255,
        (initialColor.red * 255f).roundToInt().coerceIn(0, 255),
        (initialColor.green * 255f).roundToInt().coerceIn(0, 255),
        (initialColor.blue * 255f).roundToInt().coerceIn(0, 255)
    )
    val initialHsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialArgb, it) }
    }
    var hue by remember { mutableStateOf(initialHsv[0]) }
    var saturation by remember { mutableStateOf(initialHsv[1]) }
    var brightness by remember { mutableStateOf(initialHsv[2]) }
    val current = Color.hsv(hue, saturation, brightness)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.accent_picker_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(current)
                )
                Text(
                    colorToAccentHex(current),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(stringResource(R.string.accent_hue), style = MaterialTheme.typography.bodySmall)
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)
                Text(stringResource(R.string.accent_saturation), style = MaterialTheme.typography.bodySmall)
                Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..1f)
                Text(stringResource(R.string.accent_brightness), style = MaterialTheme.typography.bodySmall)
                Slider(value = brightness, onValueChange = { brightness = it }, valueRange = 0f..1f)
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(current) }) { Text(stringResource(R.string.done)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun NavLabel(text: String) {
    val minHeight = with(LocalDensity.current) { 26.sp.toDp() }
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            maxLines = 2,
            softWrap = true,
            overflow = TextOverflow.Ellipsis,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun NavIcon(icon: Int, selected: Boolean) {
    Box(
        modifier = Modifier
            .size(width = 60.dp, height = 30.dp)
            .background(
                color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                shape = RoundedCornerShape(50)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun RootChip(status: RootStatus, modifier: Modifier = Modifier) {
    val (text, bg, fg) = when (status) {
        RootStatus.GRANTED -> Triple(stringResource(R.string.root_chip_granted), Color(0xFF1E6B36), Color.White)
        RootStatus.DENIED -> Triple(stringResource(R.string.root_chip_denied), Color(0xFF5A606B), Color.White)
        RootStatus.CHECKING -> Triple(stringResource(R.string.root_chip_checking), Color(0xFF6B5A2E), Color.White)
    }
    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(50),
        modifier = modifier.semantics { contentDescription = text }
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth().alpha(alpha),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value.ifBlank { "—" },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp).weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CheckRow(
    text: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LogPanel(
    lines: List<String>,
    running: Boolean,
    onClear: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    LaunchedEffect(lines.size) {
        try { scroll.scrollTo(scroll.maxValue) } catch (_: Throwable) {}
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.log_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            if (onSave != null) TextButton(onClick = onSave) { Text(stringResource(R.string.save)) }
            if (onClear != null) TextButton(onClick = onClear) { Text(stringResource(R.string.clear)) }
        }
        if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 300.dp)
        ) {
            Box(Modifier.padding(10.dp).verticalScroll(scroll)) {
                Text(
                    if (lines.isEmpty()) stringResource(R.string.waiting_output) else lines.joinToString("\n"),
                    fontFamily = MaterialTheme.typography.bodySmall.fontFamily,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun rememberFolderLauncher(vm: AppViewModel): androidx.activity.compose.ManagedActivityResultLauncher<Uri?, Uri?> {
    val context = LocalContext.current
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val path = FileUtil.resolveWorkingFolder(uri)
            if (path != null) vm.applyWorkingFolder(path)
            else vm.showMessage(context.getString(R.string.folder_not_writable))
        }
    }
}

@Composable
private fun StorageHelperButton(vm: AppViewModel) {
    if (vm.allFilesAccess) return
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                context.startActivity(intent)
            } catch (_: Throwable) {
                try {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Throwable) {
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(stringResource(R.string.grant_all_files)) }
}

@Composable
private fun WorkingFolderCard(vm: AppViewModel) {
    val folderLauncher = rememberFolderLauncher(vm)
    LaunchedEffect(vm.workingFolder) { vm.refreshFreeSpace() }
    SectionCard(stringResource(R.string.working_folder_title)) {
        Text(
            if (vm.workingFolder.isBlank()) stringResource(R.string.working_folder_none)
            else vm.workingFolder,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (vm.workingFolder.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
            color = if (vm.workingFolder.isBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        InfoRow(
            stringResource(R.string.available_storage),
            if (vm.freeSpaceBytes > 0) stringResource(R.string.storage_free, formatBytes(vm.freeSpaceBytes)) else stringResource(R.string.unknown)
        )
        Button(
            onClick = { folderLauncher.launch(null) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (vm.workingFolder.isBlank()) stringResource(R.string.select_working_folder) else stringResource(R.string.change_working_folder)) }
        if (!vm.allFilesAccess) {
            Text(
                stringResource(R.string.all_files_needed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            StorageHelperButton(vm)
        }
    }
}

@Composable
private fun ExtractorScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pickLocalInputUri(uri)
    }
    var confirmClean by remember { mutableStateOf(false) }

    if (confirmClean) {
        AlertDialog(
            onDismissRequest = { confirmClean = false },
            title = { Text(stringResource(R.string.clean_confirm_title)) },
            text = { Text(stringResource(R.string.clean_confirm_text, vm.workingFolder)) },
            confirmButton = {
                TextButton(onClick = { confirmClean = false; vm.cleanExtracted() }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmClean = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WorkingFolderCard(vm)

        SectionCard(stringResource(R.string.ota_input)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = vm.inputMode == "local",
                    onClick = { vm.updateInputMode("local") },
                    label = { Text(stringResource(R.string.local_file)) },
                    enabled = !vm.otaripperRunning
                )
                FilterChip(
                    selected = vm.inputMode == "url",
                    onClick = { vm.updateInputMode("url") },
                    label = { Text(stringResource(R.string.url)) },
                    enabled = !vm.otaripperRunning
                )
            }
            if (vm.inputMode == "local") {
                Text(
                    if (vm.localInputDisplay.isBlank()) stringResource(R.string.no_file_selected)
                    else vm.localInputDisplay,
                    style = MaterialTheme.typography.bodySmall,

                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { fileLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = !vm.otaripperRunning,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.pick_ota)) }
            } else {
                OutlinedTextField(
                    value = vm.inputUrl,
                    onValueChange = vm::updateInputUrl,
                    label = { Text(stringResource(R.string.ota_url_hint)) },
                    singleLine = true,
                    enabled = !vm.otaripperRunning,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { vm.listPartitions() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.listPartitions() },
                    enabled = !vm.otaripperRunning && !vm.flasherRunning,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (vm.listedPartitions.isNotEmpty()) stringResource(R.string.reload_partitions) else stringResource(R.string.load_partitions),
                        fontSize = 13.sp
                    )
                }
                val noSelection = vm.listedPartitions.isNotEmpty() &&
                    vm.selectedListedPartitions.isEmpty() && vm.partitionsText.isBlank()
                Button(
                    onClick = { vm.extract() },
                    enabled = !vm.otaripperRunning && !vm.flasherRunning &&
                        vm.workingFolder.isNotBlank() && !noSelection,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (vm.listedPartitions.isNotEmpty())
                            stringResource(R.string.extract_selected, vm.selectedListedPartitions.size)
                        else stringResource(R.string.extract_all),
                        fontSize = 13.sp
                    )
                }
            }
            if (vm.otaripperRunning) {
                OutlinedButton(
                    onClick = { vm.cancelOtaripper() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.cancel)) }
            }
            if (vm.listedPartitions.isNotEmpty()) {
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.partitions_to_extract, vm.selectedListedPartitions.size, vm.listedPartitions.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.selectAllListed() }, enabled = !vm.otaripperRunning) {
                        Text(stringResource(R.string.select_all), fontSize = 12.sp)
                    }
                    TextButton(onClick = { vm.clearListedSelection() }, enabled = !vm.otaripperRunning) {
                        Text(stringResource(R.string.clear), fontSize = 12.sp)
                    }
                }
                val selectedBytes = vm.listedPartitions.filter { it.name in vm.selectedListedPartitions }.sumOf { it.bytes }
                InfoRow(stringResource(R.string.selected_size), formatBytes(selectedBytes))
                InfoRow(
                    stringResource(R.string.free_space_folder),
                    if (vm.freeSpaceBytes > 0) formatBytes(vm.freeSpaceBytes) else stringResource(R.string.unknown)
                )
                if (selectedBytes > 0 && vm.freeSpaceBytes > 0 && selectedBytes > vm.freeSpaceBytes) {
                    Text(
                        stringResource(R.string.not_enough_space, formatBytes(selectedBytes), formatBytes(vm.freeSpaceBytes)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (selectedBytes > 0 && vm.freeSpaceBytes > 0) {
                    Text(
                        stringResource(R.string.enough_space, formatBytes(vm.freeSpaceBytes - selectedBytes)),
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                for (p in vm.listedPartitions) {
                    CheckRow(
                        text = stringResource(R.string.partition_row, p.name, p.size, p.type),
                        checked = p.name in vm.selectedListedPartitions,
                        enabled = !vm.otaripperRunning
                    ) { vm.toggleListedPartition(p.name) }
                }
            } else {
                Text(
                    stringResource(R.string.pick_file_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedTextField(
                value = vm.partitionsText,
                onValueChange = vm::updatePartitionsText,
                label = {
                    Text(
                        if (vm.listedPartitions.isNotEmpty())
                            stringResource(R.string.manual_override)
                        else stringResource(R.string.manual_partitions)
                    )
                },
                singleLine = true,
                enabled = !vm.otaripperRunning,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionCard(stringResource(R.string.extraction_options)) {
            OutlinedTextField(
                value = vm.threadsText,
                onValueChange = vm::setThreads,
                label = { Text(stringResource(R.string.threads_label)) },
                singleLine = true,
                enabled = !vm.otaripperRunning,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            CheckRow(stringResource(R.string.strict_verify), vm.strictMode, !vm.otaripperRunning) { vm.setStrict(it) }
            CheckRow(stringResource(R.string.skip_verify), vm.noVerify, !vm.otaripperRunning) { vm.updateNoVerify(it) }
            CheckRow(stringResource(R.string.print_hash), vm.printHash, !vm.otaripperRunning) { vm.updatePrintHash(it) }
            CheckRow(stringResource(R.string.sanity_check), vm.sanityCheck, !vm.otaripperRunning) { vm.setSanity(it) }
            CheckRow(stringResource(R.string.show_stats), vm.showStats, !vm.otaripperRunning) { vm.updateShowStats(it) }
            OutlinedButton(
                onClick = { confirmClean = true },
                enabled = !vm.otaripperRunning && vm.workingFolder.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.clean_folders)) }
        }

        SectionCard(stringResource(R.string.extractor_log_title)) {
            LogPanel(
                lines = vm.otaripperLog,
                running = vm.otaripperRunning,
                onClear = { vm.clearOtaripperLog() },
                onSave = { vm.saveExtractorLog() }
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ArbScreen(vm: AppViewModel) {
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pickArbInputUri(uri)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(stringResource(R.string.arb_scan_title)) {
            Text(
                stringResource(R.string.arb_scan_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(R.string.arb_scan_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            Text(
                stringResource(R.string.arb_credit_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = vm.arbInput,
                onValueChange = vm::updateArbInput,
                label = { Text(stringResource(R.string.file_path_or_url)) },
                enabled = !vm.arbRunning,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { fileLauncher.launch(arrayOf("*/*")) },
                    enabled = !vm.arbRunning,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.pick_file)) }
                Button(
                    onClick = { vm.runArbScan() },
                    enabled = !vm.arbRunning && vm.arbInput.isNotBlank() && !vm.otaripperRunning && !vm.flasherRunning,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.scan)) }
            }
            if (vm.arbRunning) {
                OutlinedButton(onClick = { vm.cancelArbScan() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
            }
        }
        SectionCard(stringResource(R.string.this_device_arb)) {
            InfoRow(
                stringResource(R.string.root_access),
                when (vm.rootStatus) {
                    RootStatus.GRANTED -> stringResource(R.string.granted)
                    RootStatus.DENIED -> stringResource(R.string.not_granted)
                    RootStatus.CHECKING -> stringResource(R.string.checking)
                }
            )
            Text(
                stringResource(R.string.device_arb_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (vm.rootStatus != RootStatus.GRANTED) {
                Text(
                    stringResource(R.string.ksu_root_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(
                    onClick = { vm.refreshRoot() },
                    enabled = !vm.arbRunning,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.grant_recheck_root)) }
            }
            Button(
                onClick = { vm.scanDeviceArb() },
                enabled = vm.rootStatus == RootStatus.GRANTED && !vm.arbRunning && !vm.otaripperRunning && !vm.flasherRunning,
                modifier = Modifier.fillMaxWidth().alpha(if (vm.rootStatus == RootStatus.GRANTED) 1f else 0.38f)
            ) { Text(stringResource(R.string.check_device_arb)) }
            vm.deviceArbSummary?.let { summary ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.current_device_arb), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(summary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        vm.deviceArbDetails?.let { det ->
                            Text(det, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
            if (vm.deviceKernelArbDetected == true) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.kernel_arb_detected_title),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            stringResource(R.string.kernel_arb_detected_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        vm.deviceKernelArbEvidence?.let { ev ->
                            Text(
                                stringResource(R.string.kernel_arb_evidence, ev),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            } else if (vm.deviceKernelArbDetected == false) {
                Text(
                    stringResource(R.string.kernel_arb_not_detected),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionCard(stringResource(R.string.result)) {
            LogPanel(
                lines = vm.arbLog,
                running = vm.arbRunning,
                onClear = { vm.clearArbLog() }
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}


@Composable
private fun UpdatesScreen(vm: AppViewModel) {
    LaunchedEffect(Unit) { vm.refreshUpdateInfo() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(stringResource(R.string.about_title)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    painter = painterResource(R.drawable.ic_logo),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.about_desc, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider()
            Text(stringResource(R.string.special_thanks), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.credit_panz), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.credit_jonas), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text(stringResource(R.string.credits), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.credit_otaripper), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.credit_arb_checker), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.credit_ak3_sync), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.credit_kernelflasher), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.credit_anykernel), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.credit_components), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text(stringResource(R.string.credit_root_solutions_title), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.credit_root_live_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(stringResource(R.string.credit_root_solutions), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text(
                stringResource(R.string.built_with),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard(stringResource(R.string.versions)) {
            InfoRow(stringResource(R.string.app_version_label), stringResource(R.string.version_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
            InfoRow(stringResource(R.string.otaripper_engine), stringResource(R.string.otaripper_engine_value))
            InfoRow(stringResource(R.string.kf_helpers), vm.helperStatus.ifBlank { "…" })
            Text(
                stringResource(R.string.versions_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard(stringResource(R.string.update_helpers_title)) {
            Text(
                stringResource(R.string.update_helpers_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { vm.updateKernelFlasherHelpers() },
                enabled = !vm.updateRunning,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.update_helpers_button)) }
            OutlinedButton(
                onClick = { vm.restoreBundledHelpers() },
                enabled = !vm.updateRunning,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.restore_helpers)) }
        }

        SectionCard(stringResource(R.string.update_apk_title)) {
            Text(
                stringResource(R.string.update_apk_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = vm.apkUpdateSource,
                onValueChange = vm::updateApkSource,
                label = { Text(stringResource(R.string.update_apk_source)) },
                singleLine = true,
                enabled = !vm.updateRunning,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { vm.downloadAndInstallApkUpdate() },
                enabled = !vm.updateRunning && vm.apkUpdateSource.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.update_apk_button)) }
        }

        SectionCard(stringResource(R.string.update_log_title)) {
            LogPanel(
                lines = vm.updateLog,
                running = vm.updateRunning,
                onClear = { vm.clearUpdateLog() }
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

private data class PendingAk3(val uri: Uri, val useMkbootfs: Boolean)
private data class PendingImage(val partition: String, val uri: Uri)

@Composable
private fun RootPatchScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val rootGranted = vm.rootStatus == RootStatus.GRANTED
    val controlsEnabled = rootGranted && !vm.flasherRunning && !vm.flasherRefreshing
    val defaultLower = stringResource(R.string.default_lower)
    val slotDisplay = if (vm.selectedSlotSuffix.isEmpty()) defaultLower else vm.selectedSlotSuffix
    val autoBackupOnOff = stringResource(if (vm.autoBackupBeforeFlash) R.string.on else R.string.off)
    val flasherWorkingMsg = stringResource(R.string.flasher_working_msg)
    val slot = vm.currentSlot()
    val details = vm.deviceDetails
    val rootSolution = vm.rootSolution
    val rootChannel = vm.rootChannel
    var confirmRootMode by remember { mutableStateOf<String?>(null) }
    val rootImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pickRootImageUri(uri)
    }

    val availableBootParts = slot?.availablePartitions?.map { it.name }
        ?.filter { it in listOf("boot", "init_boot", "vendor_boot", "vendor_kernel_boot") } ?: emptyList()
    val allowedRootParts = availableBootParts.filter { p ->
        when (rootSolution.kind) {
            RootPatchKind.APATCH -> p == "boot"
            else -> true
        }
    }
    val defaultRootPart = when {
        rootSolution.kind == RootPatchKind.APATCH -> "boot"
        "init_boot" in allowedRootParts -> "init_boot"
        "boot" in allowedRootParts -> "boot"
        allowedRootParts.isNotEmpty() -> allowedRootParts.first()
        else -> "boot"
    }
    val selectedDevicePart = vm.rootTargetPartition.takeIf { it in allowedRootParts } ?: defaultRootPart
    val sourceIsFile = vm.rootImageSource == "file"
    val sourcePart = if (sourceIsFile) vm.rootSourcePartition.ifBlank { "boot" } else selectedDevicePart
    val sourceKmi = if (sourceIsFile) vm.rootKmiManual.ifBlank { vm.rootFileKmi } else vm.rootKmi
    val fileReady = !sourceIsFile || (vm.rootSourceImagePath != null && vm.rootSourcePartition in listOf("boot", "init_boot", "vendor_boot", "vendor_kernel_boot") && !vm.rootFileProbing)
    val fileKmiMissing = sourceIsFile && rootSolution.kind == RootPatchKind.KSU && sourceKmi.isBlank()
    val apatchFileBad = sourceIsFile && rootSolution.kind == RootPatchKind.APATCH && sourcePart != "boot"
    val canStartPatch = controlsEnabled && if (sourceIsFile) fileReady && !fileKmiMissing && !apatchFileBad && details != null else allowedRootParts.isNotEmpty()

    confirmRootMode?.let { mode ->
        val willFlash = mode == "flash"
        AlertDialog(
            onDismissRequest = { confirmRootMode = null },
            title = {
                Text(stringResource(if (willFlash) R.string.confirm_root_patch_title else R.string.confirm_root_patch_only_title))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(
                            if (willFlash) R.string.confirm_root_patch_text else R.string.confirm_root_patch_only_text,
                            rootSolution.displayName,
                            RootPatcher.channelLabel(context, rootSolution, rootChannel),
                            sourcePart,
                            slotDisplay
                        )
                    )
                    if (sourceIsFile && vm.rootSourceImageName.isNotBlank()) {
                        Text(stringResource(R.string.root_selected_image, vm.rootSourceImageName), style = MaterialTheme.typography.bodySmall)
                    }
                    if (rootSolution.kind == RootPatchKind.KSU && sourceKmi.isNotBlank()) {
                        Text(stringResource(R.string.root_patch_kmi, sourceKmi), style = MaterialTheme.typography.bodySmall)
                    }
                    if (willFlash) {
                        Text(stringResource(R.string.auto_backup_state, autoBackupOnOff), style = MaterialTheme.typography.bodySmall)
                        if (details?.isAb == true && vm.selectedSlotSuffix == details.slotSuffix) {
                            Text(stringResource(R.string.warn_active_slot), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text(stringResource(R.string.root_patch_save_folder_note, rootSolution.folderName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                    if (rootChannel == RootChannel.DEV_CI) {
                        Text(stringResource(R.string.github_token_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRootMode = null
                    vm.patchBootWithRoot(sourcePart, willFlash)
                }) {
                    Text(stringResource(if (willFlash) R.string.root_patch_button else R.string.root_patch_only_button))
                }
            },
            dismissButton = { TextButton(onClick = { confirmRootMode = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { RootPatchBanner(vm) }

        item { WorkingFolderCard(vm) }

        val gatedAlpha = if (rootGranted) 1f else 0.38f

        item {
            SectionCard(stringResource(R.string.slot_target_title), alpha = gatedAlpha) {
                if (details != null) {
                    InfoRow(stringResource(R.string.model), details.model)
                    InfoRow(stringResource(R.string.slot_suffix), details.slotSuffix.ifEmpty { stringResource(R.string.non_ab) })
                    val slotA = stringResource(R.string.slot_a)
                    val slotB = stringResource(R.string.slot_b)
                    val defaultSlot = stringResource(R.string.default_slot)
                    val activeSuffix = stringResource(R.string.active_suffix)
                    val slots = if (details.isAb) listOf("_a" to slotA, "_b" to slotB) else listOf("" to defaultSlot)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for ((suffix, label) in slots) {
                            val selected = vm.selectedSlotSuffix == suffix
                            val isActive = details.slotSuffix == suffix
                            val pad = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                            if (selected) {
                                Button(
                                    onClick = { vm.selectSlot(suffix) },
                                    enabled = rootGranted && !vm.flasherRunning,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    contentPadding = pad
                                ) {
                                    Text(
                                        label + if (isActive) activeSuffix else "",
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        softWrap = true,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { vm.selectSlot(suffix) },
                                    enabled = rootGranted && !vm.flasherRunning,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    contentPadding = pad
                                ) {
                                    Text(
                                        label + if (isActive) activeSuffix else "",
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        softWrap = true,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    if (details.isAb && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text(stringResource(R.string.target_active_warn), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else if (details.isAb) {
                        Text(stringResource(R.string.target_inactive_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                } else {
                    Text(
                        if (!rootGranted) stringResource(R.string.root_required_details) else stringResource(R.string.no_device_data),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { vm.refreshFlasher() },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.refresh_device_info)) }
            }
        }

        item {
            SectionCard(stringResource(R.string.root_patch_title), alpha = gatedAlpha) {
                Text(stringResource(R.string.root_patch_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!sourceIsFile && vm.rootKmi.isNotBlank()) {
                    Text(stringResource(R.string.root_patch_kmi, vm.rootKmi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
                if (vm.rootOnlineInfo.isNotBlank() || vm.rootOnlineChecking) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vm.rootOnlineChecking) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        }
                        Text(
                            vm.rootOnlineInfo,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { vm.refreshRootOnlineInfo(force = true) },
                            enabled = controlsEnabled && !vm.rootOnlineChecking,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text(stringResource(R.string.refresh), fontSize = 12.sp) }
                    }
                }
                Text(stringResource(R.string.root_source_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val sourceOptions = listOf("device" to R.string.root_source_device, "file" to R.string.root_source_file)
                    for ((src, labelRes) in sourceOptions) {
                        val isSelected = vm.rootImageSource == src
                        val pad = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        if (isSelected) {
                            Button(
                                onClick = { vm.selectRootImageSource(src) },
                                enabled = controlsEnabled,
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                contentPadding = pad
                            ) {
                                Text(
                                    stringResource(labelRes),
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    maxLines = 2,
                                    softWrap = true,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { vm.selectRootImageSource(src) },
                                enabled = controlsEnabled,
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                contentPadding = pad
                            ) {
                                Text(
                                    stringResource(labelRes),
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    maxLines = 2,
                                    softWrap = true,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                if (sourceIsFile) {
                    Button(
                        onClick = { rootImageLauncher.launch(arrayOf("*/*")) },
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(if (vm.rootSourceImagePath == null) R.string.root_pick_image else R.string.root_change_image)) }
                    if (vm.rootFileProbing) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.root_image_probing), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (vm.rootSourceImageName.isNotBlank() && !vm.rootFileProbing) {
                        Text(stringResource(R.string.root_selected_image, vm.rootSourceImageName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        Text(stringResource(R.string.root_detected_partition, vm.rootSourcePartition), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        if (vm.rootSourceIsVendor) {
                            Text(stringResource(R.string.root_partition_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                for (vp in listOf("vendor_boot", "vendor_kernel_boot")) {
                                    val isSelected = vm.rootSourcePartition == vp
                                    val pad = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                                    if (isSelected) {
                                        Button(
                                            onClick = { vm.selectRootSourcePartition(vp) },
                                            enabled = controlsEnabled,
                                            contentPadding = pad
                                        ) { Text(vp, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, softWrap = true, textAlign = TextAlign.Center) }
                                    } else {
                                        OutlinedButton(
                                            onClick = { vm.selectRootSourcePartition(vp) },
                                            enabled = controlsEnabled,
                                            contentPadding = pad
                                        ) { Text(vp, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2, softWrap = true, textAlign = TextAlign.Center) }
                                    }
                                }
                            }
                            Text(stringResource(R.string.root_vendor_boot_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                        if (rootSolution.kind == RootPatchKind.KSU) {
                            Text(stringResource(R.string.root_kmi_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Box {
                                var kmiMenu by remember { mutableStateOf(false) }
                                OutlinedButton(
                                    onClick = { kmiMenu = true },
                                    enabled = controlsEnabled,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val kmiLabel = when {
                                        vm.rootKmiManual.isNotBlank() -> vm.rootKmiManual
                                        vm.rootFileKmi.isNotBlank() -> stringResource(R.string.root_kmi_auto, vm.rootFileKmi)
                                        else -> stringResource(R.string.root_kmi_auto_unknown)
                                    }
                                    Text(kmiLabel, modifier = Modifier.weight(1f), maxLines = 2, softWrap = true, lineHeight = 18.sp, overflow = TextOverflow.Ellipsis)
                                    Text("▾")
                                }
                                DropdownMenu(expanded = kmiMenu, onDismissRequest = { kmiMenu = false }) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (vm.rootFileKmi.isNotBlank()) stringResource(R.string.root_kmi_auto, vm.rootFileKmi)
                                                else stringResource(R.string.root_kmi_auto_unknown)
                                            )
                                        },
                                        onClick = { vm.selectRootKmi(""); kmiMenu = false },
                                        enabled = controlsEnabled && vm.rootFileKmi.isNotBlank()
                                    )
                                    for (k in RootPatcher.knownKmis) {
                                        DropdownMenuItem(
                                            text = { Text(k) },
                                            onClick = { vm.selectRootKmi(k); kmiMenu = false },
                                            enabled = controlsEnabled
                                        )
                                    }
                                }
                            }
                            if (vm.rootFileKmi.isNotBlank() && vm.rootKmiManual.isBlank()) {
                                Text(stringResource(R.string.root_detected_kmi, vm.rootFileKmi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                            } else if (sourceKmi.isBlank()) {
                                Text(stringResource(R.string.root_kmi_select_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (apatchFileBad) {
                            Text(stringResource(R.string.root_patch_requires_boot), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Text(stringResource(R.string.root_source_file_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(stringResource(R.string.root_solution_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Box {
                    var solutionMenu by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = { solutionMenu = true },
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(rootSolution.displayName, modifier = Modifier.weight(1f), maxLines = 2, softWrap = true, lineHeight = 18.sp, overflow = TextOverflow.Ellipsis)
                        Text("▾")
                    }
                    DropdownMenu(expanded = solutionMenu, onDismissRequest = { solutionMenu = false }) {
                        for (sol in RootSolutionCatalog.all) {
                            DropdownMenuItem(
                                text = { Text(sol.displayName) },
                                onClick = { vm.selectRootSolution(sol.id); solutionMenu = false },
                                enabled = controlsEnabled
                            )
                        }
                    }
                }
                Text(stringResource(R.string.root_channel_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Box {
                    var channelMenu by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = { channelMenu = true },
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            RootPatcher.channelLabel(context, rootSolution, rootChannel),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            softWrap = true,
                            lineHeight = 18.sp,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text("▾")
                    }
                    DropdownMenu(expanded = channelMenu, onDismissRequest = { channelMenu = false }) {
                        for (ch in rootSolution.channels) {
                            DropdownMenuItem(
                                text = { Text(RootPatcher.channelLabel(context, rootSolution, ch)) },
                                onClick = { vm.selectRootChannel(ch); channelMenu = false },
                                enabled = controlsEnabled
                            )
                        }
                    }
                }
                if (!sourceIsFile) {
                    Text(stringResource(R.string.root_partition_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    if (allowedRootParts.isEmpty()) {
                        Text(stringResource(R.string.msg_root_partition_unavailable), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            for (p in allowedRootParts) {
                                val isSelected = p == selectedDevicePart
                                val pad = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                                if (isSelected) {
                                    Button(
                                        onClick = { vm.selectRootPartition(p) },
                                        enabled = controlsEnabled,
                                        contentPadding = pad
                                    ) {
                                        Text(
                                            p,
                                            fontSize = 12.sp,
                                            lineHeight = 14.sp,
                                            maxLines = 2,
                                            softWrap = true,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { vm.selectRootPartition(p) },
                                        enabled = controlsEnabled,
                                        contentPadding = pad
                                    ) {
                                        Text(
                                            p,
                                            fontSize = 12.sp,
                                            lineHeight = 14.sp,
                                            maxLines = 2,
                                            softWrap = true,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (rootSolution.kind == RootPatchKind.APATCH) {
                    Text(stringResource(R.string.root_patch_requires_boot), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    OutlinedTextField(
                        value = vm.apatchSuperkey,
                        onValueChange = vm::updateApatchSuperkey,
                        label = { Text(stringResource(R.string.apatch_superkey_label)) },
                        singleLine = true,
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(stringResource(R.string.apatch_superkey_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (rootChannel == RootChannel.DEV_CI) {
                    OutlinedTextField(
                        value = vm.githubToken,
                        onValueChange = vm::updateGithubToken,
                        label = { Text(stringResource(R.string.github_token_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(stringResource(R.string.github_token_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (vm.githubToken.isNotBlank()) {
                        TextButton(
                            onClick = { vm.clearGithubToken() },
                            enabled = controlsEnabled,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text(stringResource(R.string.clear), fontSize = 12.sp) }
                    }
                }
                Button(
                    onClick = { confirmRootMode = "flash" },
                    enabled = canStartPatch,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.root_patch_button)) }
                OutlinedButton(
                    onClick = { confirmRootMode = "only" },
                    enabled = canStartPatch && vm.workingFolder.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.root_patch_only_button)) }
                Text(
                    stringResource(R.string.root_patch_save_folder_note, rootSolution.folderName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                OutlinedButton(
                    onClick = { vm.downloadAndInstallManagerApk() },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.root_manager_install_button)) }
                Text(
                    stringResource(R.string.root_manager_install_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            SectionCard(stringResource(R.string.root_patch_log), alpha = gatedAlpha) {
                vm.flasherResult?.let { res ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(res, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { vm.clearFlasherResult() }) { Text(stringResource(R.string.dismiss)) }
                        }
                    }
                }
                if (vm.flasherRunning) {
                    OutlinedButton(
                        onClick = { vm.showMessage(flasherWorkingMsg) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.working_root)) }
                }
                LogPanel(
                    lines = vm.flasherLog,
                    running = vm.flasherRefreshing || vm.flasherRunning,
                    onClear = { vm.clearFlasherLog() }
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun RootPatchBanner(vm: AppViewModel) {
    val status = vm.rootStatus
    val container = when (status) {
        RootStatus.GRANTED -> MaterialTheme.colorScheme.primaryContainer
        RootStatus.DENIED -> MaterialTheme.colorScheme.surfaceVariant
        RootStatus.CHECKING -> MaterialTheme.colorScheme.surfaceVariant
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                RootStatus.GRANTED -> {
                    Text(stringResource(R.string.root_granted_title), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.root_patch_granted_desc), style = MaterialTheme.typography.bodySmall)
                }
                RootStatus.CHECKING -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.root_checking), fontWeight = FontWeight.SemiBold)
                    }
                }
                RootStatus.DENIED -> {
                    Text(stringResource(R.string.root_locked_title), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.root_patch_locked_desc), style = MaterialTheme.typography.bodySmall)
                    Text(
                        stringResource(R.string.root_denied_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { vm.refreshRoot() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.grant_recheck_root))
                    }
                }
            }
        }
    }
}

@Composable
private fun FlasherScreen(vm: AppViewModel) {
    val rootGranted = vm.rootStatus == RootStatus.GRANTED
    val controlsEnabled = rootGranted && !vm.flasherRunning && !vm.flasherRefreshing
    val defaultLower = stringResource(R.string.default_lower)
    val slotDisplay = if (vm.selectedSlotSuffix.isEmpty()) defaultLower else vm.selectedSlotSuffix
    val autoBackupOnOff = stringResource(if (vm.autoBackupBeforeFlash) R.string.on else R.string.off)
    val flasherWorkingMsg = stringResource(R.string.flasher_working_msg)

    var pendingAk3 by remember { mutableStateOf<PendingAk3?>(null) }
    var ak3RepoInput by remember { mutableStateOf("") }
    var ak3Filter by remember { mutableStateOf("") }
    var pendingImage by remember { mutableStateOf<PendingImage?>(null) }
    var pendingKsuUri by remember { mutableStateOf<Uri?>(null) }
    var pendingBackupFlash by remember { mutableStateOf<BackupInfo?>(null) }
    var restoreTarget by remember { mutableStateOf<BackupInfo?>(null) }
    var restoreSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteTarget by remember { mutableStateOf<BackupInfo?>(null) }
    var rebootTarget by remember { mutableStateOf<String?>(null) }
    var pendingPartition by remember { mutableStateOf<String?>(null) }
    var backupSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lastSlotKeyForBackup by remember { mutableStateOf("") }

    val folderLauncher = rememberFolderLauncher(vm)
    val ak3Launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingAk3 = PendingAk3(uri, false)
    }
    val ak3MkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingAk3 = PendingAk3(uri, true)
    }
    val ksuLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingKsuUri = uri
    }
    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val part = pendingPartition
        if (uri != null && part != null) pendingImage = PendingImage(part, uri)
    }

    val slot = vm.currentSlot()
    val details = vm.deviceDetails

    LaunchedEffect(vm.selectedSlotSuffix, slot?.availablePartitions) {
        val key = vm.selectedSlotSuffix + "|" + (slot?.availablePartitions?.joinToString(",") { it.name } ?: "")
        if (key != lastSlotKeyForBackup) {
            lastSlotKeyForBackup = key
            backupSelection = slot?.availablePartitions?.map { it.name }?.toSet() ?: emptySet()
        }
    }

    // Confirmation dialogs
    pendingAk3?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingAk3 = null },
            title = { Text(stringResource(R.string.confirm_ak3_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.confirm_ak3_text, slotDisplay))
                    Text(stringResource(if (p.useMkbootfs) R.string.mode_mkbootfs else R.string.mode_standard))
                    Text(stringResource(R.string.auto_backup_state, autoBackupOnOff))
                    if (details?.isAb == true && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text(stringResource(R.string.warn_active_slot), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { val x = p; pendingAk3 = null; vm.flashAk3Uri(x.uri, x.useMkbootfs) }) { Text(stringResource(R.string.flash)) }
            },
            dismissButton = { TextButton(onClick = { pendingAk3 = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    vm.pendingAk3SyncFlash?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.cancelPendingAk3SyncFlash() },
            title = { Text(stringResource(R.string.confirm_ak3_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.confirm_ak3_text, slotDisplay))
                    Text(stringResource(R.string.ak3_sync_source, "${p.asset.repo} • ${p.asset.name}"))
                    Text(
                        if (p.verified) stringResource(R.string.ak3_sync_sha_verified, p.sha256 ?: "")
                        else stringResource(R.string.ak3_sync_no_digest)
                    )
                    Text(stringResource(R.string.mode_standard))
                    Text(stringResource(R.string.auto_backup_state, autoBackupOnOff))
                    if (details?.isAb == true && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text(stringResource(R.string.warn_active_slot), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.confirmAk3SyncFlash() }) { Text(stringResource(R.string.flash)) }
            },
            dismissButton = {
                TextButton(onClick = { vm.cancelPendingAk3SyncFlash() }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    pendingImage?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingImage = null },
            title = { Text(stringResource(R.string.confirm_image_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.confirm_image_text, p.partition, slotDisplay))
                    Text(stringResource(R.string.auto_backup_state, autoBackupOnOff))
                    if (details?.isAb == true && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text(stringResource(R.string.warn_active_slot), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { val x = p; pendingImage = null; vm.flashImageUri(x.partition, x.uri) }) { Text(stringResource(R.string.flash)) }
            },
            dismissButton = { TextButton(onClick = { pendingImage = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    pendingKsuUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingKsuUri = null },
            title = { Text(stringResource(R.string.confirm_ksu_title)) },
            text = { Text(stringResource(R.string.confirm_ksu_text, slotDisplay)) },
            confirmButton = {
                TextButton(onClick = { pendingKsuUri = null; vm.flashKsuDriverUri(uri) }) { Text(stringResource(R.string.flash)) }
            },
            dismissButton = { TextButton(onClick = { pendingKsuUri = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    pendingBackupFlash?.let { b ->
        AlertDialog(
            onDismissRequest = { pendingBackupFlash = null },
            title = { Text(stringResource(R.string.confirm_ak3_backup_title)) },
            text = { Text(stringResource(R.string.confirm_ak3_backup_text, b.filename ?: "ak3.zip", b.name, slotDisplay)) },
            confirmButton = {
                TextButton(onClick = { val x = b; pendingBackupFlash = null; vm.flashAk3FromBackup(x) }) { Text(stringResource(R.string.flash)) }
            },
            dismissButton = { TextButton(onClick = { pendingBackupFlash = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    restoreTarget?.let { b ->
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            title = { Text(stringResource(R.string.restore_backup_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.restore_backup_text, b.name, slotDisplay))
                    for (p in FlasherManager.partitionNames) {
                        if (b.hashes.containsKey(p)) {
                            CheckRow(p, p in restoreSelection) {
                                restoreSelection = if (it) restoreSelection + p else restoreSelection - p
                            }
                        }
                    }
                    Text(stringResource(R.string.hashes_verified_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { val x = b; val s = restoreSelection; restoreTarget = null; vm.restoreBackup(x, s) }, enabled = restoreSelection.isNotEmpty()) { Text(stringResource(R.string.restore)) }
            },
            dismissButton = { TextButton(onClick = { restoreTarget = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    deleteTarget?.let { b ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete_backup_title)) },
            text = { Text(stringResource(R.string.delete_backup_text, b.name)) },
            confirmButton = {
                TextButton(onClick = { deleteTarget = null; vm.deleteBackup(b) }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    rebootTarget?.let { dest ->
        AlertDialog(
            onDismissRequest = { rebootTarget = null },
            title = { Text(stringResource(R.string.reboot_title)) },
            text = { Text(stringResource(R.string.reboot_to, rebootDestLabel(dest))) },
            confirmButton = {
                TextButton(onClick = { rebootTarget = null; vm.reboot(dest) }) { Text(stringResource(R.string.reboot)) }
            },
            dismissButton = { TextButton(onClick = { rebootTarget = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { FlasherRootBanner(vm) }

        item {
            WorkingFolderCard(vm)
        }

        // Everything below is greyed out/disabled until root is confirmed.
        val gatedAlpha = if (rootGranted) 1f else 0.38f

        item {
            SectionCard(stringResource(R.string.device_title), alpha = gatedAlpha) {
                if (vm.flasherRefreshing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.inspecting), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (details != null) {
                    InfoRow(stringResource(R.string.model), details.model)
                    InfoRow(stringResource(R.string.build_number), details.buildNumber)
                    InfoRow(stringResource(R.string.kernel_version), details.kernelVersion)
                    InfoRow(stringResource(R.string.slot_suffix), details.slotSuffix.ifEmpty { stringResource(R.string.non_ab) })
                    InfoRow(stringResource(R.string.hal_version), details.halInfo)
                    InfoRow(stringResource(R.string.susfs_version), details.susfsVersion)
                    InfoRow(stringResource(R.string.ramoops_available), if (details.hasRamoops) stringResource(R.string.yes) else stringResource(R.string.no))
                } else {
                    Text(
                        if (!rootGranted) stringResource(R.string.root_required_details)
                        else stringResource(R.string.no_device_data),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { vm.refreshFlasher() },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.refresh_device_info)) }
            }
        }

        item {
            SectionCard(stringResource(R.string.slot_target_title), alpha = gatedAlpha) {
                if (details != null) {
                    val slotA = stringResource(R.string.slot_a)
                    val slotB = stringResource(R.string.slot_b)
                    val defaultSlot = stringResource(R.string.default_slot)
                    val activeSuffix = stringResource(R.string.active_suffix)
                    val slots = if (details.isAb) listOf("_a" to slotA, "_b" to slotB) else listOf("" to defaultSlot)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for ((suffix, label) in slots) {
                            val selected = vm.selectedSlotSuffix == suffix
                            val isActive = details.slotSuffix == suffix
                            val base = Modifier.weight(1f).heightIn(min = 52.dp)
                            if (selected) {
                                Button(
                                    onClick = { vm.selectSlot(suffix) },
                                    enabled = rootGranted && !vm.flasherRunning,
                                    modifier = base,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        label + if (isActive) activeSuffix else "",
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        softWrap = true,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { vm.selectSlot(suffix) },
                                    enabled = rootGranted && !vm.flasherRunning,
                                    modifier = base,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        label + if (isActive) activeSuffix else "",
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        softWrap = true,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    if (details.isAb && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text(
                            stringResource(R.string.target_active_warn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (details.isAb && vm.selectedSlotSuffix != details.slotSuffix) {
                        Text(
                            stringResource(R.string.target_inactive_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                if (slot != null) {
                    HorizontalDivider()
                    val slotLine = slot.suffix.ifEmpty { defaultLower } +
                        stringResource(if (slot.isActive) R.string.active_paren else R.string.inactive_paren)
                    InfoRow(stringResource(R.string.slot_label), slotLine)
                    slot.unbootable?.let { InfoRow(stringResource(R.string.unbootable), if (it) stringResource(R.string.yes) else stringResource(R.string.no)) }
                    slot.successful?.let { InfoRow(stringResource(R.string.marked_successful), if (it) stringResource(R.string.yes) else stringResource(R.string.no)) }
                    InfoRow(stringResource(R.string.boot_format), slot.bootFmt ?: "")
                    InfoRow(stringResource(R.string.header_version), slot.headerVersion ?: "")
                    InfoRow(stringResource(R.string.kernel_fmt), slot.bootFmt ?: "")
                    InfoRow(stringResource(R.string.ramdisk_fmt), slot.ramdiskFmt ?: "")
                    InfoRow(stringResource(R.string.ramdisk_location), slot.ramdiskLocation ?: "")
                    InfoRow(stringResource(R.string.boot_sha1), slot.bootSha1 ?: "")
                    InfoRow(stringResource(R.string.slot_kernel_version), slot.kernelVersion ?: "")
                    InfoRow(
                        stringResource(R.string.vendor_dlkm),
                        if (!slot.hasVendorDlkm) stringResource(R.string.not_found)
                        else if (slot.vendorDlkmMounted) stringResource(R.string.mounted)
                        else if (slot.vendorDlkmMapped) stringResource(R.string.mapped_unmounted)
                        else stringResource(R.string.unmapped)
                    )
                    slot.error?.let { Text(stringResource(R.string.slot_error, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                } else if (rootGranted && !vm.flasherRefreshing) {
                    Text(stringResource(R.string.no_slot_details), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.flash_title), alpha = gatedAlpha) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.auto_backup), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.auto_backup_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = vm.autoBackupBeforeFlash,
                        onCheckedChange = { vm.setAutoBackup(it) },
                        enabled = rootGranted && !vm.flasherRunning
                    )
                }
                Button(
                    onClick = { ak3Launcher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.flash_ak3)) }
                OutlinedButton(
                    onClick = { ak3MkLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.flash_ak3_mkbootfs)) }
                OutlinedButton(
                    onClick = { ksuLauncher.launch(arrayOf("*/*")) },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.flash_ksu)) }
                HorizontalDivider()
                Text(stringResource(R.string.flash_part_image_slot, slotDisplay), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (slot != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (p in slot.availablePartitions) {
                            OutlinedButton(
                                onClick = {
                                    pendingPartition = p.name
                                    imageLauncher.launch(arrayOf("*/*"))
                                },
                                enabled = controlsEnabled,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) { Text(p.name, fontSize = 12.sp) }
                        }
                    }
                } else {
                    Text(stringResource(R.string.partition_list_unavailable), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.ak3_sync_title), alpha = gatedAlpha) {
                Text(
                    stringResource(R.string.ak3_sync_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.ak3_sync_token_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = ak3RepoInput,
                    onValueChange = { ak3RepoInput = it },
                    label = { Text(stringResource(R.string.ak3_sync_repo_hint)) },
                    enabled = rootGranted && !vm.flasherRunning && !vm.ak3Syncing && vm.ak3DownloadingId == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        vm.addAk3Repo(ak3RepoInput)
                        ak3RepoInput = ""
                    },
                    enabled = rootGranted && ak3RepoInput.isNotBlank() && !vm.flasherRunning && !vm.ak3Syncing && vm.ak3DownloadingId == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.ak3_sync_add_repo)) }
                if (vm.ak3SyncRepos.isEmpty()) {
                    Text(
                        stringResource(R.string.ak3_sync_repos_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    for (repo in vm.ak3SyncRepos) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(repo, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                onClick = { vm.removeAk3Repo(repo) },
                                enabled = rootGranted && !vm.flasherRunning && !vm.ak3Syncing && vm.ak3DownloadingId == null
                            ) { Text(stringResource(R.string.remove)) }
                        }
                    }
                    OutlinedButton(
                        onClick = { vm.refreshAk3Sync() },
                        enabled = rootGranted && !vm.flasherRunning && !vm.ak3Syncing && vm.ak3DownloadingId == null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.ak3_sync_refresh)) }
                }
                if (vm.ak3SyncAssets.size > 6) {
                    OutlinedTextField(
                        value = ak3Filter,
                        onValueChange = { ak3Filter = it },
                        label = { Text(stringResource(R.string.ak3_sync_filter_hint)) },
                        enabled = rootGranted && !vm.flasherRunning && vm.ak3DownloadingId == null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (vm.ak3Syncing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(vm.ak3SyncStatus, style = MaterialTheme.typography.bodySmall)
                    }
                } else if (vm.ak3SyncStatus.isNotBlank()) {
                    Text(vm.ak3SyncStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (vm.ak3DownloadingId != null && vm.ak3DownloadStatus.isNotBlank()) {
                    Text(vm.ak3DownloadStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                for ((repo, err) in vm.ak3SyncErrors) {
                    Text("$repo: $err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (vm.ak3SyncRepos.isNotEmpty() && !vm.ak3Syncing && vm.ak3SyncAssets.isEmpty() && vm.ak3SyncErrors.isEmpty()) {
                    Text(
                        stringResource(R.string.ak3_sync_no_assets),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val query = ak3Filter.trim()
                val visibleAssets = if (query.isBlank()) vm.ak3SyncAssets else vm.ak3SyncAssets.filter {
                    it.repo.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true) ||
                        it.title.contains(query, ignoreCase = true) || it.subtitle.contains(query, ignoreCase = true)
                }
                for (asset in visibleAssets) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val kindLabel = if (asset.kind == "release") stringResource(R.string.channel_release) else "CI"
                            Text("${asset.repo} • $kindLabel ${asset.title}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            if (asset.subtitle.isNotBlank()) {
                                Text(asset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(asset.name, style = MaterialTheme.typography.bodySmall)
                            val digestText = if (asset.digest != null) stringResource(R.string.ak3_sync_digest_ok) else stringResource(R.string.ak3_sync_no_digest_short)
                            Text("${formatBytes(asset.sizeBytes)} • $digestText", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { vm.downloadAk3Asset(asset, false) },
                                    enabled = controlsEnabled && vm.ak3DownloadingId == null && !vm.ak3Syncing && vm.workingFolder.isNotBlank(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text(stringResource(R.string.ak3_sync_save), fontSize = 12.sp) }
                                Button(
                                    onClick = { vm.downloadAk3Asset(asset, true) },
                                    enabled = controlsEnabled && vm.ak3DownloadingId == null && !vm.ak3Syncing,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text(stringResource(R.string.ak3_sync_flash), fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.backup_title), alpha = gatedAlpha) {
                if (slot == null || slot.availablePartitions.isEmpty()) {
                    Text(stringResource(R.string.backup_partitions_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(stringResource(R.string.backup_select_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (p in slot.availablePartitions) {
                        CheckRow(p.name, p.name in backupSelection, rootGranted && !vm.flasherRunning) {
                            backupSelection = if (it) backupSelection + p.name else backupSelection - p.name
                        }
                    }
                    Button(
                        onClick = { vm.backupSelected(backupSelection) },
                        enabled = controlsEnabled && vm.workingFolder.isNotBlank() && backupSelection.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.backup_selected)) }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.saved_backups), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.refreshFlasher() }, enabled = controlsEnabled) { Text(stringResource(R.string.refresh)) }
                }
                if (vm.backups.isEmpty()) {
                    Text(
                        if (vm.workingFolder.isBlank()) stringResource(R.string.select_folder_backups)
                        else stringResource(R.string.no_backups_found, vm.workingFolder),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    for (b in vm.backups) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(b.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(stringResource(R.string.backup_type_kernel, b.type, b.kernelVersion.ifBlank { "—" }), style = MaterialTheme.typography.bodySmall)
                                if (b.type == "raw") {
                                    Text(stringResource(R.string.backup_partitions_list, b.hashes.keys.joinToString(", ").ifEmpty { "—" }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else if (b.filename != null) {
                                    Text(stringResource(R.string.backup_file, b.filename), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (b.type == "raw") {
                                        OutlinedButton(
                                            onClick = {
                                                restoreTarget = b
                                                restoreSelection = b.hashes.keys.toSet()
                                            },
                                            enabled = controlsEnabled,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) { Text(stringResource(R.string.restore), fontSize = 12.sp) }
                                    } else {
                                        OutlinedButton(
                                            onClick = { pendingBackupFlash = b },
                                            enabled = controlsEnabled,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) { Text(stringResource(R.string.flash_ak3_short), fontSize = 12.sp) }
                                    }
                                    OutlinedButton(
                                        onClick = { deleteTarget = b },
                                        enabled = controlsEnabled,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text(stringResource(R.string.delete), fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.vendor_dlkm), alpha = gatedAlpha) {
                val vendorStatus = when {
                    slot == null -> stringResource(R.string.unknown)
                    !slot.hasVendorDlkm -> stringResource(R.string.not_found)
                    slot.vendorDlkmMounted -> stringResource(R.string.mounted)
                    slot.vendorDlkmMapped -> stringResource(R.string.mapped_unmounted)
                    else -> stringResource(R.string.unmapped)
                }
                InfoRow(stringResource(R.string.status_label), vendorStatus)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { vm.vendorDlkmAction("mount") }, enabled = controlsEnabled) { Text(stringResource(R.string.mount)) }
                    OutlinedButton(onClick = { vm.vendorDlkmAction("unmount") }, enabled = controlsEnabled) { Text(stringResource(R.string.unmount)) }
                    OutlinedButton(onClick = { vm.vendorDlkmAction("map") }, enabled = controlsEnabled) { Text(stringResource(R.string.map)) }
                    OutlinedButton(onClick = { vm.vendorDlkmAction("unmap") }, enabled = controlsEnabled) { Text(stringResource(R.string.unmap)) }
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.logs_slot_reboot), alpha = gatedAlpha) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { vm.saveToolLog("dmesg") }, enabled = controlsEnabled && vm.workingFolder.isNotBlank()) { Text(stringResource(R.string.save_dmesg)) }
                    OutlinedButton(onClick = { vm.saveToolLog("logcat") }, enabled = controlsEnabled && vm.workingFolder.isNotBlank()) { Text(stringResource(R.string.save_logcat)) }
                    OutlinedButton(onClick = { vm.saveToolLog("ramoops") }, enabled = controlsEnabled && vm.workingFolder.isNotBlank() && details?.hasRamoops == true) { Text(stringResource(R.string.save_ramoops)) }
                    OutlinedButton(onClick = { vm.saveFlasherLog() }, enabled = rootGranted && vm.workingFolder.isNotBlank()) { Text(stringResource(R.string.save_flasher_log)) }
                }
                HorizontalDivider()
                if (details?.isAb == true) {
                    OutlinedButton(
                        onClick = { vm.switchActiveSlot() },
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.switch_active_slot, if (details.slotSuffix == "_a") "B" else "A"))
                    }
                }
                Text(stringResource(R.string.reboot), fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { rebootTarget = "system" }, enabled = controlsEnabled) { Text(stringResource(R.string.reboot_system)) }
                    OutlinedButton(onClick = { rebootTarget = "recovery" }, enabled = controlsEnabled) { Text(stringResource(R.string.reboot_recovery)) }
                    OutlinedButton(onClick = { rebootTarget = "bootloader" }, enabled = controlsEnabled) { Text(stringResource(R.string.reboot_bootloader)) }
                    OutlinedButton(onClick = { rebootTarget = "download" }, enabled = controlsEnabled) { Text(stringResource(R.string.reboot_download)) }
                    OutlinedButton(onClick = { rebootTarget = "edl" }, enabled = controlsEnabled) { Text(stringResource(R.string.reboot_edl)) }
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.flash_backup_log), alpha = gatedAlpha) {
                vm.flasherResult?.let { res ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(res, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (vm.lastAk3Name != null && rootGranted) {
                                    TextButton(onClick = { vm.saveLastAk3AsBackup() }, enabled = controlsEnabled && vm.workingFolder.isNotBlank()) {
                                        Text(stringResource(R.string.save_ak3_backup))
                                    }
                                }
                                TextButton(onClick = { vm.clearFlasherResult() }) { Text(stringResource(R.string.dismiss)) }
                            }
                        }
                    }
                }
                if (vm.flasherRunning) {
                    OutlinedButton(
                        onClick = { vm.showMessage(flasherWorkingMsg) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.working_root)) }
                }
                LogPanel(
                    lines = vm.flasherLog,
                    running = vm.flasherRefreshing || vm.flasherRunning,
                    onClear = { vm.clearFlasherLog() }
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun FlasherRootBanner(vm: AppViewModel) {
    val status = vm.rootStatus
    val container = when (status) {
        RootStatus.GRANTED -> MaterialTheme.colorScheme.primaryContainer
        RootStatus.DENIED -> MaterialTheme.colorScheme.surfaceVariant
        RootStatus.CHECKING -> MaterialTheme.colorScheme.surfaceVariant
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                RootStatus.GRANTED -> {
                    Text(stringResource(R.string.root_granted_title), fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.root_granted_desc),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                RootStatus.CHECKING -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.root_checking), fontWeight = FontWeight.SemiBold)
                    }
                }
                RootStatus.DENIED -> {
                    Text(stringResource(R.string.root_locked_title), fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.root_locked_desc),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        stringResource(R.string.root_denied_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { vm.refreshRoot() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.grant_recheck_root))
                    }
                }
            }
        }
    }
}

@Composable
private fun rebootDestLabel(dest: String): String {
    return stringResource(
        when (dest) {
            "system" -> R.string.reboot_system
            "recovery" -> R.string.reboot_recovery
            "bootloader" -> R.string.reboot_bootloader
            "download" -> R.string.reboot_download
            "edl" -> R.string.reboot_edl
            else -> R.string.reboot_system
        }
    )
}
