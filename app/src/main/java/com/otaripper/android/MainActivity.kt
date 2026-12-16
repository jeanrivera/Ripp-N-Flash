@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.otaripper.android

import android.app.Activity
import android.content.Context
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
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OtaRipperTheme(vm.themeMode, vm.fontMode) {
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

val ThemeOptions = listOf(
    "system" to "System default",
    "light" to "Light",
    "dark" to "Dark",
    "amoled" to "AMOLED Black",
    "midnight" to "Midnight Blue",
    "dynamic" to "Dynamic (Material You)",
)

private val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

val FontOptions = listOf(
    "jetbrains_mono" to "JetBrains Mono",
    "system" to "System (Roboto)",
    "monospace" to "System Monospace",
    "sans" to "Sans Serif",
    "serif" to "Serif",
)

@Composable
fun OtaRipperTheme(
    themeMode: String = "system",
    fontMode: String = "jetbrains_mono",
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
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}

@Composable
private fun AppRoot(vm: AppViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme & Font") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Theme", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((mode, label) in ThemeOptions) {
                            FilterChip(
                                selected = vm.themeMode == mode,
                                onClick = { vm.selectThemeMode(mode) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                    HorizontalDivider()
                    Text("Font", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((mode, label) in FontOptions) {
                            FilterChip(
                                selected = vm.fontMode == mode,
                                onClick = { vm.selectFontMode(mode) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Done") }
            }
        )
    }

    vm.uiMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.clearMessage() },
            title = { Text("Ripp-N-Flash") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { vm.clearMessage() }) { Text("OK") } }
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
                        Text("Ripp-N-Flash", fontWeight = FontWeight.Bold)
                        Text(
                            if (vm.workingFolder.isBlank()) "No working folder selected"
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
                        Text("🎨", fontSize = 18.sp)
                    }
                    RootChip(vm.rootStatus, Modifier.padding(end = 12.dp))
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Text("📦", fontSize = 20.sp) },
                    label = { Text("Extractor") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Text("🧪", fontSize = 20.sp) },
                    label = { Text("ARB Scan") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Text(if (vm.rootStatus == RootStatus.GRANTED) "🔓" else "🔒", fontSize = 20.sp) },
                    label = { Text("Kernel Flasher") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Text("⬆", fontSize = 20.sp) },
                    label = { Text("About") }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> ExtractorScreen(vm)
                1 -> ArbScreen(vm)
                2 -> FlasherScreen(vm)
                else -> UpdatesScreen(vm)
            }
        }
    }
}

