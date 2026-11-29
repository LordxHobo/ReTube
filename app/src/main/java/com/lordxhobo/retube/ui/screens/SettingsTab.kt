package com.lordxhobo.retube.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lordxhobo.retube.BuildConfig
import com.lordxhobo.retube.data.Account
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.data.QUALITY_CHOICES
import com.lordxhobo.retube.data.SPONSOR_CATEGORIES
import com.lordxhobo.retube.data.SkipMode
import com.lordxhobo.retube.data.UiStyle
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav
import com.lordxhobo.retube.ui.Page
import com.lordxhobo.retube.ui.components.MemCache
import com.lordxhobo.retube.ui.components.PillButton

@Composable
fun SettingsTab() {
    val pad = contentPadding()
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(start = pad, end = 40.dp, top = 20.dp, bottom = 40.dp)
    ) {
        item {
            Setting("Account", if (Account.signedIn) "Signed in as ${Account.name ?: "your Google account"}" else "Not signed in") {
                if (Account.signedIn) PillButton("Sign out", { Account.signOut(); MemCache.clear() })
                else PillButton("Sign in", { Nav.push(Page.SignIn) }, primary = true)
            }
        }
        item {
            Setting("Theme", "How ReTube looks. Your place is kept when you switch.") {
                for (s in UiStyle.entries) PillButton(s.label, { Prefs.updateStyle(s) }, selected = Prefs.style == s)
            }
        }
        item {
            Setting("Default quality", "Highest quality videos start at. You can still change it while watching.") {
                for (q in QUALITY_CHOICES) {
                    PillButton(if (q == 0) "Auto (best)" else "${q}p", { Prefs.updateMaxQuality(q) }, selected = Prefs.maxQuality == q)
                }
            }
        }
        item {
            Setting("HDR", "Play HDR versions when your TV supports HDR.") {
                PillButton("On", { Prefs.updatePreferHdr(true) }, selected = Prefs.preferHdr)
                PillButton("Off", { Prefs.updatePreferHdr(false) }, selected = !Prefs.preferHdr)
            }
        }
        item {
            Setting("SponsorBlock", "Skips sponsor segments and other filler, using sponsor.ajay.app.") {
                for (m in SkipMode.entries) PillButton(m.label, { Prefs.updateSkipMode(m) }, selected = Prefs.skipMode == m)
            }
        }
        item {
            Setting("Skip these", null) {
                for ((id, label) in SPONSOR_CATEGORIES) {
                    PillButton(label, { Prefs.toggleCategory(id) }, selected = id in Prefs.enabledCategories)
                }
            }
        }
        item {
            val look = LocalLook.current
            Text("ReTube ${BuildConfig.VERSION_NAME}", color = look.textDim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Setting(title: String, subtitle: String?, options: @Composable () -> Unit) {
    val look = LocalLook.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = look.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (subtitle != null) Text(subtitle, color = look.textDim, fontSize = 13.sp, modifier = Modifier.width(620.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { options() } }
        }
    }
}
