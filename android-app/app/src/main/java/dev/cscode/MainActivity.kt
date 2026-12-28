package dev.cscode

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.cscode.ui.WorkbenchViewModel
import dev.cscode.ui.components.AmbientBackdrop
import dev.cscode.ui.components.CSRoute
import dev.cscode.ui.components.FloatingGlassTopBar
import dev.cscode.ui.screens.ExplorerScreen
import dev.cscode.ui.screens.ExtensionsScreen
import dev.cscode.ui.screens.OnboardingScreen
import dev.cscode.ui.screens.SettingsScreen
import dev.cscode.ui.screens.WorkbenchScreen
import dev.cscode.ui.theme.CSCodeTheme
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.ThemeRegistry
import dev.cscode.ui.theme.liquidGlass
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val viewModel: WorkbenchViewModel by viewModels {
        val app = application as CSCodeApp
        WorkbenchViewModel.Factory(app.coreDriver, app.prefsStore, app.workspaceRepo)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsState()
            val uiState by viewModel.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val palette = ThemeRegistry.resolve(prefs.themeId, prefs.followSystem, systemDark)
            var route by remember { mutableStateOf(CSRoute.EDITOR) }

            val treePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri: Uri? ->
                if (uri != null) {
                    viewModel.onTreePicked(this@MainActivity, uri)
                    route = CSRoute.EXPLORER
                }
            }

            val csextPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    viewModel.inspectExtensionUri(uri.toString())
                    route = CSRoute.EXTENSIONS
                }
            }

            val wallpaperPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    viewModel.setWallpaperUri(uri.toString())
                }
            }

            LaunchedEffect(uiState.statusMessage) {
                if (uiState.statusMessage != null) {
                    delay(2_200L)
                    viewModel.clearStatus()
                }
            }

            CSCodeTheme(palette = palette, glassIntensity = prefs.glassIntensity) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackdrop(
                        scrimAlpha = prefs.ambientScrim,
                        wallpaperUri = prefs.wallpaperUri,
                        respectBatterySaver = prefs.respectBatterySaver,
                    )

                    if (!prefs.onboardingCompleted) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .systemBarsPadding()
                                .imePadding(),
                        ) {
                            OnboardingScreen(
                                selectedThemeId = prefs.themeId,
                                glassIntensity = prefs.glassIntensity,
                                onSelectTheme = viewModel::setTheme,
                                onSelectGlass = viewModel::setGlassIntensity,
                                onPickWorkspaceFolder = { treePicker.launch(null) },
                                onComplete = { viewModel.setOnboardingCompleted(true) },
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .systemBarsPadding()
                                .imePadding(),
                        ) {
                            val title = when (route) {
                                CSRoute.EDITOR -> uiState.openTabs.firstOrNull { it.uriString == uiState.activeTabUri }?.title ?: "CS Code"
                                CSRoute.EXPLORER -> "Explorer"
                                CSRoute.EXTENSIONS -> "Extensions"
                                CSRoute.SETTINGS -> "Settings"
                            }
                            val subtitle = when (route) {
                                CSRoute.EDITOR -> if (prefs.activeTreeUri == null) "dev.cscode · Local" else "dev.cscode · SAF"
                                CSRoute.EXPLORER -> "${uiState.entries.size} visible items"
                                CSRoute.EXTENSIONS -> ".csext package validator"
                                CSRoute.SETTINGS -> "Crimson Liquid Glass"
                            }
                            FloatingGlassTopBar(
                                title = title,
                                subtitle = subtitle,
                                activeRoute = route,
                                onNavigate = { route = it },
                            )

                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                when (route) {
                                    CSRoute.EDITOR -> WorkbenchScreen(
                                        tabs = uiState.openTabs,
                                        activeTabUri = uiState.activeTabUri,
                                        jsonDiag = uiState.activeJsonDiag,
                                        prefs = prefs,
                                        coreLinked = viewModel.isCoreLinked,
                                        onSelectTab = viewModel::selectTab,
                                        onCloseTab = viewModel::closeTab,
                                        onCloseOthers = viewModel::closeOtherTabs,
                                        onCloseSaved = viewModel::closeSavedTabs,
                                        onContentChanged = viewModel::onActiveContentChanged,
                                        onCursorChanged = viewModel::onCursorChanged,
                                        onSave = { viewModel.saveActiveTab(durable = true) },
                                        onToggleEol = viewModel::toggleActiveLineEnding,
                                        onOpenExplorer = { route = CSRoute.EXPLORER },
                                    )
                                    CSRoute.EXPLORER -> ExplorerScreen(
                                        activeTreeUri = prefs.activeTreeUri,
                                        entries = uiState.entries,
                                        selectedIds = uiState.selectedIds,
                                        clipboard = uiState.clipboard,
                                        showHidden = prefs.showHiddenFiles,
                                        confirmDelete = prefs.confirmDelete,
                                        onPickFolder = { treePicker.launch(null) },
                                        onToggleHidden = viewModel::toggleShowHidden,
                                        onCollapseAll = viewModel::collapseAllDirs,
                                        onRefresh = { viewModel.refreshWorkspace() },
                                        onToggleExpandDir = viewModel::toggleExpandDir,
                                        onOpenFile = { entry ->
                                            viewModel.openFile(entry.uriString)
                                            route = if (entry.fileClass == dev.cscode.core.FileClass.EXTENSION_PKG) CSRoute.EXTENSIONS else CSRoute.EDITOR
                                        },
                                        onToggleSelect = viewModel::toggleSelect,
                                        onClearSelection = viewModel::clearSelection,
                                        onCut = { viewModel.setClipboard(isCut = true) },
                                        onCopy = { viewModel.setClipboard(isCut = false) },
                                        onPaste = viewModel::pasteClipboard,
                                        onCreate = viewModel::createItem,
                                        onRename = viewModel::renameSelected,
                                        onDelete = viewModel::deleteSelected,
                                    )
                                    CSRoute.EXTENSIONS -> ExtensionsScreen(
                                        inspected = uiState.inspectedExtensions,
                                        memoryCapMb = prefs.wasmMemoryCapMb,
                                        fuelMillions = prefs.wasmFuelMillions,
                                        onPickCsext = {
                                            csextPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                        },
                                    )
                                    CSRoute.SETTINGS -> SettingsScreen(
                                        prefs = prefs,
                                        onSetTheme = viewModel::setTheme,
                                        onSetFollowSystem = viewModel::setFollowSystem,
                                        onSetGlass = viewModel::setGlassIntensity,
                                        onSetRespectBattery = viewModel::setRespectBatterySaver,
                                        onSetScrim = viewModel::setAmbientScrim,
                                        onPickWallpaper = { wallpaperPicker.launch(arrayOf("image/*")) },
                                        onClearWallpaper = { viewModel.setWallpaperUri(null) },
                                        onSetFontSize = viewModel::setFontSize,
                                        onSetTabSize = viewModel::setTabSize,
                                        onSetInsertSpaces = viewModel::setInsertSpaces,
                                        onSetWordWrap = viewModel::setWordWrap,
                                        onSetLineNumbers = viewModel::setShowLineNumbers,
                                        onSetAutoSave = viewModel::setAutoSave,
                                        onSetDefaultEol = viewModel::setDefaultLineEnding,
                                        onSetFormatOnSave = viewModel::setFormatOnSave,
                                        onSetBracketHighlight = viewModel::setBracketHighlight,
                                        onSetAccessoryBar = viewModel::setShowAccessoryBar,
                                        onSetShowHidden = viewModel::toggleShowHidden,
                                        onSetRespectGitignore = viewModel::setRespectGitignore,
                                        onSetConfirmDelete = viewModel::setConfirmDelete,
                                        onPickFolder = { treePicker.launch(null) },
                                        onSwitchFolder = { uri ->
                                            viewModel.switchActiveTree(uri)
                                            route = CSRoute.EXPLORER
                                        },
                                        onRevokeFolder = { uri -> viewModel.revokeTree(this@MainActivity, uri) },
                                        onSetWasmEnabled = viewModel::setWasmEnabled,
                                        onSetWasmLimits = viewModel::setWasmLimits,
                                        onReplayOnboarding = { viewModel.setOnboardingCompleted(false) },
                                    )
                                }
                            }
                        }
                    }

                    uiState.statusMessage?.let { msg ->
                        val p = LocalCSPalette.current
                        val t = LocalGlassTokens.current
                        val h = LocalHazeState.current
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 44.dp, start = 24.dp, end = 24.dp)
                                .liquidGlass(GlassTier.ELEVATED, h, p, t, cornerRadius = 999.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = msg,
                                color = p.text,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_VIEW || action == Intent.ACTION_EDIT) {
            val uri = intent.data ?: return
            viewModel.openFile(uri.toString(), setActive = true)
        }
    }
}