@Composable
private fun RootChip(status: RootStatus, modifier: Modifier = Modifier) {
    val (text, bg, fg) = when (status) {
        RootStatus.GRANTED -> Triple("ROOT ✓", Color(0xFF1E6B36), Color.White)
        RootStatus.DENIED -> Triple("ROOT 🔒", Color(0xFF5A606B), Color.White)
        RootStatus.CHECKING -> Triple("ROOT …", Color(0xFF6B5A2E), Color.White)
    }
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50)) {
        Text(
            text,
            modifier = modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
            Text("Log", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            if (onSave != null) TextButton(onClick = onSave) { Text("Save") }
            if (onClear != null) TextButton(onClick = onClear) { Text("Clear") }
        }
        if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 300.dp)
        ) {
            Box(Modifier.padding(10.dp).verticalScroll(scroll)) {
                Text(
                    if (lines.isEmpty()) "Waiting for output…" else lines.joinToString("\n"),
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
private fun rememberFolderLauncher(vm: AppViewModel) = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocumentTree()
) { uri ->
    if (uri != null) {
        val path = FileUtil.resolveWorkingFolder(uri)
        if (path != null) vm.applyWorkingFolder(path)
        else vm.showMessage(
            "That folder is not writable via a direct path. Please grant All Files Access and select a folder on internal storage (e.g. Download or a new Ripp-N-Flash folder)."
        )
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
    ) { Text("Grant All Files Access") }
}

@Composable
private fun WorkingFolderCard(vm: AppViewModel) {
    val folderLauncher = rememberFolderLauncher(vm)
    LaunchedEffect(vm.workingFolder) { vm.refreshFreeSpace() }
    SectionCard("Working Folder") {
        Text(
            if (vm.workingFolder.isBlank()) "No folder selected. Required before extracting or saving backups/logs."
            else vm.workingFolder,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (vm.workingFolder.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
            color = if (vm.workingFolder.isBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        InfoRow("Available storage", if (vm.freeSpaceBytes > 0) "${formatBytes(vm.freeSpaceBytes)} free" else "Unknown")
        Button(
            onClick = { folderLauncher.launch(null) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (vm.workingFolder.isBlank()) "Select Working Folder" else "Change Working Folder") }
        if (!vm.allFilesAccess) {
            Text(
                "All Files Access is needed so the app can write directly to the folder you choose.",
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
            title = { Text("Clean extracted folders?") },
            text = { Text("This removes every folder starting with extracted_ inside:\n${vm.workingFolder}") },
            confirmButton = {
                TextButton(onClick = { confirmClean = false; vm.cleanExtracted() }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmClean = false }) { Text("Cancel") } }
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WorkingFolderCard(vm)

        SectionCard("OTA Input") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = vm.inputMode == "local",
                    onClick = { vm.updateInputMode("local") },
                    label = { Text("Local file") },
                    enabled = !vm.otaripperRunning
                )
                FilterChip(
                    selected = vm.inputMode == "url",
                    onClick = { vm.updateInputMode("url") },
                    label = { Text("URL") },
                    enabled = !vm.otaripperRunning
                )
            }
            if (vm.inputMode == "local") {
                Text(
                    if (vm.localInputDisplay.isBlank()) "No file selected (OTA .zip or payload.bin)"
                    else vm.localInputDisplay,
                    style = MaterialTheme.typography.bodySmall,

                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { fileLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = !vm.otaripperRunning,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Pick OTA zip / payload.bin") }
            } else {
                OutlinedTextField(
                    value = vm.inputUrl,
                    onValueChange = vm::updateInputUrl,
                    label = { Text("https://… OTA zip URL") },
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
                        if (vm.listedPartitions.isNotEmpty()) "Reload Partitions" else "Load Partitions",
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
                            "Extract Selected (${vm.selectedListedPartitions.size})"
                        else "Extract All",
                        fontSize = 13.sp
                    )
                }
            }
            if (vm.otaripperRunning) {
                OutlinedButton(
                    onClick = { vm.cancelOtaripper() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Cancel") }
            }
            if (vm.listedPartitions.isNotEmpty()) {
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Partitions to extract (${vm.selectedListedPartitions.size}/${vm.listedPartitions.size})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.selectAllListed() }, enabled = !vm.otaripperRunning) {
                        Text("Select all", fontSize = 12.sp)
                    }
                    TextButton(onClick = { vm.clearListedSelection() }, enabled = !vm.otaripperRunning) {
                        Text("Clear", fontSize = 12.sp)
                    }
                }
                val selectedBytes = vm.listedPartitions.filter { it.name in vm.selectedListedPartitions }.sumOf { it.bytes }
                InfoRow("Selected size", formatBytes(selectedBytes))
                InfoRow(
                    "Free space in working folder",
                    if (vm.freeSpaceBytes > 0) formatBytes(vm.freeSpaceBytes) else "Unknown"
                )
                if (selectedBytes > 0 && vm.freeSpaceBytes > 0 && selectedBytes > vm.freeSpaceBytes) {
                    Text(
                        "⚠ Not enough free space! Selected partitions need ${formatBytes(selectedBytes)} but only ${formatBytes(vm.freeSpaceBytes)} is available.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (selectedBytes > 0 && vm.freeSpaceBytes > 0) {
                    Text(
                        "✓ Enough free space (${formatBytes(vm.freeSpaceBytes - selectedBytes)} will remain).",
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                for (p in vm.listedPartitions) {
                    CheckRow(
                        text = "${p.name}   ${p.size}   (${p.type})",
                        checked = p.name in vm.selectedListedPartitions,
                        enabled = !vm.otaripperRunning
                    ) { vm.toggleListedPartition(p.name) }
                }
            } else {
                Text(
                    "Pick an OTA zip / payload.bin to load the partition list automatically. If no list is loaded, all partitions are extracted.",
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
                            "Manual override (optional, comma-separated)"
                        else "Manual partitions (optional, comma-separated)"
                    )
                },
                singleLine = true,
                enabled = !vm.otaripperRunning,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionCard("Extraction Options") {
            OutlinedTextField(
                value = vm.threadsText,
                onValueChange = vm::setThreads,
                label = { Text("Threads (0 = auto, 1–256)") },
                singleLine = true,
                enabled = !vm.otaripperRunning,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            CheckRow("Strict verification (require manifest hashes)", vm.strictMode, !vm.otaripperRunning) { vm.setStrict(it) }
            CheckRow("Skip verification (unsafe)", vm.noVerify, !vm.otaripperRunning) { vm.updateNoVerify(it) }
            CheckRow("Print SHA-256 hashes", vm.printHash, !vm.otaripperRunning) { vm.updatePrintHash(it) }
            CheckRow("Sanity checks", vm.sanityCheck, !vm.otaripperRunning) { vm.setSanity(it) }
            CheckRow("Show timing / speed stats", vm.showStats, !vm.otaripperRunning) { vm.updateShowStats(it) }
            OutlinedButton(
                onClick = { confirmClean = true },
                enabled = !vm.otaripperRunning && vm.workingFolder.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Clean extracted_* folders") }
        }

        SectionCard("Log") {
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
        SectionCard("Qualcomm ARB Scan") {
            Text(
                "Scans a bootloader image, OTA .zip, payload.bin, EDL folder, or remote URL for OEM anti-rollback metadata. No root required.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = vm.arbInput,
                onValueChange = vm::updateArbInput,
                label = { Text("File path or URL") },
                enabled = !vm.arbRunning,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { fileLauncher.launch(arrayOf("*/*")) },
                    enabled = !vm.arbRunning,
                    modifier = Modifier.weight(1f)
                ) { Text("Pick File") }
                Button(
                    onClick = { vm.runArbScan() },
                    enabled = !vm.arbRunning && vm.arbInput.isNotBlank() && !vm.otaripperRunning && !vm.flasherRunning,
                    modifier = Modifier.weight(1f)
                ) { Text("Scan") }
            }
            if (vm.arbRunning) {
                OutlinedButton(onClick = { vm.cancelArbScan() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            }
        }
        SectionCard("This Device ARB") {
            InfoRow(
                "Root access",
                when (vm.rootStatus) {
                    RootStatus.GRANTED -> "Granted"
                    RootStatus.DENIED -> "Not granted"
                    RootStatus.CHECKING -> "Checking…"
                }
            )
            Text(
                "Reads the active slot's bootloader partition (xbl_config) and runs otaripper's ARB scanner to report this device's current anti-rollback index. Reading bootloader partitions requires root.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (vm.rootStatus != RootStatus.GRANTED) {
                Text(
                    "On KernelSU Next enable Superuser for Ripp-N-Flash in Superuser/App Profile; on Magisk/APatch approve root.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(
                    onClick = { vm.refreshRoot() },
                    enabled = !vm.arbRunning,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Grant / Recheck Root Access") }
            }
            Button(
                onClick = { vm.scanDeviceArb() },
                enabled = vm.rootStatus == RootStatus.GRANTED && !vm.arbRunning && !vm.otaripperRunning && !vm.flasherRunning,
                modifier = Modifier.fillMaxWidth().alpha(if (vm.rootStatus == RootStatus.GRANTED) 1f else 0.38f)
            ) { Text("Check Device ARB") }
            vm.deviceArbSummary?.let { summary ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Current device ARB", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(summary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        vm.deviceArbDetails?.let { det ->
                            Text(det, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
        }

        SectionCard("Result") {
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
        SectionCard("About Ripp-N-Flash") {
            Text("Ripp-N-Flash", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Android OTA extractor (root-free) + root-gated kernel flasher. Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
            Text("Credits", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(
                "• otaripper — created by Syed Insaf (github.com/syedinsaf/otaripper), v3.7.0, Apache-2.0. The extraction engine, partition verification, ARB scanner, and CLI functionality are from otaripper.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "• KernelFlasher — original project created by capntrips (github.com/capntrips/KernelFlasher), MIT License. The kernel flashing features are based on the fork fatalcoder524/KernelFlasher (github.com/fatalcoder524/KernelFlasher), branch allow-errors, by fatalcoder524; its bundled helper binaries and AK3 flash scripts are used for the flasher.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "• AnyKernel3 — created by osm0sis (github.com/osm0sis/AnyKernel3). Ripp-N-Flash supports flashing AnyKernel3 zip packages using the AK3 flash script workflow from the KernelFlasher fork.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "• Additional bundled components: Magisk magiskboot by topjohnwu, BusyBox, httools/lptools/mkbootfs, and ksuinit. Full third-party license notices are included in the project's NOTICE.md and the bundled license files.",
                style = MaterialTheme.typography.bodySmall
            )
            HorizontalDivider()
            Text("Special Thanks", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(
                "• P.A.N.Z. (DerpFest team) — credit for their work for the community, and for motivating me to get more involved in the Android scene and development.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "• Jonas Salo — credit for his work for the community, and for motivating me to get more involved in the Android scene and development.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "Built with Kotlin, Jetpack Compose, and Rust.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard("Appearance") {
            Text("Choose an app theme:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((mode, label) in ThemeOptions) {
                    FilterChip(
                        selected = vm.themeMode == mode,
                        onClick = { vm.selectThemeMode(mode) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            HorizontalDivider()
            Text("Choose a font:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((mode, label) in FontOptions) {
                    FilterChip(
                        selected = vm.fontMode == mode,
                        onClick = { vm.selectFontMode(mode) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
        }

        SectionCard("Versions") {
            InfoRow("Ripp-N-Flash app", "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
            InfoRow("otaripper engine", "3.7.0 (bundled Rust binary)")
            InfoRow("KernelFlasher helpers", vm.helperStatus.ifBlank { "…" })
            Text(
                "The root-free otaripper binary is packaged as native code inside the APK. Android 10+ blocks executing updated native binaries from writable app storage, so otaripper updates are delivered by installing an updated APK (which updates everything together). KernelFlasher helper binaries run via root, so they can be updated independently.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard("Update KernelFlasher Helpers") {
            Text(
                "Downloads the latest helper binaries and scripts from KernelFlasher GitHub (magiskboot, busybox, bootctl, httools, lptools, mkbootfs, ksuinit, AK3 scripts). Files are validated and stored in app storage; the bundled copies remain as fallback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { vm.updateKernelFlasherHelpers() },
                enabled = !vm.updateRunning,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Update Helpers from KernelFlasher GitHub") }
            OutlinedButton(
                onClick = { vm.restoreBundledHelpers() },
                enabled = !vm.updateRunning,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Restore Bundled Helpers") }
        }

        SectionCard("Update Ripp-N-Flash APK") {
            Text(
                "Enter a GitHub repo (owner/repo) whose latest release includes an .apk asset, or a direct APK URL. The app downloads it and opens Android's installer (you may need to allow 'Install unknown apps' for Ripp-N-Flash).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = vm.apkUpdateSource,
                onValueChange = vm::updateApkSource,
                label = { Text("GitHub repo (owner/repo) or direct APK URL") },
                singleLine = true,
                enabled = !vm.updateRunning,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { vm.downloadAndInstallApkUpdate() },
                enabled = !vm.updateRunning && vm.apkUpdateSource.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Download & Install APK Update") }
        }

        SectionCard("Update Log") {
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
private fun FlasherScreen(vm: AppViewModel) {
    val rootGranted = vm.rootStatus == RootStatus.GRANTED
    val controlsEnabled = rootGranted && !vm.flasherRunning && !vm.flasherRefreshing

    var pendingAk3 by remember { mutableStateOf<PendingAk3?>(null) }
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
            title = { Text("Confirm AK3 flash") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Flash AnyKernel3 zip to slot ${vm.selectedSlotSuffix.ifEmpty { "default" }}?")
                    Text(if (p.useMkbootfs) "Mode: mkbootfs variant" else "Mode: standard")
                    Text("Auto-backup before flash: ${if (vm.autoBackupBeforeFlash) "ON" else "OFF"}")
                    if (details?.isAb == true && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text("WARNING: You are flashing the ACTIVE slot!", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { val x = p; pendingAk3 = null; vm.flashAk3Uri(x.uri, x.useMkbootfs) }) { Text("Flash") }
            },
            dismissButton = { TextButton(onClick = { pendingAk3 = null }) { Text("Cancel") } }
        )
    }
    pendingImage?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingImage = null },
            title = { Text("Confirm partition flash") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Flash image to ${p.partition} on slot ${vm.selectedSlotSuffix.ifEmpty { "default" }}?")
                    Text("Auto-backup before flash: ${if (vm.autoBackupBeforeFlash) "ON" else "OFF"}")
                    if (details?.isAb == true && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text("WARNING: You are flashing the ACTIVE slot!", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { val x = p; pendingImage = null; vm.flashImageUri(x.partition, x.uri) }) { Text("Flash") }
            },
            dismissButton = { TextButton(onClick = { pendingImage = null }) { Text("Cancel") } }
        )
    }
    pendingKsuUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingKsuUri = null },
            title = { Text("Confirm KernelSU LKM flash") },
            text = { Text("Patch the ramdisk with this kernelsu.ko driver and flash it to slot ${vm.selectedSlotSuffix.ifEmpty { "default" }}?") },
            confirmButton = {
                TextButton(onClick = { pendingKsuUri = null; vm.flashKsuDriverUri(uri) }) { Text("Flash") }
            },
            dismissButton = { TextButton(onClick = { pendingKsuUri = null }) { Text("Cancel") } }
        )
    }
    pendingBackupFlash?.let { b ->
        AlertDialog(
            onDismissRequest = { pendingBackupFlash = null },
            title = { Text("Flash AK3 backup") },
            text = { Text("Flash saved AK3 zip \"${b.filename ?: "ak3.zip"}\" from backup ${b.name} to slot ${vm.selectedSlotSuffix.ifEmpty { "default" }}?") },
            confirmButton = {
                TextButton(onClick = { val x = b; pendingBackupFlash = null; vm.flashAk3FromBackup(x) }) { Text("Flash") }
            },
            dismissButton = { TextButton(onClick = { pendingBackupFlash = null }) { Text("Cancel") } }
        )
    }
    restoreTarget?.let { b ->
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            title = { Text("Restore backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Select partitions to restore from ${b.name} to slot ${vm.selectedSlotSuffix.ifEmpty { "default" }}:")
                    for (p in FlasherManager.partitionNames) {
                        if (b.hashes.containsKey(p)) {
                            CheckRow(p, p in restoreSelection) {
                                restoreSelection = if (it) restoreSelection + p else restoreSelection - p
                            }
                        }
                    }
                    Text("Hashes are verified before restoring.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { val x = b; val s = restoreSelection; restoreTarget = null; vm.restoreBackup(x, s) }, enabled = restoreSelection.isNotEmpty()) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { restoreTarget = null }) { Text("Cancel") } }
        )
    }
    deleteTarget?.let { b ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete backup?") },
            text = { Text("Delete backup ${b.name} from the working folder? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { deleteTarget = null; vm.deleteBackup(b) }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
    rebootTarget?.let { dest ->
        AlertDialog(
            onDismissRequest = { rebootTarget = null },
            title = { Text("Reboot device?") },
            text = { Text("Reboot to ${if (dest == "system") "system" else dest}?") },
            confirmButton = {
                TextButton(onClick = { rebootTarget = null; vm.reboot(dest) }) { Text("Reboot") }
            },
            dismissButton = { TextButton(onClick = { rebootTarget = null }) { Text("Cancel") } }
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
            SectionCard("Device", alpha = gatedAlpha) {
                if (vm.flasherRefreshing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Inspecting device and partitions…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (details != null) {
                    InfoRow("Model", details.model)
                    InfoRow("Build Number", details.buildNumber)
                    InfoRow("Kernel Version", details.kernelVersion)
                    InfoRow("Slot Suffix", details.slotSuffix.ifEmpty { "non-A/B" })
                    InfoRow("HAL Version", details.halInfo)
                    InfoRow("SUSFS Version", details.susfsVersion)
                    InfoRow("Ramoops Available", if (details.hasRamoops) "Yes" else "No")
                } else {
                    Text(
                        if (!rootGranted) "Root access required to read kernel/partition details."
                        else "No device data yet. Tap Refresh after root is granted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { vm.refreshFlasher() },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Refresh Device Info") }
            }
        }

        item {
            SectionCard("Slot / Flash Target", alpha = gatedAlpha) {
                if (details != null) {
                    val slots = if (details.isAb) listOf("_a" to "Slot A", "_b" to "Slot B") else listOf("" to "Default Slot")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for ((suffix, label) in slots) {
                            val selected = vm.selectedSlotSuffix == suffix
                            val isActive = details.slotSuffix == suffix
                            val base = if (selected) Modifier.weight(1f) else Modifier.weight(1f)
                            if (selected) {
                                Button(
                                    onClick = { vm.selectSlot(suffix) },
                                    enabled = rootGranted && !vm.flasherRunning,
                                    modifier = base,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(label + if (isActive) " • Active" else "", fontSize = 13.sp, maxLines = 1)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { vm.selectSlot(suffix) },
                                    enabled = rootGranted && !vm.flasherRunning,
                                    modifier = base,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(label + if (isActive) " • Active" else "", fontSize = 13.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                    if (details.isAb && vm.selectedSlotSuffix == details.slotSuffix) {
                        Text(
                            "⚠ Target is the ACTIVE slot. Flashing here affects the running slot. Prefer the inactive slot unless you know what you are doing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (details.isAb && vm.selectedSlotSuffix != details.slotSuffix) {
                        Text(
                            "Target is the inactive slot. After flashing, switch slots or use the system updater before rebooting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                if (slot != null) {
                    HorizontalDivider()
                    InfoRow("Slot", slot.suffix.ifEmpty { "default" } + if (slot.isActive) " (Active)" else " (Inactive)")
                    slot.unbootable?.let { InfoRow("Unbootable", if (it) "Yes" else "No") }
                    slot.successful?.let { InfoRow("Marked Successful", if (it) "Yes" else "No") }
                    InfoRow("Boot Format", slot.bootFmt ?: "")
                    InfoRow("Header Version", slot.headerVersion ?: "")
                    InfoRow("Kernel Fmt", slot.bootFmt ?: "")
                    InfoRow("Ramdisk Fmt", slot.ramdiskFmt ?: "")
                    InfoRow("Ramdisk Location", slot.ramdiskLocation ?: "")
                    InfoRow("Boot SHA1", slot.bootSha1 ?: "")
                    InfoRow("Slot Kernel Version", slot.kernelVersion ?: "")
                    InfoRow("Vendor DLKM", if (!slot.hasVendorDlkm) "Not found" else if (slot.vendorDlkmMounted) "Mounted" else if (slot.vendorDlkmMapped) "Mapped (unmounted)" else "Unmapped")
                    slot.error?.let { Text("Slot error: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                } else if (rootGranted && !vm.flasherRefreshing) {
                    Text("No slot details loaded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            SectionCard("Flash", alpha = gatedAlpha) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-backup before flashing", style = MaterialTheme.typography.bodyMedium)
                        Text("Saved to working folder when available", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                ) { Text("Flash AK3 Zip") }
                OutlinedButton(
                    onClick = { ak3MkLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Flash AK3 Zip (mkbootfs)") }
                OutlinedButton(
                    onClick = { ksuLauncher.launch(arrayOf("*/*")) },
                    enabled = controlsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Flash KernelSU LKM Driver (.ko)") }
                HorizontalDivider()
                Text("Flash partition image to ${vm.selectedSlotSuffix.ifEmpty { "default" }} slot:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Text("Partition list unavailable.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            SectionCard("Backup", alpha = gatedAlpha) {
                if (slot == null || slot.availablePartitions.isEmpty()) {
                    Text("Available partitions will appear once device info is loaded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("Select partitions to back up to the working folder:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (p in slot.availablePartitions) {
                        CheckRow(p.name, p.name in backupSelection, rootGranted && !vm.flasherRunning) {
                            backupSelection = if (it) backupSelection + p.name else backupSelection - p.name
                        }
                    }
                    Button(
                        onClick = { vm.backupSelected(backupSelection) },
                        enabled = controlsEnabled && vm.workingFolder.isNotBlank() && backupSelection.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Backup Selected Partitions") }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved backups", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.refreshFlasher() }, enabled = controlsEnabled) { Text("Refresh") }
                }
                if (vm.backups.isEmpty()) {
                    Text(
                        if (vm.workingFolder.isBlank()) "Select a working folder to see backups."
                        else "No backups found in ${vm.workingFolder}/KernelFlasher/backups",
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
                                Text("type: ${b.type} • kernel: ${b.kernelVersion.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
                                if (b.type == "raw") {
                                    Text("partitions: ${b.hashes.keys.joinToString(", ").ifEmpty { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else if (b.filename != null) {
                                    Text("file: ${b.filename}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                        ) { Text("Restore", fontSize = 12.sp) }
                                    } else {
                                        OutlinedButton(
                                            onClick = { pendingBackupFlash = b },
                                            enabled = controlsEnabled,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) { Text("Flash AK3", fontSize = 12.sp) }
                                    }
                                    OutlinedButton(
                                        onClick = { deleteTarget = b },
                                        enabled = controlsEnabled,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("Delete", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard("Vendor DLKM", alpha = gatedAlpha) {
                val vendorStatus = when {
                    slot == null -> "Unknown"
                    !slot.hasVendorDlkm -> "Not found"
                    slot.vendorDlkmMounted -> "Mounted"
                    slot.vendorDlkmMapped -> "Mapped (unmounted)"
                    else -> "Unmapped"
                }
                InfoRow("Status", vendorStatus)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { vm.vendorDlkmAction("mount") }, enabled = controlsEnabled) { Text("Mount") }
                    OutlinedButton(onClick = { vm.vendorDlkmAction("unmount") }, enabled = controlsEnabled) { Text("Unmount") }
                    OutlinedButton(onClick = { vm.vendorDlkmAction("map") }, enabled = controlsEnabled) { Text("Map") }
                    OutlinedButton(onClick = { vm.vendorDlkmAction("unmap") }, enabled = controlsEnabled) { Text("Unmap") }
                }
            }
        }

        item {
            SectionCard("Logs, Slot & Reboot", alpha = gatedAlpha) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { vm.saveToolLog("dmesg") }, enabled = controlsEnabled && vm.workingFolder.isNotBlank()) { Text("Save dmesg") }
                    OutlinedButton(onClick = { vm.saveToolLog("logcat") }, enabled = controlsEnabled && vm.workingFolder.isNotBlank()) { Text("Save logcat") }
                    OutlinedButton(onClick = { vm.saveToolLog("ramoops") }, enabled = controlsEnabled && vm.workingFolder.isNotBlank() && details?.hasRamoops == true) { Text("Save ramoops") }
                    OutlinedButton(onClick = { vm.saveFlasherLog() }, enabled = rootGranted && vm.workingFolder.isNotBlank()) { Text("Save flasher log") }
                }
                HorizontalDivider()
                if (details?.isAb == true) {
                    OutlinedButton(
                        onClick = { vm.switchActiveSlot() },
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Switch active slot to ${if (details.slotSuffix == "_a") "B" else "A"}")
                    }
                }
                Text("Reboot", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { rebootTarget = "system" }, enabled = controlsEnabled) { Text("System") }
                    OutlinedButton(onClick = { rebootTarget = "recovery" }, enabled = controlsEnabled) { Text("Recovery") }
                    OutlinedButton(onClick = { rebootTarget = "bootloader" }, enabled = controlsEnabled) { Text("Bootloader") }
                    OutlinedButton(onClick = { rebootTarget = "download" }, enabled = controlsEnabled) { Text("Download") }
                    OutlinedButton(onClick = { rebootTarget = "edl" }, enabled = controlsEnabled) { Text("EDL") }
                }
            }
        }

        item {
            SectionCard("Flash / Backup Log", alpha = gatedAlpha) {
                vm.flasherResult?.let { res ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(res, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (vm.lastAk3Name != null && rootGranted) {
                                    TextButton(onClick = { vm.saveLastAk3AsBackup() }, enabled = controlsEnabled && vm.workingFolder.isNotBlank()) {
                                        Text("Save AK3 zip as backup")
                                    }
                                }
                                TextButton(onClick = { vm.clearFlasherResult() }) { Text("Dismiss") }
                            }
                        }
                    }
                }
                if (vm.flasherRunning) {
                    OutlinedButton(
                        onClick = { vm.showMessage("Kernel Flasher jobs run as root; wait for completion or reboot if a flash hangs.") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Working… (root operation in progress)") }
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
                    Text("🔓 Root access confirmed", fontWeight = FontWeight.Bold)
                    Text(
                        "Kernel Flasher options are enabled. Backups and logs are saved under <working folder>/KernelFlasher.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                RootStatus.CHECKING -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Checking root access… Kernel Flasher options are greyed out.", fontWeight = FontWeight.SemiBold)
                    }
                }
                RootStatus.DENIED -> {
                    Text("🔒 Root access required", fontWeight = FontWeight.Bold)
                    Text(
                        "Kernel Flasher options are greyed out and disabled until the app confirms root access (uid 0 via su). Ripp-N-Flash extraction and ARB scan work without root.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "If root is denied: on KernelSU Next open Superuser -> Ripp-N-Flash -> enable Superuser (and keep SU compatibility enabled); on Magisk/APatch approve the root request, then tap below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { vm.refreshRoot() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Grant / Recheck Root Access")
                    }
                }
            }
        }
    }
}
