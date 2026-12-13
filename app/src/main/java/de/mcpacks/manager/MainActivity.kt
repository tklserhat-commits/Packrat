// SPDX-License-Identifier: GPL-3.0-only
@file:OptIn(ExperimentalMaterial3Api::class)

package de.mcpacks.manager

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.DocumentsContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import androidx.compose.foundation.horizontalScroll
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.documentfile.provider.DocumentFile
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.sin
import kotlin.math.min
import kotlin.math.max
import kotlin.math.floor
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.abs
import org.json.JSONArray
import java.util.Locale
import java.util.zip.ZipInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.io.File
import androidx.core.content.FileProvider

const val MC = "com.mojang.minecraftpe"
val EXT = setOf("mcpack", "mcworld", "mcaddon", "mctemplate")
val KINDS = listOf("world", "resource", "behavior", "addon", "skin", "template", "other")
val LANGS = listOf("de" to "Deutsch", "en" to "English")

data class Pack(
    val uri: Uri, val file: String, val name: String, val kind: String,
    val version: String, val size: Long, val icon: Bitmap?, val modified: Long = 0
)

fun formatSize(b: Long): String = when {
    b >= 1_073_741_824L -> String.format(Locale.getDefault(), "%.2f GB", b / 1_073_741_824.0)
    b >= 1_048_576L -> String.format(Locale.getDefault(), "%.1f MB", b / 1_048_576.0)
    else -> String.format(Locale.getDefault(), "%d KB", (b + 1023) / 1024)
}

fun emoji(k: String) = when (k) {
    "world" -> "🌍"; "resource" -> "🎨"; "behavior" -> "⚙️"
    "addon" -> "📦"; "skin" -> "👕"; "template" -> "📋"; else -> "📄"
}

fun kindRes(k: String) = when (k) {
    "world" -> R.string.kind_world; "resource" -> R.string.kind_resource
    "behavior" -> R.string.kind_behavior; "addon" -> R.string.kind_addon
    "skin" -> R.string.kind_skin; "template" -> R.string.kind_template
    else -> R.string.kind_other
}

class Settings(private val prefs: SharedPreferences) {
    var theme by mutableStateOf(prefs.getInt("theme", 0))            // 0 System, 1 Hell, 2 Dunkel
    var dynamic by mutableStateOf(prefs.getBoolean("dynamic", true))
    var previews by mutableStateOf(prefs.getBoolean("previews", true))
    var grouped by mutableStateOf(prefs.getBoolean("grouped", true))
    var sortMode by mutableStateOf(prefs.getInt("sortMode", if (prefs.getBoolean("sortSize", false)) 1 else 0)) // 0 Name, 1 Groesse, 2 Datum
    var lang by mutableStateOf(prefs.getString("lang", "") ?: "")
    var showSummary by mutableStateOf(prefs.getBoolean("showSummary", true))
    var showStoreButton by mutableStateOf(prefs.getBoolean("showStoreButton", true))
    fun save() {
        prefs.edit().putInt("theme", theme).putBoolean("dynamic", dynamic)
            .putBoolean("previews", previews).putBoolean("grouped", grouped)
            .putInt("sortMode", sortMode).putString("lang", lang).putBoolean("showSummary", showSummary)
            .putBoolean("showStoreButton", showStoreButton).apply()
    }
}

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        val lang = base.getSharedPreferences("p", Context.MODE_PRIVATE).getString("lang", "") ?: ""
        // Alte, nicht mehr vorhandene Sprachen (es, fr, tr) wie "System" behandeln
        if (lang != "de" && lang != "en") { super.attachBaseContext(base); return }
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(Locale(lang))
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val d = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && d != null) {
            openInMc(this, d)
            finish()
            return
        }
        enableEdgeToEdge()
        val s = Settings(getSharedPreferences("p", Context.MODE_PRIVATE))
        setContent { AppTheme(s) { App(s) } }
    }
}

