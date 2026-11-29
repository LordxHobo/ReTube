package com.lordxhobo.retube.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lordxhobo.retube.data.Account
import com.lordxhobo.retube.data.Feed
import com.lordxhobo.retube.data.History
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.data.InnerTube
import com.lordxhobo.retube.data.ItemKind
import com.lordxhobo.retube.data.NewPipeRepo
import com.lordxhobo.retube.data.Shelf
import com.lordxhobo.retube.data.UiStyle
import com.lordxhobo.retube.data.VideoItem
import com.lordxhobo.retube.ui.Icons
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav
import com.lordxhobo.retube.ui.Page
import com.lordxhobo.retube.ui.components.FocusOnce
import com.lordxhobo.retube.ui.components.Load
import com.lordxhobo.retube.ui.components.Loading
import com.lordxhobo.retube.ui.components.Message
import com.lordxhobo.retube.ui.components.PillButton
import com.lordxhobo.retube.ui.components.ShelfRow
import com.lordxhobo.retube.ui.components.ShelfList
import com.lordxhobo.retube.ui.components.Thumbnail
import com.lordxhobo.retube.ui.components.TvFocusable
import com.lordxhobo.retube.ui.components.VideoGrid
import com.lordxhobo.retube.ui.components.rememberFeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Left padding of content, so rows line up with the shell. */
@Composable
fun contentPadding(): Dp = if (LocalLook.current.style == UiStyle.DriftBolt) 40.dp else 20.dp

/** Focus the first card only the very first time Home loads. */
private var startupFocusDone = false

/** Where each signed-in feed continues, so more loads only when you scroll down. */
object FeedTokens {
    private val tokens = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun put(key: String, token: String?) { if (token == null) tokens.remove(key) else tokens[key] = token }
    fun take(key: String): String? = tokens.remove(key)
}

/** Loads the first page of a signed-in feed (fast), naming untitled rows. */
private fun signedInFeed(browseId: String, untitled: String, pages: Int = 1, key: String? = null): List<Shelf> {
    var feed: Feed = InnerTube.browse(browseId)
    val shelves = feed.shelves.toMutableList()
    var n = 1
    while (n < pages) {
        val token = feed.continuation ?: break
        feed = runCatching { InnerTube.more(token) }.getOrNull() ?: break
        shelves += feed.shelves
        n++
    }
    if (key != null) FeedTokens.put(key, feed.continuation)
    return shelves.map { if (it.title.isEmpty()) it.copy(title = untitled) else it }
}

/** Rows loaded on demand after the first page; call the returned function to load the next page. */
@Composable
private fun rememberMoreShelves(key: String, untitled: String): Pair<List<Shelf>, () -> Unit> {
    var more by remember(key) { mutableStateOf<List<Shelf>>(emptyList()) }
    var busy by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val load: () -> Unit = load@{
        if (busy) return@load
        val token = FeedTokens.take(key) ?: return@load
        busy = true
        scope.launch {
            val feed = withContext(Dispatchers.IO) { runCatching { InnerTube.more(token) }.getOrNull() }
            if (feed != null) {
                FeedTokens.put(key, feed.continuation)
                more = more + feed.shelves.map { if (it.title.isEmpty()) it.copy(title = untitled) else it }
            }
            busy = false
        }
    }
    return more to load
}

/** Runs the row loaders at the same time; rows that fail or come back empty are dropped. */
fun parallel(vararg loaders: () -> Shelf?): List<Shelf> = runBlocking {
    loaders.map { l -> async(Dispatchers.IO) { runCatching { l() }.getOrNull() } }
        .awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
}

/** History, your playlists, Watch later and Liked videos. */
fun libraryShelves(): List<Shelf> = parallel(
    { Shelf("History", InnerTube.browse(InnerTube.HISTORY).shelves.flatMap { it.items }) },
    { Shelf("Your playlists", InnerTube.browse(InnerTube.PLAYLISTS).shelves.flatMap { it.items }.filter { it.kind == ItemKind.Playlist }) },
    { Shelf("Watch later", InnerTube.browse(InnerTube.WATCH_LATER).shelves.flatMap { it.items }) },
    { Shelf("Liked videos", InnerTube.browse(InnerTube.LIKED).shelves.flatMap { it.items }) }
)

@Composable
fun <T> LoadView(
    load: Load<T>,
    onRetry: () -> Unit,
    content: @Composable (T) -> Unit
) {
    when (load) {
        is Load.Loading -> Loading()
        is Load.Failed -> Message("Couldn't load this", load.error) {
            PillButton("Try again", onRetry, primary = true)
        }
        is Load.Done<T> -> content(load.value)
    }
}

@Composable
fun SignInPrompt(what: String) {
    Message("Sign in to see $what", "Use your Google account, the same way the YouTube TV app does.") {
        PillButton("Sign in", { Nav.push(Page.SignIn) }, primary = true)
    }
}

