package com.biocycling.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.biocycling.core.LinkRanker
import com.biocycling.core.PageContent
import com.biocycling.core.PageLink
import com.biocycling.core.WebGeometry
import com.biocycling.core.WebGeometryReader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

sealed interface LookupState {
    data class Searching(val what: String) : LookupState
    data class Found(val geometry: WebGeometry, val sure: Boolean) : LookupState
    /** La búsqueda automática no dio con la tabla: sigue la persona, y la app lee cada página que abra. */
    data class Manual(val exists: Boolean) : LookupState
    data object Offline : LookupState
    /** Android cerró el navegador, casi siempre por falta de memoria. */
    data object Closed : LookupState
}

/**
 * Navegador que busca la bici, abre las páginas más prometedoras y lee su tabla de geometría.
 * A internet solo salen la marca y el modelo.
 */
private class LookupBrowser(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private var waiting: CompletableDeferred<Boolean>? = null
    var gone by mutableStateOf(false)
        private set
    val finished = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    @SuppressLint("SetJavaScriptEnabled")
    val view = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setGeolocationEnabled(false)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.scheme != "https"
            override fun onPageFinished(v: WebView, url: String) { waiting?.complete(true); finished.tryEmit(Unit) }
            // Sin esto, si Android mata el proceso del navegador se cierra la app entera.
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                gone = true
                waiting?.complete(false)
                return true
            }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: android.webkit.WebResourceError) { if (r.isForMainFrame) waiting?.complete(false) }
        }
    }

    suspend fun open(url: String): Boolean {
        if (gone) return false
        val w = CompletableDeferred<Boolean>()
        waiting = w
        view.loadUrl(url)
        // Hay páginas que nunca terminan de cargar anuncios: a los 15 s se lee lo que haya.
        val ok = withTimeoutOrNull(15_000) { w.await() } ?: true
        waiting = null
        return ok
    }

    private suspend fun run(script: String): String? {
        if (gone) return null
        val out = CompletableDeferred<String?>()
        view.evaluateJavascript(script) { out.complete(it) }
        val raw = withTimeoutOrNull(10_000) { out.await() }
        return if (raw == null || raw == "null") null else runCatching { json.decodeFromString<String>(raw) }.getOrNull()
    }

    suspend fun links(): List<PageLink> = run(LINKS)?.let { runCatching { json.decodeFromString<List<PageLink>>(it) }.getOrNull() }.orEmpty()

    suspend fun page(): PageContent? = run(PAGE)?.let { runCatching { json.decodeFromString<PageContent>(it) }.getOrNull() }

    fun close() {
        if (!gone) view.stopLoading()
        view.destroy()
        CookieManager.getInstance().removeAllCookies(null)
    }

    companion object {
        private fun script(name: String) = checkNotNull(WebGeometry::class.java.getResourceAsStream("/$name")).use { it.readBytes().decodeToString() }
        private val PAGE by lazy { script("leer_pagina.js") }
        private val LINKS by lazy { script("leer_enlaces.js") }
    }
}

private const val MAX_PAGES = 5