@Composable
fun AppTheme(s: Settings, content: @Composable () -> Unit) {
    val dark = when (s.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val view = LocalView.current
    val scheme = when {
        s.dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    SideEffect {
        val w = (view.context as? Activity)?.window
        if (w != null) WindowCompat.getInsetsController(w, view).isAppearanceLightStatusBars = !dark
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(s: Settings) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("p", Context.MODE_PRIVATE) }
    var packs by remember { mutableStateOf<List<Pack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var selected by remember { mutableStateOf<Set<Uri>>(emptySet()) }
    var confirmSelected by remember { mutableStateOf(false) }
    var shareList by remember { mutableStateOf<List<Pack>?>(null) }
    var shareZip by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    // Import-Warteschlange: Minecraft nimmt immer nur eine Datei auf einmal an
    var queue by remember { mutableStateOf<List<Pack>>(emptyList()) }
    var queueTotal by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<Pair<Pack, Manifest>?>(null) }
    var choosing by remember { mutableStateOf<Pair<Pack, List<Manifest>>?>(null) }
    var editName by remember { mutableStateOf("") }
    var editText by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showStore by rememberSaveable { mutableStateOf(false) }
    var storeDirty by remember { mutableStateOf(false) }
    var treeUri by remember { mutableStateOf(prefs.getString("tree", null)) }

    var fileUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var refreshing by remember { mutableStateOf(false) }
    var pullOffset by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val pullConn = remember(threshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pullOffset > 0f && available.y < 0f) {
                    val c = maxOf(available.y, -pullOffset)
                    pullOffset += c
                    return Offset(0f, c)
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && available.y > 0f && !refreshing) {
                    pullOffset = minOf(pullOffset + available.y * 0.5f, threshold * 1.6f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullOffset >= threshold && !refreshing) refreshing = true
                pullOffset = 0f
                return Velocity.Zero
            }
        }
    }

    fun load(docs: () -> List<DocumentFile>) {
        scope.launch {
            loading = true; progress = null; selected = emptySet()
            val files = withContext(Dispatchers.IO) { docs() }
            packs = files.mapIndexed { i, doc ->
                progress = (i + 1) to files.size
                withContext(Dispatchers.IO) { cachedParse(ctx, doc) }
            }
            loading = false; loaded = true
        }
    }

    // Pull-to-refresh: liest Ordner bzw. zuletzt gewaehlte Dateien komplett neu ein
    suspend fun refresh() {
        val tree = treeUri
        val docs: (() -> List<DocumentFile>)? = when {
            tree != null -> ({ scanTree(ctx, Uri.parse(tree)) })
            fileUris.isNotEmpty() -> ({ fileUris.mapNotNull { DocumentFile.fromSingleUri(ctx, it) } })
            else -> null
        }
        if (docs != null) {
            packs = withContext(Dispatchers.IO) { docs().map { cachedParse(ctx, it) } }
            loaded = true
        }
    }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            try { refresh() } finally { refreshing = false }
        }
    }

    val treeContract = remember {
        object : ActivityResultContracts.OpenDocumentTree() {
            override fun createIntent(context: Context, input: Uri?): Intent =
                super.createIntent(context, input).addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                )
        }
    }
    val treeLauncher = rememberLauncherForActivityResult(treeContract) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: Exception) {
                try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            }
            prefs.edit().putString("tree", uri.toString()).apply()
            treeUri = uri.toString()
            load { scanTree(ctx, uri) }
        }
    }
    val filesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            fileUris = uris
            load { uris.mapNotNull { DocumentFile.fromSingleUri(ctx, it) } }
        }
    }
    LaunchedEffect(Unit) {
        treeUri?.let { u -> load { scanTree(ctx, Uri.parse(u)) } }
    }

    var toDelete by remember { mutableStateOf<Pack?>(null) }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_msg, p.name, p.file)) },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            try { DocumentsContract.deleteDocument(ctx.contentResolver, p.uri) } catch (_: Exception) { false }
                        }
                        if (ok) {
                            packs = packs.filter { it.uri != p.uri }
                            android.widget.Toast.makeText(ctx, R.string.deleted, android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(ctx, R.string.delete_failed, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    val cmp: Comparator<Pack> = when (s.sortMode) {
        1 -> compareByDescending<Pack> { it.size }
        2 -> compareByDescending<Pack> { it.modified }
        else -> compareBy<Pack> { it.name.lowercase() }
    }
    val shown = packs
        .filter { (filter == null || it.kind == filter) &&
                (query.isBlank() || it.name.contains(query, true) || it.file.contains(query, true)) }
        .let { l ->
            if (s.grouped) l.sortedWith(compareBy<Pack> { KINDS.indexOf(it.kind) }.then(cmp)) else l.sortedWith(cmp)
        }

    val chosen = shown.filter { it.uri in selected }
    fun toggle(uri: Uri) { selected = if (uri in selected) selected - uri else selected + uri }

    fun installNext() {
        val next = queue.firstOrNull() ?: return
        queue = queue.drop(1)
        openInMc(ctx, next.uri)
    }
    fun startQueue(list: List<Pack>) {
        if (list.isEmpty()) return
        queue = list; queueTotal = list.size; selected = emptySet()
        installNext()
    }

    fun openEditor(p: Pack, m: Manifest) {
        editName = m.name; editText = m.description; editing = p to m
    }
    fun startEdit(p: Pack) {
        scope.launch {
            val found = withContext(Dispatchers.IO) { loadManifests(ctx, p.uri) }
            when (found.size) {
                0 -> android.widget.Toast.makeText(ctx, R.string.edit_failed, android.widget.Toast.LENGTH_LONG).show()
                1 -> openEditor(p, found[0])
                else -> choosing = p to found
            }
        }
    }

    choosing?.let { (p, found) ->
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text(stringResource(R.string.choose_pack)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    found.forEach { m ->
                        TextButton(onClick = { choosing = null; openEditor(p, m) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(m.name)
                                Text(m.path.joinToString(" › ") { it.removeSuffix("/manifest.json") },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    editing?.let { (p, manifest) ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.edit_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(editName, { editName = it }, label = { Text(stringResource(R.string.edit_name)) })
                    OutlinedTextField(editText, { editText = it }, label = { Text(stringResource(R.string.edit_desc)) })
                }
            },
            confirmButton = {
                TextButton(enabled = editName.isNotBlank(), onClick = {
                    editing = null
                    val name = editName
                    val text = editText
                    scope.launch {
                        val updated = withContext(Dispatchers.IO) {
                            if (saveHeader(ctx, p.uri, manifest.path, name, text))
                                DocumentFile.fromSingleUri(ctx, p.uri)?.let { cachedParse(ctx, it) }
                            else null
                        }
                        if (updated != null) packs = packs.map { if (it.uri == p.uri) updated else it }
                        android.widget.Toast.makeText(ctx, if (updated != null) R.string.saved else R.string.edit_failed,
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    shareList?.let { list ->
        AlertDialog(
            onDismissRequest = { if (!sharing) shareList = null },
            title = { Text(stringResource(R.string.share_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(ctx.resources.getQuantityString(R.plurals.share_n_msg, list.size, list.size, formatSize(list.sumOf { it.size })))
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !sharing) { shareZip = !shareZip },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.share_zip))
                            Text(stringResource(R.string.share_zip_sub), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = shareZip, onCheckedChange = { shareZip = it }, enabled = !sharing)
                    }
                    if (sharing) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = !sharing, onClick = {
                    sharing = true
                    val zip = shareZip
                    scope.launch {
                        val intent = withContext(Dispatchers.IO) {
                            try { buildShareIntent(ctx, list, zip) } catch (_: Exception) { null }
                        }
                        sharing = false
                        if (intent != null) {
                            shareList = null
                            selected = emptySet()
                            ctx.startActivity(Intent.createChooser(intent, ctx.getString(R.string.share))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } else {
                            Toast.makeText(ctx, R.string.share_failed, Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(stringResource(R.string.share)) }
            },
            dismissButton = { TextButton(enabled = !sharing, onClick = { shareList = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (confirmSelected) {
        AlertDialog(
            onDismissRequest = { confirmSelected = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(ctx.resources.getQuantityString(R.plurals.delete_n_msg, chosen.size, chosen.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSelected = false
                    val targets = chosen
                    selected = emptySet()
                    scope.launch {
                        val gone = withContext(Dispatchers.IO) {
                            targets.filter {
                                try { DocumentsContract.deleteDocument(ctx.contentResolver, it.uri) } catch (_: Exception) { false }
                            }.map { it.uri }.toSet()
                        }
                        packs = packs.filter { it.uri !in gone }
                        val msg = if (gone.size == targets.size) ctx.getString(R.string.deleted)
                            else ctx.getString(R.string.delete_failed)
                        android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmSelected = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (showStore) {
        StoreScreen(
            treeUri = treeUri, scope = scope,
            onBack = { showStore = false; if (storeDirty) { storeDirty = false; refreshing = true } },
            // Fertig, waehrend der Store noch offen ist -> beim Verlassen neu einlesen, sonst sofort
            onDownloaded = { if (showStore) { storeDirty = true } else { refreshing = true } }
        )
    } else if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            s = s,
            folder = treeUri?.let { Uri.decode(it).substringAfterLast(':') } ?: stringResource(R.string.not_selected),
            summary = stringResource(R.string.total_size, packs.size, formatSize(packs.sumOf { it.size })),
            onBack = { showSettings = false },
            onPick = { treeLauncher.launch(null) },
            onForget = {
                prefs.edit().remove("tree").apply()
                treeUri = null; packs = emptyList(); loaded = false
            }
        )
    } else {
        BackHandler(enabled = chosen.isNotEmpty()) { selected = emptySet() }
        Scaffold(
            topBar = {
                if (chosen.isNotEmpty()) TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.selected_n, chosen.size), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatSize(chosen.sumOf { it.size }), style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    navigationIcon = { TextButton(onClick = { selected = emptySet() }) { Text("✕", fontSize = 20.sp) } },
                    actions = {
                        TextButton(onClick = { selected = shown.map { it.uri }.toSet() }) { Text(stringResource(R.string.select_all)) }
                        TextButton(onClick = { shareList = chosen }) { Text(stringResource(R.string.share)) }
                        TextButton(onClick = { startQueue(chosen) }) { Text(stringResource(R.string.install_short)) }
                        TextButton(onClick = { confirmSelected = true }) { Text("🗑️", fontSize = 20.sp) }
                    }
                ) else TopAppBar(
                    title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
                    actions = {
                        TextButton(onClick = { treeLauncher.launch(null) }) { Text("📁", fontSize = 20.sp) }
                        TextButton(onClick = { filesLauncher.launch(arrayOf("*/*")) }) { Text("➕", fontSize = 20.sp) }
                        if (s.showStoreButton) TextButton(onClick = { showStore = true }) { Text("🛒", fontSize = 20.sp) }
                        TextButton(onClick = { showSettings = true }) { Text("⚙️", fontSize = 20.sp) }
                    }
                )
            }
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                if (packs.isNotEmpty()) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search)) }, singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    val present = KINDS.filter { k -> packs.any { it.kind == k } }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item { FilterChip(filter == null, { filter = null }, { Text(stringResource(R.string.all_n, packs.size)) }) }
                        items(present) { k ->
                            FilterChip(filter == k, { filter = if (filter == k) null else k },
                                { Text("${emoji(k)} ${stringResource(kindRes(k))} (${packs.count { it.kind == k }})") })
                        }
                    }
                    val sum = stringResource(R.string.total_size, packs.size, formatSize(packs.sumOf { it.size })) +
                        if (shown.size != packs.size)
                            " · " + stringResource(R.string.total_shown, shown.size, formatSize(shown.sumOf { it.size }))
                        else ""
                    if (s.showSummary) Text(sum, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(pullConn)) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            progress?.let { (done, total) -> Text(stringResource(R.string.loading_n, done, total)) }
                        }
                    }
                    packs.isEmpty() -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("📦", fontSize = 56.sp)
                            Text(
                                stringResource(if (loaded) R.string.no_files else R.string.pick_prompt),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Button(onClick = { treeLauncher.launch(null) }) { Text(stringResource(R.string.choose_folder)) }
                            OutlinedButton(onClick = { filesLauncher.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.choose_files)) }
                        }
                    }
                    shown.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("🔍", fontSize = 56.sp)
                            Text(stringResource(R.string.no_results), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    else -> LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        var last = ""
                        shown.forEach { p ->
                            if (s.grouped && filter == null && p.kind != last) {
                                last = p.kind
                                val k = p.kind
                                item(key = "h$k") {
                                    Text("${emoji(k)}  ${stringResource(kindRes(k))}", style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 8.dp))
                                }
                            }
                            item(key = p.uri.toString()) {
                                PackCard(p, s.previews, chosen.isNotEmpty(), p.uri in selected, { toggle(p.uri) },
                                    { openInMc(ctx, p.uri) }, { toDelete = p },
                                    if (p.file.endsWith(".mcpack", true) || p.file.endsWith(".mcaddon", true)) ({ startEdit(p) }) else null)
                            }
                        }
                    }
                }
                if (refreshing || pullOffset > 0f) {
                    val size = 40.dp
                    val sizePx = with(LocalDensity.current) { size.toPx() }
                    Surface(
                        shape = CircleShape, shadowElevation = 4.dp,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.align(Alignment.TopCenter).size(size)
                            .offset { IntOffset(0, ((if (refreshing) threshold else pullOffset) - sizePx).toInt()) }
                    ) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            if (refreshing) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            else CircularProgressIndicator(
                                progress = { (pullOffset / threshold).coerceIn(0f, 1f) },
                                modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp
                            )
                        }
                    }
                }
                }
                if (queueTotal > 0 && queue.isNotEmpty()) {
                    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.queue_status, queueTotal - queue.size, queueTotal),
                                    style = MaterialTheme.typography.titleSmall)
                                Text(queue.first().name, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { queue = emptyList(); queueTotal = 0 }) { Text(stringResource(R.string.cancel)) }
                            Button(onClick = { installNext() }) { Text(stringResource(R.string.queue_next)) }
                        }
                    }
                }
            }
        }
    }
}

const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
val STORES = listOf(
    "CurseForge" to "https://www.curseforge.com/minecraft-bedrock/addons",
    "MCPEDL" to "https://mcpedl.com"
)

// Einfacher Werbeblocker: Anfragen an bekannte Werbe- und Tracking-Domains werden mit leerer Antwort beantwortet
val AD_HOSTS = setOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
    "googletagservices.com", "googletagmanager.com", "google-analytics.com", "adnxs.com", "adsrvr.org",
    "taboola.com", "outbrain.com", "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com",
    "openx.net", "amazon-adsystem.com", "adform.net", "smartadserver.com", "casalemedia.com",
    "indexww.com", "moatads.com", "scorecardresearch.com", "quantserve.com", "advertising.com",
    "media.net", "yieldmo.com", "3lift.com", "sharethrough.com", "bidswitch.net", "contextweb.com",
    "lijit.com", "sovrn.com", "teads.tv", "connatix.com", "adthrive.com", "mediavine.com",
    "ezoic.net", "ezoic.com", "popads.net", "propellerads.com", "exoclick.com", "adsterra.com",
    "juicyads.com", "trafficjunky.com", "hilltopads.net", "onclickads.net", "clickadu.com",
    "revcontent.com", "mgid.com", "zemanta.com", "adroll.com", "hotjar.com", "adsafeprotected.com",
    "serving-sys.com", "2mdn.net", "demdex.net", "everesttech.net", "tapad.com", "rlcdn.com"
)

// Peter Lowe's Ad and tracking server list (pgl.yoyo.org), Hosts-Format. Wird heruntergeladen,
// im App-Speicher abgelegt und hoechstens einmal pro Woche aktualisiert. Ohne Netz gilt die eingebaute Liste.
object AdList {
    // Datei -> URL. Die erste Datei bleibt adlist.txt, damit schon geladene Listen weiter genutzt werden.
    val LISTS = listOf(
        "adlist.txt" to "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
        "adlist2.txt" to "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    )
    @Volatile var hosts: Set<String> = AD_HOSTS
    @Volatile var loaded = 0

    // Prueft den Host und alle uebergeordneten Domains (a.b.c.com -> b.c.com -> c.com)
    fun isAd(host: String?): Boolean {
        if (host == null) return false
        var h = host.lowercase()
        val set = hosts
        while (true) {
            if (h in set) return true
            val i = h.indexOf('.')
            if (i < 0) return false
            h = h.substring(i + 1)
        }
    }

    private fun parse(text: String): Set<String> {
        val out = HashSet<String>(8192)
        for (raw in text.lineSequence()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val host = line.split(Regex("\\s+")).last().lowercase()
            if ('.' in host && host != "localhost" && host.none { it == '/' || it == ':' } &&
                !host.all { it.isDigit() || it == '.' }) out.add(host)
        }
        return out
    }

    fun load(ctx: Context) {
        val all = HashSet<String>(100_000)
        for ((name, url) in LISTS) {
            try {
                val file = File(ctx.filesDir, name)
                val stale = !file.exists() || System.currentTimeMillis() - file.lastModified() > 7L * 24 * 3600 * 1000
                if (stale) {
                    try {
                        val c = URL(url).openConnection() as HttpURLConnection
                        c.connectTimeout = 15000; c.readTimeout = 30000
                        if (c.responseCode == 200) {
                            val tmp = File(ctx.filesDir, "$name.tmp")
                            c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                            // Nur uebernehmen, wenn die Datei plausibel gross ist
                            if (tmp.length() > 10_000) tmp.copyTo(file, overwrite = true)
                            tmp.delete()
                        }
                        c.disconnect()
                    } catch (_: Exception) {}
                }
                if (file.exists()) {
                    val set = parse(file.readText())
                    if (set.size > 500) all.addAll(set)
                }
            } catch (_: Exception) {}
        }
        if (all.size > 500) { hosts = all + AD_HOSTS; loaded = all.size }
    }
}

// Versteckt uebrig gebliebene Werbeflaechen der bekannten Anzeigen-Skripte
const val HIDE_ADS_JS = "(function(){if(document.getElementById('lyr-ads'))return;" +
    "var a=['ins.adsbygoogle','[class*=adsbygoogle]','[id*=google_ads]','[id^=div-gpt-ad]','[id^=aswift]'," +
    "'iframe[src*=doubleclick]','iframe[src*=googlesyndication]','iframe[src*=adnxs]','iframe[src*=amazon-adsystem]'," +
    "'[data-ad-slot]','[data-ad-unit]','[data-ad-client]','[data-google-query-id]','[aria-label=Advertisement]'," +
    "'[id^=ad-]','[id^=ad_]','[class^=ad-]','[class*=\" ad-\"]','[class^=ad_]','[class*=\" ad_\"]'," +
    "'[class~=ad]','[class~=ads]','[class~=advert]','[class~=advertisement]','[id=ads]','[id=ad]'," +
    "'[class*=ezoic]','[id*=ezoic]','[class*=mediavine]','[id*=mediavine]','[class*=adthrive]','[id*=adthrive]'," +
    "'[class*=taboola]','[id*=taboola]','[class*=outbrain]','[id*=outbrain]'];" +
    "var s=document.createElement('style');s.id='lyr-ads';" +
    "s.textContent=a.join(',')+'{display:none!important;height:0!important;min-height:0!important}';" +
    "(document.head||document.documentElement).appendChild(s);})();"

fun normUrl(s: String): String { val u = s.trim(); return if (u.contains("://")) u else "https://$u" }
fun hostOf(u: String): String = (Uri.parse(u).host ?: "").removePrefix("www.")
fun siteLabel(u: String): String = (Uri.parse(u).host ?: u).removePrefix("www.")
data class Site(val name: String, val url: String) { val label: String get() = name.ifBlank { siteLabel(url) } }

// Versteckt gaengige Cookie-Banner (nur Ausblenden, kein Klick auf "Akzeptieren")
const val HIDE_COOKIES_JS = "(function(){var a=['#onetrust-consent-sdk','#onetrust-banner-sdk','#CybotCookiebotDialog'," +
    "'.qc-cmp2-container','.fc-consent-root','#cookiebanner','.cc-window','.cookie-banner','.cookie-consent'," +
    "'.cookie-notice','#cookie-banner','#cookie-notice','#cookie-consent','[id*=cookie-banner]'," +
    "'[class*=cookie-banner]','[id*=cookie-consent]','[class*=cookie-consent]'];" +
    "var s=document.createElement('style');" +
    "s.textContent=a.map(function(x){return x+':not(html):not(body)'}).join(',')+'{display:none!important}';" +
    "document.head&&document.head.appendChild(s);})();"

// Dunkle Darstellung fuer Webseiten (wie Dark Reader im Filter-Modus): Seite invertieren, Bilder/Videos zurueckdrehen
const val DARK_JS = "(function(){if(document.getElementById('lyr-dark'))return;" +
    "var s=document.createElement('style');s.id='lyr-dark';" +
    "s.textContent='html{background:#fff!important;filter:invert(1) hue-rotate(180deg)!important}" +
    "img,picture,video,canvas,iframe,svg image{filter:invert(1) hue-rotate(180deg)!important}';" +
    "(document.head||document.documentElement).appendChild(s);})();"

// Link-Weiterleiter mit Werbeblocker-Erkennung: dort Blocker und Banner-Ausblenden nicht eingreifen lassen
val ADLINK_HOSTS = setOf(
    "linkvertise.com", "link-to.net", "link-center.net", "link-target.net", "direct-link.net", "up-to-down.net",
    "linkvertise.download", "adf.ly", "ouo.io", "ouo.press", "shrinkme.io", "shrinkearn.com", "exe.io", "fc.lc",
    "gplinks.co", "bc.vc", "adshrink.it", "cuty.io", "droplink.co", "shorte.st", "sub2unlock.com"
)
fun noBlock(host: String, ex: Set<String>): Boolean =
    host in ex || ADLINK_HOSTS.any { host == it || host.endsWith("." + it) }

fun applyMode(w: WebView, desktop: Boolean) {
    w.settings.userAgentString = if (desktop) DESKTOP_UA else null
    w.settings.useWideViewPort = desktop
    w.settings.loadWithOverviewMode = desktop
}

@Composable
fun StoreScreen(treeUri: String?, scope: CoroutineScope, onBack: () -> Unit, onDownloaded: () -> Unit) {
    val ctx = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var desktop by rememberSaveable { mutableStateOf(true) }
    var dl by remember { mutableStateOf<Triple<String, Long, Long>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var adblock by rememberSaveable { mutableStateOf(true) }
    var blocked by remember { mutableStateOf(0) }
    var listSize by remember { mutableStateOf(0) }
    var showUrl by remember { mutableStateOf(false) }
    var customUrl by rememberSaveable { mutableStateOf("") }
    var customName by rememberSaveable { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Site?>(null) }
    var renameText by remember { mutableStateOf("") }
    val sp = remember { ctx.getSharedPreferences("p", Context.MODE_PRIVATE) }
    var sites by remember {
        mutableStateOf(try {
            val a = JSONArray(sp.getString("sites", "[]"))
            List(a.length()) { i ->
                val o = a.get(i)
                if (o is JSONObject) Site(o.optString("n"), o.getString("u")) else Site("", o.toString())
            }
        } catch (_: Exception) { emptyList<Site>() })
    }
    fun saveSites(l: List<Site>) {
        sites = l
        val arr = JSONArray()
        l.forEach { arr.put(JSONObject().put("n", it.name).put("u", it.url)) }
        sp.edit().putString("sites", arr.toString()).apply()
    }
    var cookies by rememberSaveable { mutableStateOf(true) }
    var autoOpen by remember { mutableStateOf(sp.getBoolean("autoopen", false)) }
    var exceptions by remember { mutableStateOf(sp.getStringSet("adexc", emptySet())?.toSet() ?: emptySet()) }
    var curUrl by remember { mutableStateOf("") }
    var canBack by remember { mutableStateOf(false) }
    var canFwd by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(100) }
    val sysDark = isSystemInDarkTheme()
    var darkWeb by remember { mutableStateOf(if (sp.contains("darkweb")) sp.getBoolean("darkweb", false) else sysDark) }
    fun setExceptions(x: Set<String>) { exceptions = x; sp.edit().putStringSet("adexc", HashSet(x)).apply() }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { AdList.load(ctx) }
        listSize = AdList.loaded
    }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    fun savePage() {
        val u = curUrl
        if (!u.startsWith("http")) return
        if (sites.any { it.url == u }) {
            saveSites(sites.filter { it.url != u })
            toast(ctx.getString(R.string.store_page_removed))
        } else {
            val t = (web?.title ?: "").split(" - ", " | ", " – ").first().trim().take(24)
            saveSites(sites + Site(t, u))
            toast(ctx.getString(R.string.store_page_saved))
        }
    }

    fun startDownload(url: String, ua: String, cd: String?, mime: String?, referer: String?) {
        if (!url.startsWith("http")) return
        if (treeUri == null) { toast(ctx.getString(R.string.store_no_folder)); return }
        if (busy) return
        val wanted = URLUtil.guessFileName(url, cd, mime).replace(Regex("[\\\\/:*?\"<>|]"), "_")
        busy = true; dl = Triple(wanted, 0L, -1L)
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                downloadToFolder(ctx, Uri.parse(treeUri), wanted, url, ua, referer) { d, t -> dl = Triple(wanted, d, t) }
            }
            busy = false; dl = null
            if (saved != null) {
                toast(ctx.getString(R.string.store_saved, saved)); onDownloaded()
                if (autoOpen && saved.substringAfterLast('.', "").lowercase() in EXT) {
                    val uri = withContext(Dispatchers.IO) {
                        DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri))?.findFile(saved)?.uri
                    }
                    if (uri != null) openInMc(ctx, uri)
                }
            } else toast(ctx.getString(R.string.store_failed))
        }
    }

    DisposableEffect(Unit) { onDispose { web?.destroy() } }
    BackHandler {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else onBack()
    }

    if (showUrl) {
        fun go(save: Boolean) {
            if (customUrl.isBlank()) return
            val u = normUrl(customUrl)
            if (save) {
                val old = sites.find { it.url == u }
                val site = Site(customName.trim().ifBlank { old?.name ?: "" }, u)
                saveSites(if (old != null) sites.map { if (it.url == u) site else it } else sites + site)
            }
            web?.loadUrl(u)
            showUrl = false
        }
        AlertDialog(
            onDismissRequest = { showUrl = false },
            title = { Text(stringResource(R.string.store_custom)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(customUrl, { customUrl = it }, singleLine = true,
                        label = { Text(stringResource(R.string.store_custom_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(customName, { customName = it }, singleLine = true,
                        label = { Text(stringResource(R.string.store_name_hint)) })
                    if (sites.isNotEmpty()) {
                        Text(stringResource(R.string.store_my_sites), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline)
                        sites.forEach { site ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(site.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { renameText = site.name; renaming = site }) { Text("✏") }
                                TextButton(onClick = { saveSites(sites - site) }) { Text("✕") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = customUrl.isNotBlank(), onClick = { go(true) }) { Text(stringResource(R.string.save)) }
                    TextButton(enabled = customUrl.isNotBlank(), onClick = { go(false) }) { Text(stringResource(R.string.store_open)) }
                }
            },
            dismissButton = { TextButton(onClick = { showUrl = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    renaming?.let { r ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.store_rename)) },
            text = {
                OutlinedTextField(renameText, { renameText = it }, singleLine = true,
                    label = { Text(stringResource(R.string.store_name_hint)) })
            },
            confirmButton = {
                TextButton(onClick = {
                    saveSites(sites.map { if (it.url == r.url) Site(renameText.trim(), r.url) else it })
                    renaming = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.store), fontWeight = FontWeight.Bold) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←", fontSize = 24.sp) } }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                STORES.forEach { (n, u) -> FilterChip(false, { web?.loadUrl(u) }, { Text(n) }) }
                sites.forEach { site -> FilterChip(false, { web?.loadUrl(site.url) }, { Text(site.label) }) }
                FilterChip(desktop, {
                    desktop = !desktop
                    web?.let { applyMode(it, desktop); it.reload() }
                }, { Text("🖥 " + stringResource(R.string.store_desktop)) })
                FilterChip(adblock, {
                    adblock = !adblock
                    web?.reload()
                }, { Text("🛡 " + stringResource(R.string.store_adblock) + if (adblock && blocked > 0) " · $blocked" else "") })
                if (adblock && hostOf(curUrl).isNotEmpty()) {
                    val off = noBlock(hostOf(curUrl), exceptions)
                    FilterChip(off, {
                        val h = hostOf(curUrl)
                        setExceptions(if (h in exceptions) exceptions - h else exceptions + h)
                        web?.reload()
                    }, { Text("⏸ " + stringResource(R.string.store_adblock_off_here)) })
                }
                FilterChip(cookies, {
                    cookies = !cookies
                    web?.reload()
                }, { Text("🍪 " + stringResource(R.string.store_cookies)) })
                FilterChip(darkWeb, {
                    darkWeb = !darkWeb
                    sp.edit().putBoolean("darkweb", darkWeb).apply()
                    web?.reload()
                }, { Text("🌙 " + stringResource(R.string.store_dark)) })
                FilterChip(autoOpen, {
                    autoOpen = !autoOpen
                    sp.edit().putBoolean("autoopen", autoOpen).apply()
                }, { Text("▶ " + stringResource(R.string.store_autoopen)) })
                FilterChip(false, { customUrl = ""; customName = ""; showUrl = true }, { Text("🔗 " + stringResource(R.string.store_custom)) })
                if (listSize > 0) Text(stringResource(R.string.store_adlist, listSize),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { web?.goBack() }, enabled = canBack) { Text("◀") }
                IconButton(onClick = { web?.goForward() }, enabled = canFwd) { Text("▶") }
                IconButton(onClick = { web?.reload() }) { Text("⟳") }
                Text(curUrl.removePrefix("https://").removePrefix("http://").removePrefix("www."),
                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                        .clickable { customUrl = curUrl; customName = ""; showUrl = true }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = { savePage() }, enabled = curUrl.startsWith("http")) {
                    Text(if (sites.any { it.url == curUrl }) "★" else "☆", fontSize = 20.sp)
                }
            }
            if (progress < 100) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { c ->
                    WebView(c).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.setSupportMultipleWindows(true)
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        applyMode(this, desktop)
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                                if (adblock && !noBlock(hostOf(curUrl), exceptions) && AdList.isAd(r.url.host)) {
                                    blocked++
                                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                }
                                return null
                            }
                            override fun onPageStarted(v: WebView, u: String?, f: Bitmap?) {
                                curUrl = u ?: ""
                                if (adblock && !noBlock(hostOf(curUrl), exceptions)) v.evaluateJavascript(HIDE_ADS_JS, null)
                            }
                            override fun doUpdateVisitedHistory(v: WebView, u: String?, isReload: Boolean) {
                                if (u != null) curUrl = u
                                canBack = v.canGoBack(); canFwd = v.canGoForward()
                            }
                            override fun onPageCommitVisible(v: WebView, u: String?) {
                                if (darkWeb) v.evaluateJavascript(DARK_JS, null)
                                if (adblock && !noBlock(hostOf(curUrl), exceptions)) v.evaluateJavascript(HIDE_ADS_JS, null)
                            }
                            override fun onPageFinished(v: WebView, u: String?) {
                                val free = noBlock(hostOf(curUrl), exceptions)
                                if (adblock && !free) v.evaluateJavascript(HIDE_ADS_JS, null)
                                if (cookies && !free) v.evaluateJavascript(HIDE_COOKIES_JS, null)
                                if (darkWeb) v.evaluateJavascript(DARK_JS, null)
                                canBack = v.canGoBack(); canFwd = v.canGoForward()
                            }
                            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                                val sc = r.url.scheme
                                if (sc != "http" && sc != "https") return true
                                // Weiterleitungen und Klicks auf Werbe-Hosts abfangen
                                if (adblock && !noBlock(hostOf(curUrl), exceptions) && AdList.isAd(r.url.host)) { blocked++; return true }
                                return false
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView, p: Int) { progress = p }
                            // Neue Fenster: Werbe-Popups verwerfen, echte Links im selben Fenster oeffnen
                            override fun onCreateWindow(v: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                                val tmp = WebView(v.context)
                                tmp.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(t: WebView, r: WebResourceRequest): Boolean {
                                        val web = r.url.scheme == "http" || r.url.scheme == "https"
                                        val ad = adblock && !noBlock(hostOf(curUrl), exceptions) && AdList.isAd(r.url.host)
                                        if (ad) blocked++
                                        else if (web && (isUserGesture || !adblock)) v.loadUrl(r.url.toString())
                                        android.os.Handler(android.os.Looper.getMainLooper()).post { t.destroy() }
                                        return true
                                    }
                                }
                                (resultMsg.obj as WebView.WebViewTransport).webView = tmp
                                resultMsg.sendToTarget()
                                return true
                            }
                        }
                        setDownloadListener { url, ua, cd, mime, _ -> startDownload(url, ua, cd, mime, this.url) }
                        loadUrl(STORES[0].second)
                        web = this
                    }
                }
            )
            dl?.let { (name, done, total) ->
                Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.store_downloading, name), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                        if (total > 0) LinearProgressIndicator(progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(if (total > 0) "${formatSize(done)} / ${formatSize(total)}" else formatSize(done),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// Laedt die Datei direkt in den gewaehlten Ordner. Gibt den gespeicherten Dateinamen zurueck, bei Fehler null.
fun downloadToFolder(
    ctx: Context, tree: Uri, wanted: String, url: String, ua: String, referer: String?,
    onProgress: (Long, Long) -> Unit
): String? {
    val dir = DocumentFile.fromTreeUri(ctx, tree) ?: return null
    var created: DocumentFile? = null
    return try {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", ua)
            CookieManager.getInstance().getCookie(url)?.let { setRequestProperty("Cookie", it) }
            if (referer != null) setRequestProperty("Referer", referer)
        }
        if (conn.responseCode !in 200..299) { conn.disconnect(); return null }
        val total = conn.contentLengthLong
        // Freien Namen suchen: name.ext, name (1).ext, ...
        val base = wanted.substringBeforeLast('.', wanted)
        val ext = if (wanted.contains('.')) "." + wanted.substringAfterLast('.') else ""
        var name = wanted
        var n = 1
        while (dir.findFile(name) != null) { name = "$base ($n)$ext"; n++ }
        val f = dir.createFile("application/octet-stream", name) ?: run { conn.disconnect(); return null }
        created = f
        var done = 0L
        var lastReport = 0L
        conn.inputStream.use { input ->
            ctx.contentResolver.openOutputStream(f.uri)!!.use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = input.read(buf)
                    if (r < 0) break
                    out.write(buf, 0, r)
                    done += r
                    if (done - lastReport >= 256 * 1024) { lastReport = done; onProgress(done, total) }
                }
            }
        }
        conn.disconnect()
        // Manche Provider haengen ".bin" an unbekannte Endungen an -> zurueckbenennen
        if (f.name != name && f.name?.endsWith(".bin") == true && !name.endsWith(".bin")) {
            try { f.renameTo(name) } catch (_: Exception) {}
        }
        f.name ?: name
    } catch (_: Exception) {
        try { created?.delete() } catch (_: Exception) {}
        null
    }
}

@Composable
fun SettingsScreen(s: Settings, folder: String, summary: String, onBack: () -> Unit, onPick: () -> Unit, onForget: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings), fontWeight = FontWeight.Bold) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←", fontSize = 24.sp) } }
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle(stringResource(R.string.design))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark).forEachIndexed { i, l ->
                    FilterChip(s.theme == i, { s.theme = i; s.save() }, { Text(stringResource(l)) })
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                SettingSwitch(stringResource(R.string.dynamic), stringResource(R.string.dynamic_sub), s.dynamic) { s.dynamic = it; s.save() }
            }

            SectionTitle(stringResource(R.string.display))
            SettingSwitch(stringResource(R.string.summary), stringResource(R.string.summary_sub), s.showSummary) { s.showSummary = it; s.save() }
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingSwitch(stringResource(R.string.store_button), stringResource(R.string.store_button_sub), s.showStoreButton) { s.showStoreButton = it; s.save() }
            SettingSwitch(stringResource(R.string.previews), stringResource(R.string.previews_sub), s.previews) { s.previews = it; s.save() }
            SettingSwitch(stringResource(R.string.group), stringResource(R.string.group_sub), s.grouped) { s.grouped = it; s.save() }
            Text(stringResource(R.string.sort), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.sort_name, R.string.sort_size, R.string.sort_date).forEachIndexed { i, l ->
                    FilterChip(s.sortMode == i, { s.sortMode = i; s.save() }, { Text(stringResource(l)) })
                }
            }

            SectionTitle(stringResource(R.string.folder))
            Text(stringResource(R.string.current_folder, folder), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onPick) { Text(stringResource(R.string.change)) }
                OutlinedButton(onClick = onForget) { Text(stringResource(R.string.forget)) }
            }

            SectionTitle(stringResource(R.string.language))
            val act = LocalContext.current as? Activity
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { LangChip(s, "", stringResource(R.string.lang_system), act) }
                items(LANGS) { (code, label) -> LangChip(s, code, label, act) }
            }

            SectionTitle(stringResource(R.string.about))
            Text(stringResource(R.string.app_name) + " 1.0", style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.about_text),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(R.string.disclaimer),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline
            )
            Text(
                "GPL-3.0",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
fun LangChip(s: Settings, code: String, label: String, act: Activity?) {
    FilterChip(s.lang == code, {
        if (s.lang != code) { s.lang = code; s.save(); act?.recreate() }
    }, { Text(label) })
}

@Composable
fun SectionTitle(t: String) {
    Text(t, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp))
}