// region Home

private val HOME_CHIPS = listOf(
    "All" to null,
    "Live" to "live",
    "Gaming" to "trending_gaming",
    "Music" to "trending_music",
    "Movies & shows" to "trending_movies_and_shows",
    "Podcasts" to "trending_podcasts_episodes"
)

@Composable
fun HomeTab() {
    val look = LocalLook.current
    var chip by rememberSaveable { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    val signed = Account.signedIn
    val kiosk = HOME_CHIPS[chip].second
    val pad = contentPadding()
    val first = remember { FocusRequester() }

    val load = rememberFeed("home:$kiosk:$signed", refresh) {
        when {
            kiosk != null -> listOf(Shelf("", NewPipeRepo.kiosk(kiosk)))
            signed -> signedInFeed(InnerTube.HOME, "More for you", key = "home")
            // Signed out: YouTube's TV Home in one request, like SmartTube; the charts as backup.
            else -> runCatching { signedInFeed(InnerTube.HOME, "Recommended", key = "home") }.getOrNull()
                ?.takeIf { rows -> rows.sumOf { it.items.size } >= 8 }
                ?: NewPipeRepo.homeShelves()
        }
    }
    val (moreShelves, loadMore) = rememberMoreShelves("home", "More for you")
    // Rows from what you watched in ReTube: instant, no network.
    val local = remember(History.version, signed) { History.homeRows(includeBecause = !signed) }

    val chips: @Composable () -> Unit = {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = pad, end = 40.dp, top = 16.dp, bottom = 4.dp)
        ) {
            itemsIndexed(HOME_CHIPS) { i, (label, _) ->
                PillButton(label, { chip = i }, selected = chip == i, height = 32.dp)
            }
        }
    }

    BackHandler(enabled = chip != 0 && Nav.pages.isEmpty()) { chip = 0 }

    Column(Modifier.fillMaxSize()) {
        if (look.style == UiStyle.YouTubeTV || kiosk != null) chips()
        LoadView(load, { refresh++ }) { loaded ->
            val shelves = if (kiosk == null) local + loaded + moreShelves else loaded
            if (!startupFocusDone) {
                LaunchedEffect(shelves) {
                    delay(150)
                    runCatching { first.requestFocus() }
                    startupFocusDone = true
                }
            }
            if (shelves.isEmpty() || shelves.all { it.items.isEmpty() }) {
                Message("Nothing here right now")
            } else if (kiosk != null) {
                VideoGrid(shelves.first().items, columns = 4, startPadding = pad, firstFocus = first)
            } else if (look.style == UiStyle.DriftBolt) {
                val hero = shelves.flatMap { it.items }.firstOrNull { it.kind == ItemKind.Video || it.kind == ItemKind.Live }
                ShelfList(
                    shelves,
                    startPadding = pad,
                    onEnd = loadMore,
                    header = {
                        Column {
                            if (hero != null) Hero(hero, shelves.flatMap { it.items }, first)
                            Spacer(Modifier.height(8.dp))
                            chips()
                        }
                    }
                )
            } else {
                ShelfList(shelves, startPadding = pad, firstFocus = first, onEnd = loadMore)
            }
        }
    }
}

