package com.lordxhobo.retube.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lordxhobo.retube.BuildConfig
import com.lordxhobo.retube.data.Account
import com.lordxhobo.retube.data.FeedStore
import com.lordxhobo.retube.data.Shelf
import com.lordxhobo.retube.data.Updater
import com.lordxhobo.retube.ui.components.ShelfList
import com.lordxhobo.retube.ui.components.rememberFeed
import com.lordxhobo.retube.data.DeviceCode
import com.lordxhobo.retube.data.InnerTube
import com.lordxhobo.retube.data.NewPipeRepo
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav
import com.lordxhobo.retube.ui.Page
import com.lordxhobo.retube.ui.components.FocusOnce
import com.lordxhobo.retube.ui.components.Loading
import com.lordxhobo.retube.ui.components.MemCache
import com.lordxhobo.retube.ui.components.Message
import com.lordxhobo.retube.ui.components.PillButton
import com.lordxhobo.retube.ui.components.VideoGrid
import com.lordxhobo.retube.ui.components.rememberLoad

/** Full-screen background for pages drawn over the tabs. */
@Composable
private fun PageSurface(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(LocalLook.current.bg)) { content() }
}

@Composable
fun SignInPage() {
    val look = LocalLook.current
    var code by remember { mutableStateOf<DeviceCode?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val retry = remember { FocusRequester() }

    LaunchedEffect(attempt) {
        error = null
        code = null
        try {
            val c = Account.requestDeviceCode()
            code = c
            if (Account.waitForSignIn(c)) {
                MemCache.clear()
                FeedStore.clear()
                Nav.back()
            } else {
                error = "The code expired. Get a new one to try again."
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Sign-in failed"
        }
    }

    PageSurface {
        val c = code
        val err = error
        when {
            err != null -> Message("Couldn't sign in", err) {
                PillButton("Get a new code", { attempt++ }, primary = true, modifier = Modifier.focusRequester(retry))
                FocusOnce(retry, err)
            }
            c == null -> Loading()
            else -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Sign in to ReTube", color = look.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("On your phone or computer, go to", color = look.textDim, fontSize = 15.sp)
                Text(
                    c.verificationUrl.removePrefix("https://").removePrefix("http://"),
                    color = look.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold
                )
                Text("and enter this code", color = look.textDim, fontSize = 15.sp)
                Text(
                    c.userCode,
                    color = look.onAccent,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                    modifier = Modifier
                        .background(look.accent, RoundedCornerShape(14.dp))
                        .padding(horizontal = 28.dp, vertical = 10.dp)
                )
                Text("This page closes by itself once you're signed in.", color = look.textDim, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun ChannelPage(page: Page.Channel) {
    val look = LocalLook.current
    val first = remember { FocusRequester() }
    var refresh by remember { mutableIntStateOf(0) }
    val load = rememberLoad("channel:${page.id}", refresh) { NewPipeRepo.channel(page.id) }
    PageSurface {
        LoadView(load, { refresh++ }) { ch ->
            FocusOnce(first, ch)
            VideoGrid(
                ch.videos, columns = 4, startPadding = 40.dp, firstFocus = first,
                header = {
                    Row(
                        Modifier.padding(top = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        AsyncImage(
                            model = ch.avatar, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(64.dp).clip(CircleShape).background(look.surface)
                        )
                        Column {
                            Text(ch.name.ifEmpty { page.name }, color = look.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            if (ch.subscribers >= 0) {
                                Text("${NewPipeRepo.compact(ch.subscribers)} subscribers", color = look.textDim, fontSize = 13.sp)
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun PlaylistPage(page: Page.Playlist) {
    val look = LocalLook.current
    val first = remember { FocusRequester() }
    var refresh by remember { mutableIntStateOf(0) }
    val load = rememberLoad("playlist:${page.browseId}", refresh) {
        // Account playlists come through the TV client; public ones through NewPipe search pages.
        val id = page.browseId
        if (id.startsWith("http")) {
            val info = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getInfo(id)
            info.relatedItems.mapNotNull(NewPipeRepo::toItem)
        } else {
            InnerTube.browse(if (id.startsWith("VL") || id.startsWith("FE")) id else "VL$id").shelves.flatMap { it.items }
        }
    }
    PageSurface {
        LoadView(load, { refresh++ }) { items ->
            if (items.isEmpty()) Message("This playlist is empty")
            else {
                FocusOnce(first, items)
                VideoGrid(
                    items, columns = 4, startPadding = 40.dp, firstFocus = first,
                    header = {
                        Text(
                            page.title, color = look.text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                        )
                    }
                )
            }
        }
    }
}

/** Your profile: your channel's videos (if YouTube tells us which it is), playlists and history. */
@Composable
fun ProfilePage() {
    val look = LocalLook.current
    var refresh by remember { mutableIntStateOf(0) }
    val load = rememberFeed("profile", refresh) {
        val ownVideos = parallel({
            val id = InnerTube.ownChannelId() ?: return@parallel null
            Shelf("Your videos", NewPipeRepo.channel(id).videos)
        })
        ownVideos + libraryShelves()
    }
    PageSurface {
        LoadView(load, { refresh++ }) { shelves ->
            ShelfList(
                shelves,
                startPadding = 40.dp,
                header = {
                    Row(
                        Modifier.padding(start = 40.dp, top = 24.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        AsyncImage(
                            model = Account.avatar, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(64.dp).clip(CircleShape).background(look.surface)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(Account.name ?: "Your profile", color = look.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            PillButton("Sign out", {
                                Account.signOut()
                                MemCache.clear()
                                FeedStore.clear()
                                Nav.back()
                            }, height = 30.dp)
                        }
                    }
                }
            )
        }
    }
}

/** A newer build is on GitHub: show what's new and install it. */
@Composable
fun UpdatePage(page: Page.Update) {
    val look = LocalLook.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val primary = remember { FocusRequester() }
    FocusOnce(primary, Unit)

    fun start() {
        if (progress != null) return
        if (!Updater.canInstall(context)) {
            message = if (Updater.openInstallPermission(context))
                "Allow ReTube to install apps, then come back and press Update again."
            else "Allow ReTube under Settings › My Fire TV › Developer options › Install unknown apps, then press Update again."
            return
        }
        progress = 0f
        message = null
        scope.launch {
            runCatching {
                val apk = withContext(Dispatchers.IO) { Updater.download(context, page.info) { p -> progress = p } }
                Updater.install(context, apk)
            }.onFailure { message = "Update failed: ${it.message}" }
            progress = null
        }
    }

    PageSurface {
        Column(
            Modifier.align(Alignment.Center).width(620.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Update available", color = look.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(page.info.name, color = look.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("You have ReTube ${BuildConfig.VERSION_NAME}.", color = look.textDim, fontSize = 13.sp)
            if (page.info.notes.isNotBlank()) {
                Text(
                    page.info.notes, color = look.text, fontSize = 14.sp, lineHeight = 20.sp,
                    modifier = Modifier.background(look.surface, RoundedCornerShape(12.dp)).padding(16.dp).fillMaxWidth()
                )
            }
            val p = progress
            if (p != null) {
                Box(Modifier.fillMaxWidth().height(6.dp).background(look.surface, RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(look.accent, RoundedCornerShape(3.dp)))
                }
                Text("Downloading… ${(p * 100).toInt()}%", color = look.textDim, fontSize = 13.sp)
            }
            val m = message
            if (m != null) Text(m, color = look.text, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Update now", { start() }, primary = true, modifier = Modifier.focusRequester(primary))
                PillButton("Later", { Nav.back() })
            }
        }
    }
}