@Composable
fun SettingSwitch(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PackCard(
    p: Pack, showPreview: Boolean, selecting: Boolean, isSelected: Boolean, onToggle: () -> Unit,
    onInstall: () -> Unit, onDelete: () -> Unit, onEdit: (() -> Unit)?
) {
    ElevatedCard(
        Modifier.fillMaxWidth().combinedClickable(onClick = { if (selecting) onToggle() }, onLongClick = onToggle),
        colors = if (isSelected) CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            else CardDefaults.elevatedCardColors()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (showPreview && p.icon != null) {
                    Image(
                        bitmap = p.icon.asImageBitmap(), contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(60.dp).clip(RoundedCornerShape(10.dp))
                    )
                } else {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        Alignment.Center
                    ) { Text(emoji(p.kind), fontSize = 22.sp) }
                }
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(
                        if (p.version.isNotEmpty()) "v${p.version}" else null,
                        formatSize(p.size)
                    ).joinToString(" · ")
                    Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(p.file, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.outline)
                }
            }
            if (!selecting) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onInstall, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.install)) }
                if (onEdit != null) TextButton(onClick = onEdit) { Text("✏️", fontSize = 18.sp) }
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

fun scanTree(ctx: Context, uri: Uri): List<DocumentFile> {
    val found = mutableListOf<DocumentFile>()
    fun walk(dir: DocumentFile, depth: Int) {
        for (f in dir.listFiles()) {
            if (f.isDirectory && depth < 3) walk(f, depth + 1)
            else if (f.isFile && (f.name ?: "").substringAfterLast('.', "").lowercase() in EXT) found.add(f)
        }
    }
    try { DocumentFile.fromTreeUri(ctx, uri)?.let { walk(it, 0) } } catch (_: Exception) {}
    return found
}