/** The big featured video at the top of Home in the Drift/Bolt look. */
@Composable
private fun Hero(item: VideoItem, context: List<VideoItem>, focus: FocusRequester) {
    val look = LocalLook.current
    Row(
        Modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TvFocusable(
            onClick = { Nav.returnFocus = focus; Nav.open(item, context) },
            modifier = Modifier.size(384.dp, 216.dp).focusRequester(focus),
            shape = RoundedCornerShape(20.dp),
            scaleOnFocus = false
        ) { Thumbnail(item, Modifier.fillMaxSize()) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val label = when {
                (item.progress ?: 0) in 1..95 -> "CONTINUE WATCHING"
                item.kind == ItemKind.Live -> "LIVE NOW"
                else -> "FOR YOU"
            }
            Text(label, color = look.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            Text(
                item.title, color = look.text, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                lineHeight = 31.sp, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(item.channel, item.meta).filter { it.isNotBlank() }.joinToString(" · "),
                color = look.textDim, fontSize = 13.sp, maxLines = 1
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                PillButton(
                    if ((item.progress ?: 0) in 1..95) "Resume" else "Play",
                    { Nav.returnFocus = focus; Nav.open(item, context) },
                    icon = Icons.Play, primary = true, round = true
                )
                val channelId = item.channelUrl
                if (channelId != null) {
                    PillButton("Channel", { Nav.push(Page.Channel(channelId, item.channel)) }, round = true)
                }
            }
        }
    }
}
// endregion

@Composable
fun SubscriptionsTab() {
    if (!Account.signedIn) { SignInPrompt("your subscriptions"); return }
    var refresh by remember { mutableIntStateOf(0) }
    val load = rememberFeed("subs", refresh) { signedInFeed(InnerTube.SUBSCRIPTIONS, "Latest", key = "subs") }
    val (moreShelves, loadMore) = rememberMoreShelves("subs", "Latest")
    LoadView(load, { refresh++ }) { firstPage ->
        val shelves = firstPage + moreShelves
        if (shelves.isEmpty()) Message("No new videos from your subscriptions")
        else {
            // Subscriptions read best as one big grid of videos, with Shorts as a row on top.
            val shorts = shelves.flatMap { it.items }.filter { it.kind == ItemKind.Short }
            val videos = shelves.flatMap { it.items }.filter { it.kind != ItemKind.Short }
            VideoGrid(
                videos, columns = 4, startPadding = contentPadding(),
                onEnd = loadMore,
                header = {
                    if (shorts.isNotEmpty() && !Prefs.hideShorts) ShelfRow(Shelf("Shorts", shorts.take(20)))
                }
            )
        }
    }
}

@Composable
fun ShortsTab() {
    var refresh by remember { mutableIntStateOf(0) }
    val signed = Account.signedIn
    val load = rememberFeed("shorts:$signed", refresh) {
        // Everything at once, instead of one request after another.
        val parts = parallel(
            { if (signed) Shelf("", signedInFeed(InnerTube.HOME, "", 1).flatMap { it.items }) else null },
            { if (signed) Shelf("", signedInFeed(InnerTube.SUBSCRIPTIONS, "", 1).flatMap { it.items }) else null },
            { Shelf("", NewPipeRepo.shorts()) }
        )
        listOf(Shelf("", parts.flatMap { it.items }.filter { it.kind == ItemKind.Short }.distinctBy { it.id }))
    }
    LoadView(load, { refresh++ }) { loaded ->
        val items = loaded.firstOrNull()?.items ?: emptyList()
        if (items.isEmpty()) Message("No Shorts found")
        else VideoGrid(items, columns = 7, startPadding = contentPadding())
    }
}

@Composable
fun LiveTab() {
    var refresh by remember { mutableIntStateOf(0) }
    val signed = Account.signedIn
    val load = rememberFeed("live:$signed", refresh) {
        parallel(
            {
                if (signed) Shelf("Live from your subscriptions",
                    signedInFeed(InnerTube.SUBSCRIPTIONS, "", 1).flatMap { it.items }.filter { it.kind == ItemKind.Live })
                else null
            },
            { Shelf("Live now", NewPipeRepo.kiosk("live")) }
        )
    }
    LoadView(load, { refresh++ }) { shelves ->
        if (shelves.isEmpty()) Message("Nothing live right now")
        else ShelfList(shelves, startPadding = contentPadding(), header = { Spacer(Modifier.height(12.dp)) })
    }
}

@Composable
fun LibraryTab() {
    if (!Account.signedIn) { SignInPrompt("your history and playlists"); return }
    var refresh by remember { mutableIntStateOf(0) }
    val load = rememberFeed("library", refresh) { libraryShelves() }
    LoadView(load, { refresh++ }) { shelves ->
        if (shelves.isEmpty()) Message("Your library is empty")
        else ShelfList(shelves, startPadding = contentPadding(), header = { Spacer(Modifier.height(12.dp)) })
    }
}

@Composable
fun SearchTab() {
    val look = LocalLook.current
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var next by remember { mutableStateOf<org.schabi.newpipe.extractor.Page?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }

    fun runSearch(q: String) {
        if (q.isBlank()) return
        submitted = q
        loading = true
        error = null
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) { NewPipeRepo.search(q) }
                results = page.items
                next = page.next
            } catch (e: Exception) {
                error = e.message ?: "Search failed"
            }
            loading = false
        }
    }

    fun loadMore() {
        val page = next ?: return
        if (loading) return
        loading = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { NewPipeRepo.searchMore(submitted, page) } }
                .onSuccess { results = results + it.items; next = it.next }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        Row(
            Modifier.padding(start = contentPadding(), end = 40.dp).fillMaxWidth()
                .background(look.surface, RoundedCornerShape(look.chipRadius))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Search, null, tint = look.textDim, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Search YouTube", color = look.textDim, fontSize = 16.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = look.text, fontSize = 16.sp),
                    cursorBrush = SolidColor(look.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(field)
                )
            }
            Spacer(Modifier.width(10.dp))
            PillButton("Search", { runSearch(query) }, primary = true, height = 32.dp)
        }
        if (submitted.isEmpty()) FocusOnce(field, Unit)
        when {
            loading && results.isEmpty() -> Loading()
            error != null -> Message("Search failed", error)
            submitted.isNotEmpty() && results.isEmpty() -> Message("No results for \"$submitted\"")
            else -> VideoGrid(results, columns = 4, startPadding = contentPadding(), onEnd = { loadMore() })
        }
    }
}
