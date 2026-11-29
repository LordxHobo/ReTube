package com.lordxhobo.retube

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.lordxhobo.retube.data.UiStyle
import com.lordxhobo.retube.ui.LocalFocusEnabled
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav
import com.lordxhobo.retube.ui.Page
import com.lordxhobo.retube.ui.ReTubeTheme
import com.lordxhobo.retube.ui.Tab
import com.lordxhobo.retube.data.Updater
import com.lordxhobo.retube.ui.darkVersion
import com.lordxhobo.retube.ui.screens.ChannelPage
import com.lordxhobo.retube.ui.screens.ProfilePage
import com.lordxhobo.retube.ui.screens.UpdatePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.lordxhobo.retube.ui.screens.PlaylistPage
import com.lordxhobo.retube.ui.screens.SignInPage
import com.lordxhobo.retube.ui.player.PlayerPage
import com.lordxhobo.retube.ui.player.ShortsPlayerPage
import com.lordxhobo.retube.ui.shell.ShellDriftBolt
import com.lordxhobo.retube.ui.shell.ShellYouTubeTv
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ReTubeTheme { App() }
        }
    }
}

@Composable
private fun App() {
    val look = LocalLook.current
    val pageOpen = Nav.pages.isNotEmpty()

    BackHandler(enabled = pageOpen || Nav.tab != Tab.Home) {
        if (!Nav.back()) Nav.tab = Tab.Home
    }

    Box(Modifier.fillMaxSize().background(look.bg)) {
        CompositionLocalProvider(LocalFocusEnabled provides !pageOpen) {
            if (look.style == UiStyle.DriftBolt) ShellDriftBolt() else ShellYouTubeTv()
        }
        // Only the top page is shown (and only one player exists at a time).
        Nav.pages.lastOrNull()?.let { page ->
            key(page) {
                when (page) {
                    is Page.Player -> CompositionLocalProvider(LocalLook provides look.darkVersion()) { PlayerPage(page) }
                    is Page.ShortsPlayer -> CompositionLocalProvider(LocalLook provides look.darkVersion()) { ShortsPlayerPage(page) }
                    Page.Profile -> ProfilePage()
                    is Page.Update -> UpdatePage(page)
                    is Page.Channel -> ChannelPage(page)
                    is Page.Playlist -> PlaylistPage(page)
                    Page.SignIn -> SignInPage()
                }
            }
        }
    }

    // Look for a newer build shortly after launch.
    LaunchedEffect(Unit) {
        delay(4000)
        val update = runCatching { withContext(Dispatchers.IO) { Updater.check() } }.getOrNull()
        if (update != null && Nav.pages.isEmpty()) Nav.push(Page.Update(update))
    }

    // When the last page closes, put focus back on the card that opened it.
    LaunchedEffect(pageOpen) {
        if (!pageOpen) {
            delay(80)
            runCatching { Nav.returnFocus?.requestFocus() }
        }
    }
}