fun decodeIcon(b: ByteArray): Bitmap? {
    if (b.size > 4_000_000) return null
    return try {
        val bmp = BitmapFactory.decodeByteArray(b, 0, b.size) ?: return null
        val max = 192
        if (bmp.width > max || bmp.height > max) {
            val sc = max.toFloat() / maxOf(bmp.width, bmp.height)
            Bitmap.createScaledBitmap(
                bmp, (bmp.width * sc).toInt().coerceAtLeast(1), (bmp.height * sc).toInt().coerceAtLeast(1), true
            )
        } else bmp
    } catch (_: Throwable) { null }
}

fun isIconName(n: String): Boolean {
    val base = n.substringAfterLast('/').lowercase()
    return base == "pack_icon.png" || base == "pack_icon.jpg" || base == "pack_icon.jpeg" || base.startsWith("world_icon.")
}

// Sucht das Icon in beliebiger Ordnertiefe und in verschachtelten Packs (.mcaddon).
// Das am weitesten oben liegende Bild gewinnt. Der Stream wird hier bewusst nicht geschlossen,
// weil er bei verschachtelten Packs zum aeusseren Archiv gehoert.
fun findIcon(zis: ZipInputStream, nesting: Int = 0): Pair<Int, Bitmap>? {
    var best: Pair<Int, Bitmap>? = null
    try {
        var e = zis.nextEntry
        while (e != null) {
            val n = e.name
            val ext = n.substringAfterLast('.', "").lowercase()
            var hit: Pair<Int, Bitmap>? = null
            if (!e.isDirectory && isIconName(n)) {
                val rank = nesting * 100 + n.count { it == '/' }
                if (best == null || rank < best!!.first) {
                    decodeIcon(zis.readBytes())?.let { hit = rank to it }
                }
            } else if (nesting < 2 && (ext in EXT || ext == "zip")) {
                hit = findIcon(ZipInputStream(zis), nesting + 1)
            }
            hit?.let { h -> if (best == null || h.first < best!!.first) best = h }
            zis.closeEntry()
            e = zis.nextEntry
        }
    } catch (_: Exception) {}
    return best
}

