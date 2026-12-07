package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.JavascriptInterface
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.overlay.OverlayController
import com.example.ui.components.AppUpdatePromptDialog
import com.example.update.AppUpdateCoordinator
import com.example.update.AppUpdateStatus
import kotlinx.coroutines.launch
import com.example.ui.theme.TacticiansForgeTheme

enum class AppTab(
    val key: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    META("meta", R.string.nav_meta, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    TIERS("tiers", R.string.nav_tiers, Icons.Filled.MilitaryTech, Icons.Outlined.MilitaryTech),
    PATCHES("patches", R.string.nav_patches, Icons.AutoMirrored.Filled.Article, Icons.AutoMirrored.Outlined.Article),
    ABOUT("about", R.string.nav_about, Icons.Filled.Info, Icons.Outlined.Info);

    companion object {
        fun fromKey(key: String?): AppTab = when (key?.lowercase()) {
            "tiers" -> TIERS
            "patches" -> PATCHES
            "about", "alerts" -> ABOUT
            else -> META
        }
    }
}

/**
 * The app is a native shell around the live mobile website, so the app
 * and website always show identical, live-synced content (comps, tiers,
 * hex board, skins toggle, favourites stored locally in the WebView).
 * The floating overlay bubble stays fully native.
 */
class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        // Finish a pending install after the user grants install permission.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            AppUpdateCoordinator.onResumeHandlePendingInstall(this@MainActivity)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TacticiansForgeTheme {
                WebsiteShell()
            }
        }
    }
}

@Composable
private fun WebsiteShell() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    val updateState by AppUpdateCoordinator.uiState.collectAsState()

    /* No auto update prompt on launch (Jordon's design): the
       "Check for comp updates" and "Check for app updates" buttons
       below are how updates happen. App updates come from GitHub
       releases now; the dialog's Play Store path is ready for when
       the app is published there. */
    LaunchedEffect(Unit) {
        AppUpdateCoordinator.refreshSettingsSnapshot(context)
    }

    AppUpdatePromptDialog(
        updateState = updateState,
        onDismissLater = {
            scope.launch { AppUpdateCoordinator.dismissPromptModal(context) }
        },
        onDownloadAndInstall = { release ->
            scope.launch { AppUpdateCoordinator.downloadAndInstallRelease(context, release) }
        },
        onInstallReady = {
            val ready = updateState.status as? AppUpdateStatus.ReadyToInstall
            if (ready != null) {
                scope.launch {
                    AppUpdateCoordinator.launchApkInstaller(context, ready.apkFilePath, ready.release)
                }
            }
        },
        onOpenPlayStore = {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + context.packageName))
                )
            }
        },
        onOpenGitHubUpdate = { release ->
            val url = release.htmlUrl.ifBlank { "https://github.com/JSGamingggg/Tactician-s-Forge/releases" }
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
    )

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tactician's Forge",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    when {
                        OverlayController.isRunning.value -> OverlayController.stop(context)
                        !OverlayController.canDrawOverlays(context) -> context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + context.packageName)
                            )
                        )
                        else -> OverlayController.start(context)
                    }
                }) {
                    Icon(
                        imageVector = Icons.Default.BubbleChart,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text("Overlay")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        webView?.evaluateJavascript(
                            "window.__tfRefreshComps && window.__tfRefreshComps()",
                            null
                        )
                    },
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                ) { Text("Check for comp updates") }
                Button(
                    onClick = {
                        scope.launch {
                            AppUpdateCoordinator.checkForUpdates(
                                context = context,
                                userInitiated = true,
                                showInAppModalOnLaunch = true,
                                dispatchOsNotification = false
                            )
                            AppUpdateCoordinator.openPromptModalIfAvailable()
                        }
                    },
                    modifier = Modifier.weight(1f).padding(start = 6.dp)
                ) { Text("Check for app updates") }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            /* Match the mobile website exactly: wide-viewport
                               + overview zoom scaled the page down inside
                               the APK, leaving home half-empty and comp
                               detail blank below the stats. */
                            settings.loadWithOverviewMode = false
                            settings.useWideViewPort = false
                            settings.textZoom = 100
                            settings.setSupportZoom(false)
                            settings.builtInZoomControls = false
                            settings.displayZoomControls = false
                            settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                            clearCache(true)
                            /* Manual update check from the website About
                               page (button only shows inside the app). */
                            addJavascriptInterface(object {
                                @JavascriptInterface
                                fun checkForUpdates() {
                                    scope.launch {
                                        AppUpdateCoordinator.checkForUpdates(
                                            context = context,
                                            userInitiated = true,
                                            showInAppModalOnLaunch = true,
                                            dispatchOsNotification = false
                                        )
                                        AppUpdateCoordinator.openPromptModalIfAvailable()
                                    }
                                }
                            }, "TacticiansForgeApp")
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: WebResourceRequest
                                ): Boolean {
                                    val url = request.url.toString()
                                    return if (url.startsWith("https://js-tft.co.uk")) {
                                        false
                                    } else {
                                        runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                        true
                                    }
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView,
                                    url: String?,
                                    isReload: Boolean
                                ) {
                                    canGoBack = view.canGoBack()
                                }
                            }
                            loadUrl("https://js-tft.co.uk/")
                            webView = this
                        }
                    }
                )
            }
        }
    }
}