@Composable
fun WebLookup(brand: String, model: String, onBack: () -> Unit, onFound: (WebGeometry) -> Unit) {
    val context = LocalContext.current
    val browser = remember { LookupBrowser(context) }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<LookupState>(LookupState.Searching("Buscando $brand $model")) }
    val search = remember { "https://html.duckduckgo.com/html/?kp=1&kl=es-es&q=" + Uri.encode(LinkRanker.query(brand, model)) }
    DisposableEffect(Unit) { onDispose { browser.close() } }

    /** Lee la página abierta; reintenta porque muchas tiendas pintan la tabla después de cargar. */
    suspend fun read(tries: Int): Pair<WebGeometry, Boolean>? {
        repeat(tries) {
            delay(1_500)
            val p = browser.page() ?: return@repeat
            val hit = withContext(Dispatchers.Default) {
                WebGeometryReader.read(p)?.let { g -> g to LinkRanker.mentions(p.title + " " + p.url + " " + p.lines.take(200).joinToString(" "), brand, model) }
            }
            if (hit != null) return hit
        }
        return null
    }

    LaunchedEffect(browser.gone) {
        if (browser.gone) { state = LookupState.Closed; return@LaunchedEffect }
        if (!browser.open(search)) { state = LookupState.Offline; return@LaunchedEffect }
        delay(500)
        val links = LinkRanker.rank(browser.links(), brand, model)
        val exists = links.any { LinkRanker.mentions(it.text + " " + it.url, brand, model) }
        for (l in links.take(MAX_PAGES)) {
            state = LookupState.Searching("Mirando ${l.url.removePrefix("https://").removePrefix("www.").substringBefore('/')}")
            if (!browser.open(l.url)) continue
            val (g, sure) = read(3) ?: continue
            // Si la página no nombra la bici, la tabla puede ser de otra: se sigue buscando.
            if (sure) { state = LookupState.Found(g, true); return@LaunchedEffect }
        }
        browser.open(search)
        state = LookupState.Manual(exists)
    }
    LaunchedEffect(Unit) {
        browser.finished.collect {
            if (state is LookupState.Manual) read(3)?.let { (g, sure) -> if (state is LookupState.Manual) state = LookupState.Found(g, sure) }
        }
    }

    Column(Modifier.fillMaxSize().background(Ink.paper).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton({ if (state is LookupState.Manual && !browser.gone && browser.view.canGoBack()) browser.view.goBack() else onBack() })
            Text("$brand $model", Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LookupPanel(
            state, Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            onUse = onFound,
            onAgain = { scope.launch { browser.open(search); state = LookupState.Manual(true) } },
            onBack = onBack,
        )
        if (!browser.gone) AndroidView({ browser.view }, Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp))
    }
}

@Composable
fun LookupPanel(state: LookupState, modifier: Modifier = Modifier, onUse: (WebGeometry) -> Unit, onAgain: () -> Unit, onBack: () -> Unit) {
    when (state) {
        is LookupState.Searching -> Panel(modifier, Ink.sky) {
            Text(state.what, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.orange, trackColor = Ink.white)
            Muted("Busco la tabla de medidas en la web de la marca.")
        }
        is LookupState.Found -> Panel(modifier, Ink.okSoft) {
            Text(if (state.sure) "¡Existe! ¿Es esta?" else "Aquí hay una tabla. ¿Es de su bici?", style = MaterialTheme.typography.titleLarge)
            Text(state.geometry.title.ifBlank { state.geometry.site }, style = MaterialTheme.typography.titleSmall)
            Muted("En ${state.geometry.site}. Tallas: " + state.geometry.sizes.joinToString(", ") { it.name })
            BigButton("Sí, usar sus medidas", Modifier.fillMaxWidth()) { onUse(state.geometry) }
            LinkButton("No, buscar otra", onClick = onAgain)
        }
        is LookupState.Manual -> Panel(modifier, Ink.watchSoft) {
            Text(if (state.exists) "La bici existe, pero no encuentro su tabla de medidas" else "No encuentro esa bici", style = MaterialTheme.typography.titleMedium)
            Text(
                if (state.exists) "Abre abajo la página de la marca y baja hasta «Geometría». En cuanto vea la tabla, te aviso." else "Revisa cómo está escrita, o abre abajo la página que creas que es.",
                style = MaterialTheme.typography.bodyMedium,
            )
            LinkButton("Volver a escribirla", onClick = onBack)
        }
        LookupState.Offline, LookupState.Closed -> Panel(modifier, Ink.badSoft) {
            Text(if (state == LookupState.Offline) "No hay conexión" else "La búsqueda se ha cortado", style = MaterialTheme.typography.titleMedium)
            Text("Vuelve atrás y sigue sin buscarla. Podrás hacerlo otro día desde «Cambiar».", style = MaterialTheme.typography.bodyMedium)
            LinkButton("Volver", onClick = onBack)
        }
    }
}