// Vorschau fuer Skin-Packs ohne pack_icon: Kopf des ersten Skins aus skins.json.
// Skins mit eigener Form werden anhand der geometry.json von vorne gezeichnet.
fun skinHead(ctx: Context, uri: Uri): Bitmap? {
    try {
        var skins: String? = null
        var geometry: String? = null
        val pngs = mutableMapOf<String, ByteArray>()
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val zis = ZipInputStream(input)
            var e = zis.nextEntry
            var total = 0L
            while (e != null) {
                val base = e.name.substringAfterLast('/')
                if (base == "skins.json") skins = zis.readBytes().toString(Charsets.UTF_8).removePrefix("\uFEFF")
                else if (base == "geometry.json") geometry = zis.readBytes().toString(Charsets.UTF_8).removePrefix("\uFEFF")
                else if (base.endsWith(".png", true) && total < 8_000_000L) {
                    val b = zis.readBytes()
                    total += b.size
                    pngs[base] = b
                }
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        val skin = JSONObject(skins ?: return null).getJSONArray("skins").getJSONObject(0)
        val bytes = pngs[skin.getString("texture").substringAfterLast('/')] ?: return null
        val tex = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val custom = try {
            geometry?.let { drawModelHead(tex, JSONObject(it), skin.optString("geometry")) }
        } catch (_: Exception) { null }
        return custom ?: if (tex.width >= 64 && tex.height >= 32) drawHead(tex) else null
    } catch (_: Throwable) { return null }
}

// Ein Dreieck des Modells: drei Punkte (x, y, z) und ihre Texturpixel (u, v)
class Tri(val p: Array<DoubleArray>, val t: Array<DoubleArray>)

fun vec(a: JSONArray?, i: Int) = a?.optDouble(i, 0.0) ?: 0.0

// Dreht einen Punkt um den Drehpunkt (Reihenfolge X, Y, Z, wie in Blockbench)
fun rotate(p: DoubleArray, rot: JSONArray?, pivot: DoubleArray) {
    if (rot == null) return
    val rx = Math.toRadians(-vec(rot, 0)); val ry = Math.toRadians(-vec(rot, 1)); val rz = Math.toRadians(vec(rot, 2))
    var x = p[0] - pivot[0]; var y = p[1] - pivot[1]; var z = p[2] - pivot[2]
    val y1 = y * cos(rx) - z * sin(rx); z = y * sin(rx) + z * cos(rx); y = y1
    val x1 = x * cos(ry) + z * sin(ry); z = -x * sin(ry) + z * cos(ry); x = x1
    val x2 = x * cos(rz) - y * sin(rz); y = x * sin(rz) + y * cos(rz); x = x2
    p[0] = x + pivot[0]; p[1] = y + pivot[1]; p[2] = z + pivot[2]
}

// Intern wird x gespiegelt (wie in Blockbench), vorne ist -z
fun pivotOf(a: JSONArray?) = doubleArrayOf(-vec(a, 0), vec(a, 1), vec(a, 2))

fun addQuad(out: MutableList<Tri>, p: List<DoubleArray>, t: List<DoubleArray>) {
    for (i in 1 until p.size - 1) out.add(Tri(arrayOf(p[0], p[i], p[i + 1]), arrayOf(t[0], t[i], t[i + 1])))
}

fun addCube(out: MutableList<Tri>, c: JSONObject, boneMirror: Boolean, boneInflate: Double) {
    val o = c.optJSONArray("origin") ?: return
    val size = c.optJSONArray("size") ?: return
    val w = vec(size, 0); val h = vec(size, 1); val d = vec(size, 2)
    val inf = c.optDouble("inflate", boneInflate)
    val x0 = -(vec(o, 0) + w) - inf; val x1 = -vec(o, 0) + inf
    val y0 = vec(o, 1) - inf; val y1 = vec(o, 1) + h + inf
    val z0 = vec(o, 2) - inf; val z1 = vec(o, 2) + d + inf
    val mirror = c.optBoolean("mirror", boneMirror)
    val box = c.optJSONArray("uv")
    val perFace = c.optJSONObject("uv")
    val pivot = c.optJSONArray("pivot")?.let { pivotOf(it) }
        ?: doubleArrayOf((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)
    // Ecken jeweils: oben links, oben rechts, unten rechts, unten links. "north" (vorne) zuletzt.
    fun face(name: String, corners: Array<DoubleArray>) {
        var u: Double; var v: Double; var du: Double; var dv: Double
        if (box != null) {
            val bu = vec(box, 0); val bv = vec(box, 1)
            val side = if (!mirror) name else when (name) { "east" -> "west"; "west" -> "east"; else -> name }
            when (side) {
                "east" -> { u = bu; v = bv + d; du = d; dv = h }
                "north" -> { u = bu + d; v = bv + d; du = w; dv = h }
                "west" -> { u = bu + d + w; v = bv + d; du = d; dv = h }
                "south" -> { u = bu + 2 * d + w; v = bv + d; du = w; dv = h }
                "up" -> { u = bu + d; v = bv; du = w; dv = d }
                else -> { u = bu + d + w; v = bv; du = w; dv = d }
            }
            if (mirror) { u += du; du = -du }
        } else {
            val f = perFace?.optJSONObject(name) ?: return
            val uv = f.optJSONArray("uv") ?: return
            val s = f.optJSONArray("uv_size")
            u = vec(uv, 0); v = vec(uv, 1)
            du = if (s != null) vec(s, 0) else if (name == "east" || name == "west") d else w
            dv = if (s != null) vec(s, 1) else if (name == "up" || name == "down") d else h
        }
        if (du == 0.0 || dv == 0.0) return
        val p = corners.map { it.copyOf().also { q -> rotate(q, c.optJSONArray("rotation"), pivot) } }
        addQuad(out, p, listOf(doubleArrayOf(u, v), doubleArrayOf(u + du, v),
            doubleArrayOf(u + du, v + dv), doubleArrayOf(u, v + dv)))
    }
    fun pt(x: Double, y: Double, z: Double) = doubleArrayOf(x, y, z)
    face("south", arrayOf(pt(x0, y1, z1), pt(x1, y1, z1), pt(x1, y0, z1), pt(x0, y0, z1)))
    face("down", arrayOf(pt(x1, y0, z0), pt(x0, y0, z0), pt(x0, y0, z1), pt(x1, y0, z1)))
    face("up", arrayOf(pt(x1, y1, z1), pt(x0, y1, z1), pt(x0, y1, z0), pt(x1, y1, z0)))
    face("east", arrayOf(pt(x1, y1, z1), pt(x1, y1, z0), pt(x1, y0, z0), pt(x1, y0, z1)))
    face("west", arrayOf(pt(x0, y1, z0), pt(x0, y1, z1), pt(x0, y0, z1), pt(x0, y0, z0)))
    face("north", arrayOf(pt(x1, y1, z0), pt(x0, y1, z0), pt(x0, y0, z0), pt(x1, y0, z0)))
}

// Freie 3D-Netze: Dreiecke und Vierecke mit eigenen Texturkoordinaten
fun addMesh(out: MutableList<Tri>, mesh: JSONObject, texW: Double, texH: Double) {
    val pos = mesh.optJSONArray("positions") ?: return
    val uvs = mesh.optJSONArray("uvs") ?: return
    val normalized = mesh.optBoolean("normalized_uvs", false)
    fun add(corners: List<Pair<Int, Int>>) {
        val p = corners.map { pivotOf(pos.getJSONArray(it.first)) }
        val t = corners.map {
            val uv = uvs.getJSONArray(it.second)
            if (normalized) doubleArrayOf(vec(uv, 0) * texW, (1 - vec(uv, 1)) * texH)
            else doubleArrayOf(vec(uv, 0), texH - vec(uv, 1))
        }
        addQuad(out, p, t)
    }
    val polys = mesh.optJSONArray("polys")
    if (polys != null) {
        for (i in 0 until polys.length()) {
            val poly = polys.getJSONArray(i)
            add((0 until poly.length()).map { poly.getJSONArray(it).getInt(0) to poly.getJSONArray(it).getInt(2) })
        }
    } else {
        val n = if (mesh.optString("polys") == "quad_list") 4 else 3
        for (i in 0 until pos.length() / n) add((i * n until i * n + n).map { it to it })
    }
}

// Zeichnet den Kopf von vorne. Ein Tiefenpuffer sorgt dafuer, dass vorne Liegendes gewinnt.
fun drawModelHead(tex: Bitmap, geo: JSONObject, id: String): Bitmap? {
    var model: JSONObject? = null
    var texW = 64.0
    var texH = 64.0
    val list = geo.optJSONArray("minecraft:geometry")
    if (list != null) {
        for (i in 0 until list.length()) {
            val m = list.getJSONObject(i)
            val d = m.getJSONObject("description")
            if (d.optString("identifier") == id) {
                model = m; texW = d.optDouble("texture_width", 64.0); texH = d.optDouble("texture_height", 64.0)
            }
        }
    } else {
        val keys = geo.keys()
        while (keys.hasNext()) {
            val key = keys.next() as String
            if (key == id || key.startsWith("$id:")) {
                val m = geo.getJSONObject(key)
                model = m; texW = m.optDouble("texturewidth", 64.0); texH = m.optDouble("textureheight", 64.0)
            }
        }
    }
    val array = model?.optJSONArray("bones") ?: return null
    val bones = (0 until array.length()).map { array.getJSONObject(it) }
    val byName = bones.associateBy { it.optString("name").lowercase() }
    // Kopfknochen: "head", sonst alles mit "head" oder "kopf" im Namen
    val roots = if ("head" in byName) setOf("head") else byName.keys.filter {
        (it.contains("head") || it.contains("kopf")) && !it.contains("armor")
    }.toSet()

    // Kette vom Knochen bis zum Kopf; null, wenn der Knochen nicht zum Kopf gehoert
    fun chain(bone: JSONObject): List<JSONObject>? {
        val path = mutableListOf<JSONObject>()
        var b: JSONObject? = bone
        var found = -1
        while (b != null && path.size < 32) {
            path.add(b)
            if (b.optString("name").lowercase() in roots) found = path.size
            b = byName[b.optString("parent").lowercase()]
        }
        return if (roots.isEmpty()) path else if (found > 0) path.take(found) else null
    }

    val tris = mutableListOf<Tri>()
    for (bone in bones) {
        val path = chain(bone) ?: continue
        val own = mutableListOf<Tri>()
        val cubes = bone.optJSONArray("cubes")
        if (cubes != null) for (i in 0 until cubes.length())
            addCube(own, cubes.getJSONObject(i), bone.optBoolean("mirror", false), bone.optDouble("inflate", 0.0))
        bone.optJSONObject("poly_mesh")?.let { addMesh(own, it, texW, texH) }
        // Ecken werden von mehreren Dreiecken geteilt, deshalb vor dem Drehen kopieren
        for (tri in own) {
            val p = Array(3) { tri.p[it].copyOf() }
            for (b in path) {
                val rot = b.optJSONArray("rotation") ?: b.optJSONArray("bind_pose_rotation")
                val pivot = pivotOf(b.optJSONArray("pivot"))
                for (q in p) rotate(q, rot, pivot)
            }
            tris.add(Tri(p, tri.t))
        }
    }
    if (tris.isEmpty()) return null

    val points = tris.flatMap { it.p.toList() }
    val left = points.minOf { -it[0] }; val right = points.maxOf { -it[0] }
    val bottom = points.minOf { it[1] }; val top = points.maxOf { it[1] }
    val span = max(right - left, top - bottom)
    if (span <= 0) return null
    val k = 192 / span
    val dx = (192 - (right - left) * k) / 2
    val dy = (192 - (top - bottom) * k) / 2

    val tw = tex.width; val th = tex.height
    val texels = IntArray(tw * th)
    tex.getPixels(texels, 0, tw, 0, 0, tw, th)
    val pixels = IntArray(192 * 192)
    val depth = DoubleArray(192 * 192) { Double.MAX_VALUE }
    var drawn = false
    for (tri in tris) {
        val x = DoubleArray(3) { dx + (-tri.p[it][0] - left) * k }
        val y = DoubleArray(3) { dy + (top - tri.p[it][1]) * k }
        val area = (x[1] - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (y[1] - y[0])
        if (abs(area) < 0.01) continue
        val fromX = max(0, floor(min(x[0], min(x[1], x[2]))).toInt())
        val toX = min(191, ceil(max(x[0], max(x[1], x[2]))).toInt())
        val fromY = max(0, floor(min(y[0], min(y[1], y[2]))).toInt())
        val toY = min(191, ceil(max(y[0], max(y[1], y[2]))).toInt())
        for (py in fromY..toY) for (px in fromX..toX) {
            val cx = px + 0.5; val cy = py + 0.5
            val a = ((x[1] - cx) * (y[2] - cy) - (x[2] - cx) * (y[1] - cy)) / area
            val b = ((x[2] - cx) * (y[0] - cy) - (x[0] - cx) * (y[2] - cy)) / area
            val c = 1 - a - b
            if (a < -1e-6 || b < -1e-6 || c < -1e-6) continue
            val z = a * tri.p[0][2] + b * tri.p[1][2] + c * tri.p[2][2]
            val i = py * 192 + px
            if (z > depth[i] + 1e-6) continue
            val u = ((a * tri.t[0][0] + b * tri.t[1][0] + c * tri.t[2][0]) * tw / texW).toInt().coerceIn(0, tw - 1)
            val v = ((a * tri.t[0][1] + b * tri.t[1][1] + c * tri.t[2][1]) * th / texH).toInt().coerceIn(0, th - 1)
            val color = texels[v * tw + u]
            if (color ushr 24 < 26) continue
            pixels[i] = color or (0xFF shl 24)
            depth[i] = z
            drawn = true
        }
    }
    return if (drawn) Bitmap.createBitmap(pixels, 192, 192, Bitmap.Config.ARGB_8888) else null
}

fun drawHead(skin: Bitmap): Bitmap {
    val u = skin.width / 64
    val head = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(head)
    val dst = android.graphics.Rect(0, 0, 192, 192)
    canvas.drawBitmap(skin, android.graphics.Rect(8 * u, 8 * u, 16 * u, 16 * u), dst, null)
    // Hutebene nur zeichnen, wenn sie durchsichtige Pixel hat (alte Skins fuellen sie sonst deckend)
    val seeThrough = (40 * u until 48 * u).any { x -> (8 * u until 16 * u).any { y -> skin.getPixel(x, y) ushr 24 < 255 } }
    if (seeThrough) canvas.drawBitmap(skin, android.graphics.Rect(40 * u, 8 * u, 48 * u, 16 * u), dst, null)
    return head
}

// Zwischenspeicher: jede Datei wird nur neu gelesen, wenn sie neu ist oder sich geaendert hat.
const val CACHE_VERSION = 3

fun cachedParse(ctx: Context, doc: DocumentFile): Pack {
    val size = doc.length()
    val modified = doc.lastModified()
    val key = "$CACHE_VERSION|${doc.uri}|$size|$modified"
    val id = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        .joinToString("") { "%02x".format(it) }
    val dir = java.io.File(ctx.cacheDir, "packs").apply { mkdirs() }
    val meta = java.io.File(dir, "$id.json")
    val img = java.io.File(dir, "$id.png")
    try {
        if (meta.exists()) {
            val j = JSONObject(meta.readText())
            val icon = if (j.getBoolean("icon")) BitmapFactory.decodeFile(img.path) else null
            if (icon != null || !j.getBoolean("icon")) {
                return Pack(doc.uri, j.getString("file"), j.getString("name"), j.getString("kind"),
                    j.getString("version"), size, icon, modified)
            }
        }
    } catch (_: Exception) {}
    val p = parse(ctx, doc).copy(modified = modified)
    try {
        // Nicht speichern, wenn die Datei gerade nicht lesbar ist
        ctx.contentResolver.openInputStream(doc.uri)?.use {
            p.icon?.let { bmp -> img.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) } }
            meta.writeText(
                JSONObject().put("file", p.file).put("name", p.name).put("kind", p.kind)
                    .put("version", p.version).put("icon", p.icon != null).toString()
            )
        }
    } catch (_: Exception) {}
    return p
}

fun parse(ctx: Context, doc: DocumentFile): Pack {
    val fileName = doc.name ?: ctx.getString(R.string.unknown)
    val ext = fileName.substringAfterLast('.', "").lowercase()
    var name = fileName.substringBeforeLast('.')
    var version = ""
    var icon: Bitmap? = null
    var kind = when (ext) { "mcworld" -> "world"; "mcaddon" -> "addon"; "mctemplate" -> "template"; else -> "other" }
    var gotManifest = false
    try {
        ZipInputStream(ctx.contentResolver.openInputStream(doc.uri)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val n = e.name
                if (ext == "mcworld" && n == "levelname.txt") {
                    val t = zis.readBytes().toString(Charsets.UTF_8).trim()
                    if (t.isNotEmpty()) name = t
                } else if (ext == "mcpack" && !gotManifest &&
                    (n == "manifest.json" || (n.count { it == '/' } == 1 && n.endsWith("/manifest.json")))) {
                    gotManifest = true
                    try {
                        val j = JSONObject(zis.readBytes().toString(Charsets.UTF_8))
                        val hdr = j.getJSONObject("header")
                        val nm = hdr.optString("name", "")
                        if (nm.isNotEmpty() && !nm.startsWith("pack.")) name = nm
                        val v = hdr.optJSONArray("version")
                        if (v != null) version = (0 until v.length()).joinToString(".") { v.get(it).toString() }
                        val mods = j.optJSONArray("modules")
                        val types = (0 until (mods?.length() ?: 0)).map { mods!!.getJSONObject(it).optString("type") }
                        kind = when {
                            "resources" in types -> "resource"
                            "data" in types || "script" in types || "client_data" in types -> "behavior"
                            "skin_pack" in types -> "skin"
                            "world_template" in types -> "template"
                            else -> "other"
                        }
                    } catch (_: Exception) {}
                } else if (icon == null && n.count { it == '/' } <= 1 && isIconName(n)) {
                    icon = decodeIcon(zis.readBytes())
                }
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
    } catch (_: Exception) {}
    if (icon == null) {
        try {
            ctx.contentResolver.openInputStream(doc.uri)?.use { icon = findIcon(ZipInputStream(it))?.second }
        } catch (_: Exception) {}
    }
    if (icon == null && kind == "skin") icon = skinHead(ctx, doc.uri)
    return Pack(doc.uri, fileName, name, kind, version, doc.length(), icon)
}

// Ein bearbeitbares Manifest. path fuehrt durch verschachtelte Archive bis zur manifest.json.
class Manifest(val path: List<String>, val name: String, val description: String)

fun readManifest(zip: ZipFile, entry: ZipEntry): JSONObject =
    JSONObject(zip.getInputStream(entry).use { it.readBytes() }.toString(Charsets.UTF_8).removePrefix("﻿"))

fun isNestedPack(n: String) = n.substringAfterLast('.', "").lowercase().let { it == "mcpack" || it == "mcaddon" || it == "zip" }

// Alle Manifeste im Archiv, auch in Unterordnern und eingepackten Packs
fun listManifests(src: File, tmpDir: File, prefix: List<String> = emptyList()): List<Manifest> {
    val found = mutableListOf<Manifest>()
    ZipFile(src).use { zip ->
        for (e in zip.entries()) {
            if (e.isDirectory) continue
            if (e.name.substringAfterLast('/') == "manifest.json") {
                try {
                    val header = readManifest(zip, e).getJSONObject("header")
                    found.add(Manifest(prefix + e.name, header.optString("name"), header.optString("description")))
                } catch (_: Exception) {}
            } else if (prefix.size < 2 && isNestedPack(e.name)) {
                val inner = File.createTempFile("inner", ".zip", tmpDir)
                try {
                    zip.getInputStream(e).use { i -> inner.outputStream().use { i.copyTo(it) } }
                    found.addAll(listManifests(inner, tmpDir, prefix + e.name))
                } catch (_: Exception) {
                } finally { inner.delete() }
            }
        }
    }
    return found
}

// Schreibt eine Kopie des Archivs, in der nur Name und Beschreibung eines Manifests geaendert sind
fun rewriteManifest(src: File, dst: File, path: List<String>, name: String, description: String) {
    ZipFile(src).use { zip ->
        val target = zip.getEntry(path[0]) ?: error("missing ${path[0]}")
        ZipOutputStream(dst.outputStream()).use { out ->
            for (e in zip.entries()) {
                out.putNextEntry(ZipEntry(e.name))
                if (e.name != target.name) {
                    zip.getInputStream(e).use { it.copyTo(out) }
                } else if (path.size == 1) {
                    val json = readManifest(zip, e)
                    json.getJSONObject("header").put("name", name).put("description", description)
                    out.write(json.toString(2).toByteArray(Charsets.UTF_8))
                } else {
                    // Eingepacktes Pack auspacken, aendern und wieder einsetzen
                    val inner = File.createTempFile("inner", ".zip", dst.parentFile)
                    val changed = File.createTempFile("changed", ".zip", dst.parentFile)
                    try {
                        zip.getInputStream(e).use { i -> inner.outputStream().use { i.copyTo(it) } }
                        rewriteManifest(inner, changed, path.drop(1), name, description)
                        changed.inputStream().use { it.copyTo(out) }
                    } finally { inner.delete(); changed.delete() }
                }
                out.closeEntry()
            }
        }
    }
}

// Liest alle Manifeste der Datei; leer, wenn nichts lesbar ist
fun loadManifests(ctx: Context, uri: Uri): List<Manifest> {
    val tmp = File.createTempFile("read", ".zip", ctx.cacheDir)
    return try {
        ctx.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
        listManifests(tmp, ctx.cacheDir)
    } catch (_: Exception) { emptyList() } finally { tmp.delete() }
}

// Erst eine neue Datei bauen, dann zurueckschreiben. Schlaegt das fehl, kommt das Original zurueck.
fun saveHeader(ctx: Context, uri: Uri, path: List<String>, name: String, description: String): Boolean {
    val old = File.createTempFile("old", ".zip", ctx.cacheDir)
    val new = File.createTempFile("new", ".zip", ctx.cacheDir)
    var keepBackup = false
    fun write(file: File) {
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    }
    return try {
        ctx.contentResolver.openInputStream(uri)!!.use { i -> old.outputStream().use { i.copyTo(it) } }
        rewriteManifest(old, new, path, name, description)
        try {
            write(new)
        } catch (e: Exception) {
            try { write(old) } catch (_: Exception) { keepBackup = true }
            throw e
        }
        true
    } catch (_: Exception) {
        false
    } finally {
        new.delete()
        if (!keepBackup) old.delete()
    }
}

fun openInMc(ctx: Context, uri: Uri) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/octet-stream")
                .setPackage(MC)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        Toast.makeText(ctx, ctx.getString(R.string.mc_refused), Toast.LENGTH_LONG).show()
        ctx.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), ctx.getString(R.string.open_with)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

// Kopiert die Dateien in den Cache (FileProvider), optional in eine ZIP, und baut den Teilen-Intent.
// Direkt aus dem SAF-Ordner teilen klappt oft nicht, weil die Ziel-App dort keine Leserechte bekommt.
fun buildShareIntent(ctx: Context, packs: List<Pack>, asZip: Boolean): Intent {
    val dir = File(ctx.cacheDir, "share")
    dir.deleteRecursively()
    dir.mkdirs()
    val names = HashSet<String>()
    fun unique(n: String): String {
        val safe = n.replace('/', '_').ifBlank { "file" }
        if (names.add(safe.lowercase())) return safe
        val base = safe.substringBeforeLast('.', safe)
        val ext = safe.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var i = 2
        while (!names.add("$base ($i)$ext".lowercase())) i++
        return "$base ($i)$ext"
    }
    val files = ArrayList<File>()
    val out: File
    if (asZip) {
        out = File(dir, if (packs.size == 1) packs[0].file.substringBeforeLast('.') + ".zip" else "Packrat.zip")
        ZipOutputStream(out.outputStream().buffered()).use { zos ->
            zos.setLevel(0) // Packs sind schon gepackt
            for (p in packs) {
                zos.putNextEntry(ZipEntry(unique(p.file)))
                ctx.contentResolver.openInputStream(p.uri)?.use { it.copyTo(zos) } ?: error("open failed")
                zos.closeEntry()
            }
        }
        files.add(out)
    } else {
        for (p in packs) {
            val f = File(dir, unique(p.file))
            ctx.contentResolver.openInputStream(p.uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } ?: error("open failed")
            files.add(f)
        }
    }
    val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, ctx.packageName + ".share", it) })
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    intent.type = if (asZip) "application/zip" else "application/octet-stream"
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return intent
}
