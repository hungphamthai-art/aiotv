package vn.songtv.app.ui.screens

import vn.aio.core.designsystem.*
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import vn.aio.core.data.Library
import vn.aio.core.data.Media
import vn.aio.core.provider.Section
import vn.aio.core.provider.SearchScope
import vn.aio.core.model.Row as DataRow
import vn.songtv.app.ui.ItemRow
import vn.songtv.app.ui.Nav

private object SearchState {
    var query = ""
    var music = false
    var titles = false
    var results: List<DataRow>? = null
}

/** Opens search in the scope that fits the current area (films in Phim & Series, videos elsewhere). */
fun prepareSearch(mode: vn.songtv.app.ui.Mode) {
    val titles = mode == vn.songtv.app.ui.Mode.CINEMA
    if (SearchState.titles != titles || SearchState.music) {
        SearchState.titles = titles; SearchState.music = false; SearchState.results = null
    }
}

@Composable
fun SearchScreen() {
    var text by rememberSaveable { mutableStateOf(SearchState.query) }
    var music by remember { mutableStateOf(SearchState.music) }
    var titles by remember { mutableStateOf(SearchState.titles) }
    var submitted by remember { mutableStateOf(SearchState.query) }
    var results by remember { mutableStateOf(SearchState.results) }
    var loading by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun run(q: String) {
        val query = q.trim(); if (query.isEmpty()) return
        text = query; submitted = query; keyboard?.hide()
        Library.addSearch(query)
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { run(it) }
        }
    }

    LaunchedEffect(text) {
        if (text.isBlank() || text == submitted) { suggestions = emptyList(); return@LaunchedEffect }
        delay(250)
        suggestions = Media.suggestions(text).take(8)
    }
    LaunchedEffect(submitted, music, titles) {
        if (submitted.isBlank()) return@LaunchedEffect
        if (submitted == SearchState.query && music == SearchState.music && titles == SearchState.titles && SearchState.results != null) {
            results = SearchState.results; return@LaunchedEffect
        }
        loading = true
        results = runCatching {
            Media.search(submitted, when { titles -> SearchScope.TITLES; music -> SearchScope.MUSIC; else -> SearchScope.VIDEOS })
        }.getOrDefault(emptyList())
        SearchState.query = submitted; SearchState.music = music; SearchState.titles = titles; SearchState.results = results
        loading = false
    }
    LaunchedEffect(Unit) { if (submitted.isBlank()) { delay(150); runCatching { fieldFocus.requestFocus() } } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 48.dp, top = 12.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(30.dp))
                    .background(if (focused) Color.White else C.Surface)
                    .border(2.dp, if (focused) Color.White else C.Line, RoundedCornerShape(30.dp))
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = if (focused) Color.Black else C.Text2)
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Text(if (music) "Tìm bài hát, nghệ sĩ, album…" else "Tìm video, kênh…",
                        style = MaterialTheme.typography.titleLarge, color = if (focused) Color.Gray else C.Text3)
                    BasicTextField(
                        value = text, onValueChange = { text = it }, singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(color = if (focused) Color.Black else C.Text),
                        cursorBrush = SolidColor(C.Violet),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { run(text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus).onFocusChanged { focused = it.isFocused },
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Pill("", { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN").putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }, icon = Icons.Rounded.Mic)
            Spacer(Modifier.width(10.dp))
            Pill("Video", { music = false; titles = false }, icon = Icons.Rounded.OndemandVideo, selected = !music && !titles)
            Spacer(Modifier.width(10.dp))
            Pill("Phim & Series", { titles = true; music = false }, icon = Icons.Rounded.Movie, selected = titles)
            Spacer(Modifier.width(10.dp))
            Pill("Âm nhạc", { music = true; titles = false }, icon = Icons.Rounded.LibraryMusic, selected = music)
        }
        Spacer(Modifier.height(18.dp))
        val showSuggest = suggestions.isNotEmpty() && text != submitted
        when {
            showSuggest -> Suggestions(suggestions, Icons.Rounded.Search) { run(it) }
            submitted.isBlank() -> {
                val recent = Library.searches.value
                if (recent.isEmpty()) Message("Tìm gì đó để xem hoặc nghe", "Nhấn OK vào ô tìm kiếm để mở bàn phím, hoặc dùng nút micro.")
                else Suggestions(recent.take(10), Icons.Rounded.History, title = "Tìm kiếm gần đây") { run(it) }
            }
            loading -> Loading()
            results.isNullOrEmpty() -> Message("Không tìm thấy kết quả")
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                items(results!!, key = { it.title }) { r ->
                    ItemRow(r, onOpen = { it, _, _ -> Nav.open(it) }, onLong = { Nav.menuFor.value = it })
                }
            }
        }
    }
}

@Composable
private fun Suggestions(list: List<String>, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String? = null, onPick: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxHeight(), contentPadding = PaddingValues(start = 40.dp, end = 40.dp, bottom = 80.dp)) {
        if (title != null) item {
            Text(title, style = MaterialTheme.typography.titleMedium, color = C.Text2, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
        }
        items(list) { s ->
            Surface(
                onClick = { onPick(s) },
                modifier = Modifier.width(720.dp).padding(vertical = 2.dp),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = C.Text,
                    focusedContainerColor = Color.White, focusedContentColor = Color.Black),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(14.dp))
                    Text(s, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Suppress("unused")
private val keep = Arrangement.spacedBy(1.dp)
