package com.lordxhobo.retube.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lordxhobo.retube.data.Account
import com.lordxhobo.retube.ui.Icons
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav
import com.lordxhobo.retube.ui.Page
import com.lordxhobo.retube.ui.visibleTabs
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.ui.Tab
import com.lordxhobo.retube.ui.components.PillButton
import com.lordxhobo.retube.ui.components.TvFocusable
import com.lordxhobo.retube.ui.screens.HomeTab
import com.lordxhobo.retube.ui.screens.LibraryTab
import com.lordxhobo.retube.ui.screens.LiveTab
import com.lordxhobo.retube.ui.screens.SearchTab
import com.lordxhobo.retube.ui.screens.SettingsTab
import com.lordxhobo.retube.ui.screens.ShortsTab
import com.lordxhobo.retube.ui.screens.SubscriptionsTab

fun Tab.icon(): ImageVector = when (this) {
    Tab.Search -> Icons.Search
    Tab.Home -> Icons.Home
    Tab.Subscriptions -> Icons.Subscriptions
    Tab.Shorts -> Icons.Shorts
    Tab.Live -> Icons.Live
    Tab.Library -> Icons.Library
    Tab.Settings -> Icons.Settings
}

@Composable
fun TabContent(tab: Tab) {
    when (if (tab == Tab.Shorts && Prefs.hideShorts) Tab.Home else tab) {
        Tab.Search -> SearchTab()
        Tab.Home -> HomeTab()
        Tab.Subscriptions -> SubscriptionsTab()
        Tab.Shorts -> ShortsTab()
        Tab.Live -> LiveTab()
        Tab.Library -> LibraryTab()
        Tab.Settings -> SettingsTab()
    }
}

/** Look A: slim icon rail on the left, like YouTube on TV. */
@Composable
fun ShellYouTubeTv() {
    val look = LocalLook.current
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.width(76.dp).fillMaxHeight().padding(top = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                Modifier.size(34.dp, 24.dp).background(look.accent, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Play, null, tint = look.onAccent, modifier = Modifier.size(12.dp)) }
            Spacer(Modifier.height(12.dp))
            for (tab in visibleTabs()) {
                val selected = Nav.tab == tab
                TvFocusable(
                    onClick = { Nav.tab = tab },
                    modifier = Modifier.size(58.dp, 50.dp),
                    ring = true,
                    scaleOnFocus = false,
                    background = if (selected) look.surface else look.bg,
                    focusedBackground = look.text
                ) { focused ->
                    val tint = when {
                        focused -> look.bg
                        selected -> look.text
                        else -> look.textDim
                    }
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(tab.icon(), tab.label, tint = tint, modifier = Modifier.size(20.dp))
                        Text(
                            if (tab == Tab.Subscriptions) "Subs" else tab.label,
                            color = tint, fontSize = 10.sp, maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            AccountBadge(Modifier.padding(bottom = 16.dp))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            TabContent(Nav.tab)
        }
    }
}

/** Look B: pill tabs across the top, like Drift and Bolt. */
@Composable
fun ShellDriftBolt() {
    val look = LocalLook.current
    val pills = listOf(Tab.Home, Tab.Subscriptions, Tab.Shorts, Tab.Live, Tab.Library).filter { it in visibleTabs() }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 20.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(28.dp).background(look.accent, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Play, null, tint = look.onAccent, modifier = Modifier.size(14.dp)) }
            Spacer(Modifier.width(8.dp))
            Text("ReTube", color = look.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.background(look.surface, RoundedCornerShape(50)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (tab in pills) {
                    PillButton(
                        text = tab.label,
                        onClick = { Nav.tab = tab },
                        selected = Nav.tab == tab,
                        height = 32.dp,
                        round = true
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton(null, { Nav.tab = Tab.Search }, icon = Icons.Search, selected = Nav.tab == Tab.Search, round = true)
                PillButton(null, { Nav.tab = Tab.Settings }, icon = Icons.Settings, selected = Nav.tab == Tab.Settings, round = true)
                AccountBadge()
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            TabContent(Nav.tab)
        }
    }
}

@Composable
private fun AccountBadge(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    TvFocusable(
        onClick = { Nav.push(if (Account.signedIn) Page.Profile else Page.SignIn) },
        modifier = modifier.size(34.dp),
        shape = CircleShape,
        background = look.surfaceHi
    ) {
        val avatar = Account.avatar
        if (Account.signedIn && avatar != null) {
            AsyncImage(
                model = avatar, contentDescription = "Account", contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else {
            Icon(Icons.Account, "Account", tint = look.textDim, modifier = Modifier.align(Alignment.Center).size(18.dp))
        }
    }
}
