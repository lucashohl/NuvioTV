@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.painel

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.painel.PainelAlbum
import com.nuvio.tv.core.painel.PainelConfig
import com.nuvio.tv.core.painel.PainelFaixa
import com.nuvio.tv.core.painel.PainelMusica
import com.nuvio.tv.core.painel.PainelMusicaLocal
import com.nuvio.tv.core.painel.PainelRede
import com.nuvio.tv.core.painel.painelToken
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import javax.inject.Inject

/* Cores da tela de música (verde). */
private val Destaque = Color(0xFF1ED760)
private val TextoNoDestaque = Color.Black
private val Cartao = Color(0xFF1A1C20)
private val CartaoFoco = Color(0xFF2A2D33)
private val Linha = Color(0xFF15171A)

data class PainelArtista(val nome: String, val total: Int, val capa: String)
data class PainelGenero(val nome: String, val total: Int, val capa: String)

enum class AbaMusica(val titulo: String, val icone: ImageVector) {
    INICIO("Início", Icons.Default.Home),
    EXPLORAR("Explorar", Icons.Default.Explore),
    BIBLIOTECA("Biblioteca", Icons.Default.LibraryMusic),
    BUSCA("Buscar", Icons.Default.Search)
}

/** Uma lista aberta: álbum, artista ou as curtidas. */
data class DetalheMusica(
    val rotulo: String,
    val titulo: String,
    val subtitulo: String,
    val capa: String,
    val album: PainelAlbum? = null,
    val artista: String? = null,
    val curtidas: Boolean = false,
    val genero: String? = null
)

@HiltViewModel
class PainelMusicasViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    var aba by mutableStateOf(AbaMusica.INICIO)
    var carregando by mutableStateOf(true)
        private set
    var erro by mutableStateOf<String?>(null)
        private set
    var albuns by mutableStateOf<List<PainelAlbum>>(emptyList())
        private set
    var artistas by mutableStateOf<List<PainelArtista>>(emptyList())
        private set
    var generos by mutableStateOf<List<PainelGenero>>(emptyList())
        private set
    var descobrir by mutableStateOf<List<PainelFaixa>>(emptyList())
        private set
    var detalhe by mutableStateOf<DetalheMusica?>(null)
        private set
    var faixas by mutableStateOf<List<PainelFaixa>>(emptyList())
        private set
    var carregandoFaixas by mutableStateOf(false)
        private set
    var busca by mutableStateOf("")
        private set
    var resultados by mutableStateOf<List<PainelFaixa>?>(null)
        private set
    var tocandoAgora by mutableStateOf(false)

    private fun endereco(acao: String): String? {
        val t = painelToken(context) ?: return null
        return PainelConfig.URL_PAINEL.trimEnd('/') + "/api/nuvio/musica.php?t=" + t + "&acao=" + acao
    }

    fun carregar() {
        PainelMusicaLocal.carregar(context)
        if (albuns.isNotEmpty()) return
        viewModelScope.launch {
            carregando = true
            val r = endereco("albuns")?.let { PainelRede.pegar(it) }
            val lista = r?.optJSONArray("albuns")
            if (lista == null) {
                erro = r?.optString("erro")?.takeIf { it.isNotBlank() } ?: "Não foi possível carregar as músicas. Confira a internet."
            } else {
                erro = null
                albuns = (0 until lista.length()).mapNotNull { i ->
                    val a = lista.optJSONObject(i) ?: return@mapNotNull null
                    PainelAlbum(a.optInt("id"), a.optString("nome"), a.optString("artista"), a.optString("capa"), a.optInt("faixas"), a.optInt("ano"))
                }
                val g = endereco("generos")?.let { PainelRede.pegar(it) }?.optJSONArray("generos")
                generos = if (g == null) emptyList() else (0 until g.length()).mapNotNull { i ->
                    val o = g.optJSONObject(i) ?: return@mapNotNull null
                    PainelGenero(o.optString("nome"), o.optInt("total"), o.optString("capa"))
                }
            }
            carregando = false
        }
    }

    fun recarregar() {
        albuns = emptyList()
        artistas = emptyList()
        descobrir = emptyList()
        carregar()
        if (aba == AbaMusica.EXPLORAR) carregarExplorar()
    }

    fun mudarAba(nova: AbaMusica) {
        aba = nova
        detalhe = null
        if (nova == AbaMusica.EXPLORAR) carregarExplorar()
    }

    private fun carregarExplorar() {
        if (artistas.isNotEmpty() || descobrir.isNotEmpty()) return
        viewModelScope.launch {
            val r = endereco("artistas")?.let { PainelRede.pegar(it) }
            val a = r?.optJSONArray("artistas")
            artistas = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                PainelArtista(o.optString("nome"), o.optInt("total"), o.optString("capa"))
            }
            descobrir = lerFaixas(endereco("tudo")?.let { PainelRede.pegar(it) }?.optJSONArray("faixas"))
        }
    }

    fun abrirAlbum(a: PainelAlbum) {
        detalhe = DetalheMusica(
            rotulo = if (a.artista.isBlank() || Regex("v[aá]rios|diversos|playlist|mix", RegexOption.IGNORE_CASE).containsMatchIn(a.artista)) "PLAYLIST" else "ÁLBUM",
            titulo = a.nome,
            subtitulo = listOf(a.artista, if (a.ano > 0) a.ano.toString() else "").filter { it.isNotBlank() }.joinToString(" • "),
            capa = a.capa,
            album = a
        )
        carregarFaixas("faixas&album=" + a.id)
    }

    fun abrirArtista(a: PainelArtista) {
        detalhe = DetalheMusica("ARTISTA", a.nome, "", a.capa, artista = a.nome)
        carregarFaixas("artista&nome=" + PainelRede.codificar(a.nome))
    }

    fun abrirGenero(g: PainelGenero) {
        detalhe = DetalheMusica("GÊNERO", g.nome, "", g.capa, genero = g.nome)
        carregarFaixas("genero&nome=" + PainelRede.codificar(g.nome))
    }

    fun abrirCurtidas() {
        detalhe = DetalheMusica("PLAYLIST", "Músicas curtidas", "Suas favoritas", "", curtidas = true)
        faixas = PainelMusicaLocal.curtidas
        carregandoFaixas = false
    }

    private fun carregarFaixas(acao: String) {
        faixas = emptyList()
        viewModelScope.launch {
            carregandoFaixas = true
            faixas = lerFaixas(endereco(acao)?.let { PainelRede.pegar(it) }?.optJSONArray("faixas"))
            carregandoFaixas = false
        }
    }

    fun fecharDetalhe() {
        detalhe = null
        faixas = emptyList()
    }

    fun mudarBusca(texto: String) {
        busca = texto
        if (texto.isBlank()) resultados = null
    }

    fun buscar(texto: String) {
        val q = texto.trim()
        if (q.length < 2) {
            resultados = null
            return
        }
        viewModelScope.launch {
            val r = endereco("busca&q=" + PainelRede.codificar(q))?.let { PainelRede.pegar(it) }
            if (busca.trim() == q) resultados = lerFaixas(r?.optJSONArray("faixas"))
        }
    }

    private fun lerFaixas(lista: JSONArray?): List<PainelFaixa> {
        if (lista == null) return emptyList()
        return (0 until lista.length()).mapNotNull { i ->
            val f = lista.optJSONObject(i) ?: return@mapNotNull null
            PainelFaixa(
                id = f.optInt("id"),
                titulo = f.optString("titulo"),
                artista = f.optString("artista"),
                album = f.optString("album"),
                capa = f.optString("capa"),
                url = f.optString("url"),
                duracao = f.optInt("duracao")
            )
        }.filter { it.url.isNotBlank() }
    }
}

@Composable
fun PainelMusicasScreen(viewModel: PainelMusicasViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.carregar() }

    val detalhe = viewModel.detalhe
    BackHandler(enabled = viewModel.tocandoAgora) { viewModel.tocandoAgora = false }
    BackHandler(enabled = !viewModel.tocandoAgora && detalhe != null) { viewModel.fecharDetalhe() }
    BackHandler(enabled = !viewModel.tocandoAgora && detalhe == null && viewModel.aba != AbaMusica.INICIO) {
        viewModel.mudarAba(AbaMusica.INICIO)
    }

    val tocar: (List<PainelFaixa>, Int, Boolean) -> Unit = { lista, i, misturar ->
        PainelMusica.tocar(context, lista, i, misturar)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B2E18), NuvioTheme.colors.Background, NuvioTheme.colors.Background)))
    ) {
        val estreito = maxWidth < 760.dp
        val temTocando = PainelMusica.atual != null
        Column(modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 24.dp, top = 18.dp)) {
            BarraAbas(viewModel)
            Spacer(Modifier.height(14.dp))
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val rodape = if (temTocando) 96.dp else 16.dp
                when {
                    viewModel.carregando -> Centro { LoadingIndicator() }
                    viewModel.erro != null -> PainelAviso(viewModel.erro.orEmpty(), "Tentar de novo") { viewModel.recarregar() }
                    detalhe != null -> TelaLista(
                        detalhe = detalhe,
                        faixas = if (detalhe.curtidas) PainelMusicaLocal.curtidas else viewModel.faixas,
                        carregando = viewModel.carregandoFaixas,
                        estreito = estreito,
                        rodape = rodape,
                        onVoltar = viewModel::fecharDetalhe,
                        onTocar = tocar
                    )
                    else -> when (viewModel.aba) {
                        AbaMusica.INICIO -> AbaInicio(viewModel, rodape, tocar)
                        AbaMusica.EXPLORAR -> AbaExplorar(viewModel, rodape, tocar)
                        AbaMusica.BIBLIOTECA -> AbaBiblioteca(viewModel, rodape)
                        AbaMusica.BUSCA -> AbaBusca(viewModel, rodape, tocar)
                    }
                }
            }
        }
        if (temTocando && !viewModel.tocandoAgora) {
            MiniPlayer(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 14.dp, start = if (estreito) 20.dp else 0.dp)
                    .then(if (estreito) Modifier.fillMaxWidth() else Modifier.width(560.dp)),
                onAbrir = { viewModel.tocandoAgora = true }
            )
        }
        if (viewModel.tocandoAgora && temTocando) {
            TocandoAgora(estreito = estreito, onFechar = { viewModel.tocandoAgora = false })
        }
    }
}

/* ------------------------------------------------------------------ abas */

@Composable
private fun BarraAbas(viewModel: PainelMusicasViewModel) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // Abas no meio da tela; o botão de atualizar fica no canto direito.
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 56.dp)
        ) {
            AbaMusica.entries.forEach { aba ->
                val ativa = viewModel.aba == aba && viewModel.detalhe == null
                Pilula(
                    texto = aba.titulo,
                    icone = aba.icone,
                    ativa = ativa,
                    onClick = { viewModel.mudarAba(aba) }
                )
            }
        }
        BotaoRedondo(Icons.Default.Refresh, "Atualizar", tamanho = 42.dp, modifier = Modifier.align(Alignment.CenterEnd)) { viewModel.recarregar() }
    }
}

@Composable
private fun Pilula(texto: String, icone: ImageVector?, ativa: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (ativa) Destaque else Cartao,
            focusedContainerColor = if (ativa) Destaque else Color.White,
            contentColor = if (ativa) TextoNoDestaque else Color.White,
            focusedContentColor = Color.Black
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = RoundedCornerShape(50))
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            if (icone != null) {
                Icon(icone, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(texto, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun AbaInicio(viewModel: PainelMusicasViewModel, rodape: Dp, tocar: (List<PainelFaixa>, Int, Boolean) -> Unit) {
    val recentes = PainelMusicaLocal.recentes
    if (viewModel.albuns.isEmpty()) {
        PainelAviso("Ainda não há músicas por aqui.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = rodape),
        modifier = Modifier.fillMaxSize()
    ) {
        if (recentes.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { TituloSecao("Tocadas recentemente") }
            item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    itemsIndexed(recentes, key = { _, f -> "r" + f.id }) { i, f ->
                        CartaoCapa(
                            capa = f.capa,
                            titulo = f.titulo,
                            sub = f.artista,
                            largura = 140.dp,
                            onClick = { tocar(recentes, i, false) }
                        )
                    }
                }
            }
        }
        if (viewModel.generos.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { TituloSecao("Gêneros") }
            item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(viewModel.generos, key = { "g" + it.nome }) { g -> CartaoGenero(g) { viewModel.abrirGenero(g) } }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { TituloSecao("Álbuns e playlists") }
        items(viewModel.albuns, key = { "a" + it.id }) { a ->
            CartaoCapa(
                capa = a.capa,
                titulo = a.nome,
                sub = listOf(a.artista, "${a.total} música" + if (a.total == 1) "" else "s").filter { it.isNotBlank() }.joinToString(" · "),
                largura = null,
                onClick = { viewModel.abrirAlbum(a) }
            )
        }
    }
}

@Composable
private fun AbaExplorar(viewModel: PainelMusicasViewModel, rodape: Dp, tocar: (List<PainelFaixa>, Int, Boolean) -> Unit) {
    val artistas = viewModel.artistas
    val descobrir = viewModel.descobrir
    if (artistas.isEmpty() && descobrir.isEmpty()) {
        Centro { LoadingIndicator() }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = rodape),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (artistas.isNotEmpty()) {
            item { TituloSecao("Artistas") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                    items(artistas, key = { it.nome }) { a -> CartaoArtista(a) { viewModel.abrirArtista(a) } }
                }
            }
        }
        if (descobrir.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) {
                    TituloSecao("Descubra", Modifier.weight(1f))
                    BotaoPilula("Tocar mix", Icons.Default.Shuffle, principal = true) { tocar(descobrir, 0, true) }
                }
            }
            itemsIndexed(descobrir, key = { _, f -> "d" + f.id }) { i, f ->
                LinhaFaixa(i, f, mostrarAlbum = true) { tocar(descobrir, i, false) }
            }
        }
    }
}

@Composable
private fun AbaBiblioteca(viewModel: PainelMusicasViewModel, rodape: Dp) {
    val curtidas = PainelMusicaLocal.curtidas
    val salvos = PainelMusicaLocal.salvos
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = rodape),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { TituloSecao("Sua biblioteca") }
        item {
            CartaoCapa(
                capa = "",
                titulo = "Músicas curtidas",
                sub = "${curtidas.size} música" + if (curtidas.size == 1) "" else "s",
                largura = null,
                iconeVazio = Icons.Default.Favorite,
                onClick = { viewModel.abrirCurtidas() }
            )
        }
        items(salvos, key = { "s" + it.id }) { a ->
            CartaoCapa(
                capa = a.capa,
                titulo = a.nome,
                sub = listOf(a.artista, "${a.total} música" + if (a.total == 1) "" else "s").filter { it.isNotBlank() }.joinToString(" · "),
                largura = null,
                onClick = { viewModel.abrirAlbum(a) }
            )
        }
        if (salvos.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Dica: abra um álbum e toque em \"Salvar na Biblioteca\". Toque no ♡ de uma música para curtir.",
                    color = NuvioTheme.colors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun AbaBusca(viewModel: PainelMusicasViewModel, rodape: Dp, tocar: (List<PainelFaixa>, Int, Boolean) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            PainelCampoBusca(
                texto = viewModel.busca,
                dica = "Música, artista ou álbum",
                onMudar = viewModel::mudarBusca,
                onBuscar = viewModel::buscar
            )
        }
        Spacer(Modifier.height(12.dp))
        val resultados = viewModel.resultados
        when {
            resultados == null -> Text(
                "Digite pelo menos 2 letras e confirme para buscar.",
                color = NuvioTheme.colors.TextSecondary,
                modifier = Modifier.padding(4.dp)
            )
            resultados.isEmpty() -> PainelAviso("Nada encontrado para \"${viewModel.busca.trim()}\".")
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = rodape),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(resultados, key = { _, f -> "b" + f.id }) { i, f ->
                    LinhaFaixa(i, f, mostrarAlbum = true) { tocar(resultados, i, false) }
                }
            }
        }
    }
}

/* ------------------------------------------------------- álbum / playlist */

@Composable
private fun TelaLista(
    detalhe: DetalheMusica,
    faixas: List<PainelFaixa>,
    carregando: Boolean,
    estreito: Boolean,
    rodape: Dp,
    onVoltar: () -> Unit,
    onTocar: (List<PainelFaixa>, Int, Boolean) -> Unit
) {
    val context = LocalContext.current
    val minutos = faixas.sumOf { it.duracao.coerceAtLeast(0) } / 60
    val capa = detalhe.capa.ifBlank { faixas.firstOrNull()?.capa.orEmpty() }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        // Capa e lista mais para o meio (longe do menu da esquerda)
        contentPadding = PaddingValues(start = if (estreito) 16.dp else 48.dp, end = if (estreito) 4.dp else 24.dp, top = 6.dp, bottom = rodape),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "cabecalho") {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                Capa(
                    url = capa,
                    nome = detalhe.titulo,
                    iconeVazio = if (detalhe.curtidas) Icons.Default.Favorite else Icons.Default.MusicNote,
                    modifier = Modifier
                        .size(if (estreito) 130.dp else 200.dp)
                        .clip(RoundedCornerShape(if (detalhe.artista != null) 100.dp else 10.dp))
                )
                Spacer(Modifier.width(24.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(detalhe.rotulo, color = Destaque, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        detalhe.titulo,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (estreito) 26.sp else 38.sp,
                        lineHeight = if (estreito) 30.sp else 42.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = listOf(
                        detalhe.subtitulo,
                        if (faixas.isNotEmpty()) "${faixas.size} música" + (if (faixas.size == 1) "" else "s") else "",
                        if (minutos > 0) "$minutos min" else ""
                    ).filter { it.isNotBlank() }.joinToString(" • ")
                    if (sub.isNotBlank()) {
                        Text(sub, color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    val album = detalhe.album
                    val salvo = album != null && PainelMusicaLocal.salvo(album)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item { BotaoPilula("Voltar", Icons.AutoMirrored.Filled.ArrowBack, onClick = onVoltar) }
                        if (faixas.isNotEmpty()) {
                            item { BotaoPilula("Reproduzir (${faixas.size})", Icons.Default.PlayArrow, principal = true) { onTocar(faixas, 0, false) } }
                            item { BotaoPilula("Aleatório", Icons.Default.Shuffle) { onTocar(faixas, 0, true) } }
                        }
                        if (album != null) {
                            item {
                                BotaoPilula(
                                    if (salvo) "Salvo na Biblioteca" else "Salvar na Biblioteca",
                                    if (salvo) Icons.Default.Check else Icons.AutoMirrored.Filled.PlaylistAdd
                                ) { PainelMusicaLocal.trocarSalvo(context, album) }
                            }
                        }
                    }
                }
            }
        }
        when {
            carregando -> item { Centro(Modifier.height(160.dp)) { LoadingIndicator() } }
            faixas.isEmpty() -> item {
                Text(
                    if (detalhe.curtidas) "Você ainda não curtiu nenhuma música. Toque no ♡ ao lado de uma música." else "Nenhuma música aqui ainda.",
                    color = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.padding(8.dp)
                )
            }
            else -> itemsIndexed(faixas, key = { _, f -> "f" + f.id }) { i, f ->
                LinhaFaixa(i, f, mostrarAlbum = detalhe.album == null) { onTocar(faixas, i, false) }
            }
        }
    }
}

/** Linha de uma música: número (ou ▶), capa, nome, duração, curtir e pôr na fila. */
@Composable
private fun LinhaFaixa(indice: Int, f: PainelFaixa, mostrarAlbum: Boolean, onTocar: () -> Unit) {
    val context = LocalContext.current
    val ehAtual = PainelMusica.atual?.id == f.id
    val curtida = PainelMusicaLocal.curtida(f)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = onTocar,
            modifier = Modifier.weight(1f).height(68.dp),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (ehAtual) Destaque.copy(alpha = 0.22f) else Linha,
                focusedContainerColor = if (ehAtual) Destaque.copy(alpha = 0.35f) else CartaoFoco
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(2.dp, Destaque), shape = RoundedCornerShape(14.dp))
            ),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                Box(modifier = Modifier.width(34.dp), contentAlignment = Alignment.CenterStart) {
                    if (ehAtual) {
                        Icon(
                            if (PainelMusica.tocando) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = null,
                            tint = Destaque,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Text("${indice + 1}", color = NuvioTheme.colors.TextSecondary, fontWeight = FontWeight.SemiBold)
                    }
                }
                Capa(url = f.capa, nome = f.titulo, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(6.dp)))
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        f.titulo,
                        color = if (ehAtual) Destaque else Color.White,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = listOf(f.artista, if (mostrarAlbum) f.album else "").filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Text(sub, color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (f.duracao > 0) {
                    Text(tempo(f.duracao * 1000L), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        BotaoRedondo(
            if (curtida) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if (curtida) "Descurtir" else "Curtir",
            tamanho = 46.dp,
            cor = if (curtida) Destaque else null
        ) { PainelMusicaLocal.trocarCurtida(context, f) }
        Spacer(Modifier.width(6.dp))
        BotaoRedondo(Icons.AutoMirrored.Filled.PlaylistAdd, "Adicionar à fila", tamanho = 46.dp) {
            PainelMusica.adicionarNaFila(context, f)
        }
    }
}

/* ------------------------------------------------------------ tocando */

@Composable
private fun MiniPlayer(modifier: Modifier, onAbrir: () -> Unit) {
    val atual = PainelMusica.atual ?: return
    val (posicao, duracao) = progresso(atual.id)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF0F3D21), Color(0xFF16181C))))
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
                Surface(
                    onClick = onAbrir,
                    modifier = Modifier.weight(1f),
                    colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.White.copy(alpha = 0.08f)),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                        Capa(url = atual.capa, nome = atual.titulo, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(atual.titulo, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                PainelMusica.erro ?: atual.artista,
                                color = if (PainelMusica.erro != null) NuvioTheme.colors.Error else NuvioTheme.colors.TextSecondary,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                BotaoRedondo(Icons.Default.SkipPrevious, "Anterior", tamanho = 42.dp) { PainelMusica.anterior() }
                Spacer(Modifier.width(6.dp))
                BotaoRedondo(
                    if (PainelMusica.tocando || PainelMusica.carregando) Icons.Default.Pause else Icons.Default.PlayArrow,
                    "Tocar/Pausar", tamanho = 48.dp, principal = true
                ) { PainelMusica.alternar() }
                Spacer(Modifier.width(6.dp))
                BotaoRedondo(Icons.Default.SkipNext, "Próxima", tamanho = 42.dp) { PainelMusica.proxima() }
            }
            BarraProgresso(posicao, duracao, Modifier.fillMaxWidth().height(3.dp))
        }
    }
}

@Composable
private fun TocandoAgora(estreito: Boolean, onFechar: () -> Unit) {
    val context = LocalContext.current
    val atual = PainelMusica.atual ?: return
    val (posicao, duracao) = progresso(atual.id)
    val curtida = PainelMusicaLocal.curtida(atual)
    val focoPlay = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80L)
        runCatching { focoPlay.requestFocus() }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF125029), Color(0xFF0E0F11))))
            .padding(horizontal = 32.dp, vertical = 22.dp)
    ) {
        BotaoRedondo(Icons.Default.KeyboardArrowDown, "Fechar", tamanho = 46.dp, modifier = Modifier.align(Alignment.TopStart), onClick = onFechar)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (estreito) 24.dp else 48.dp),
            modifier = Modifier.fillMaxSize().padding(top = 40.dp)
        ) {
            Capa(
                url = atual.capa,
                nome = atual.titulo,
                modifier = Modifier
                    .fillMaxHeight(0.85f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("TOCANDO AGORA", color = Destaque, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    atual.titulo,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (estreito) 24.sp else 34.sp,
                    lineHeight = if (estreito) 28.sp else 38.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(atual.artista, atual.album).filter { it.isNotBlank() }.joinToString(" · "),
                    color = NuvioTheme.colors.TextSecondary,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(if (estreito) 12.dp else 24.dp))
                BarraProgresso(posicao, duracao, Modifier.fillMaxWidth().height(5.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(tempo(posicao), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(tempo(duracao), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(if (estreito) 10.dp else 20.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotaoRedondo(Icons.Default.Shuffle, "Aleatório", tamanho = 44.dp, cor = if (PainelMusica.aleatorio) Destaque else null) { PainelMusica.trocarAleatorio() }
                    BotaoRedondo(Icons.Default.Replay10, "Voltar 10 segundos", tamanho = 44.dp) { PainelMusica.pular(-10_000L) }
                    BotaoRedondo(Icons.Default.SkipPrevious, "Anterior", tamanho = 50.dp) { PainelMusica.anterior() }
                    BotaoRedondo(
                        if (PainelMusica.tocando || PainelMusica.carregando) Icons.Default.Pause else Icons.Default.PlayArrow,
                        "Tocar/Pausar", tamanho = 64.dp, principal = true,
                        modifier = Modifier.focusRequester(focoPlay)
                    ) { PainelMusica.alternar() }
                    BotaoRedondo(Icons.Default.SkipNext, "Próxima", tamanho = 50.dp) { PainelMusica.proxima() }
                    BotaoRedondo(Icons.Default.Forward10, "Avançar 10 segundos", tamanho = 44.dp) { PainelMusica.pular(10_000L) }
                    BotaoRedondo(
                        if (PainelMusica.repetir == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        "Repetir", tamanho = 44.dp,
                        cor = if (PainelMusica.repetir == Player.REPEAT_MODE_OFF) null else Destaque
                    ) { PainelMusica.trocarRepetir() }
                }
                Spacer(Modifier.height(14.dp))
                BotaoPilula(
                    if (curtida) "Curtida" else "Curtir",
                    if (curtida) Icons.Default.Favorite else Icons.Default.FavoriteBorder
                ) { PainelMusicaLocal.trocarCurtida(context, atual) }
                val proximas = PainelMusica.fila.drop(PainelMusica.indice + 1).take(3)
                if (!estreito && proximas.isNotEmpty() && !PainelMusica.aleatorio) {
                    Spacer(Modifier.height(16.dp))
                    Text("A seguir", color = NuvioTheme.colors.TextSecondary, fontWeight = FontWeight.SemiBold)
                    proximas.forEach { f ->
                        Text(
                            "• " + listOf(f.titulo, f.artista).filter { it.isNotBlank() }.joinToString(" — "),
                            color = NuvioTheme.colors.TextTertiary,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Posição e duração da música atual, atualizadas a cada meio segundo. */
@Composable
private fun progresso(id: Int): Pair<Long, Long> {
    var posicao by remember { mutableLongStateOf(0L) }
    var duracao by remember { mutableLongStateOf(0L) }
    LaunchedEffect(id, PainelMusica.tocando) {
        while (true) {
            posicao = PainelMusica.posicao()
            duracao = PainelMusica.duracao()
            delay(500L)
        }
    }
    return posicao to duracao
}

@Composable
private fun BarraProgresso(posicao: Long, duracao: Long, modifier: Modifier) {
    Box(modifier = modifier.clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.15f))) {
        val fracao = if (duracao > 0) (posicao.toFloat() / duracao).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth(fracao).fillMaxHeight().background(Destaque))
    }
}

/* ------------------------------------------------------------ peças */

@Composable
private fun TituloSecao(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier.padding(top = 4.dp, bottom = 2.dp)
    )
}

@Composable
private fun Centro(modifier: Modifier = Modifier.fillMaxSize(), conteudo: @Composable () -> Unit) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { conteudo() }
}

@Composable
private fun CartaoCapa(
    capa: String,
    titulo: String,
    sub: String,
    largura: Dp?,
    iconeVazio: ImageVector = Icons.Default.MusicNote,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = if (largura != null) Modifier.width(largura) else Modifier.fillMaxWidth(),
        colors = ClickableSurfaceDefaults.colors(containerColor = Cartao, focusedContainerColor = CartaoFoco),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Destaque), shape = RoundedCornerShape(14.dp))
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Capa(
                url = capa,
                nome = titulo,
                iconeVazio = iconeVazio,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp))
            )
            Text(
                titulo,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(sub, color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Cartão colorido de um gênero (cor tirada do nome, para cada gênero ter sempre a mesma). */
@Composable
private fun CartaoGenero(g: PainelGenero, onClick: () -> Unit) {
    val cores = listOf(
        Color(0xFF1E8C45), Color(0xFFE13300), Color(0xFF8D67AB), Color(0xFF1E3264), Color(0xFFBA5D07),
        Color(0xFF148A08), Color(0xFFDC148C), Color(0xFF477D95), Color(0xFFAF2896), Color(0xFF503750)
    )
    val cor = cores[(g.nome.lowercase().hashCode() and 0x7fffffff) % cores.size]
    Surface(
        onClick = onClick,
        modifier = Modifier.width(220.dp).height(118.dp),
        colors = ClickableSurfaceDefaults.colors(containerColor = cor, focusedContainerColor = cor),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(12.dp))
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Box(Modifier.fillMaxSize()) {
            if (g.capa.isNotBlank()) {
                AsyncImage(
                    model = g.capa,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 8.dp)
                        .size(70.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
            }
            Column(Modifier.padding(14.dp)) {
                Text(g.nome, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${g.total} música" + if (g.total == 1) "" else "s", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun CartaoArtista(a: PainelArtista, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(130.dp),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = CartaoFoco),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
            Capa(url = a.capa, nome = a.nome, modifier = Modifier.size(110.dp).clip(CircleShape))
            Text(a.nome, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Text("${a.total} música" + if (a.total == 1) "" else "s", color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Capa(url: String, nome: String, modifier: Modifier, iconeVazio: ImageVector = Icons.Default.MusicNote) {
    Box(
        modifier = modifier.background(Brush.linearGradient(listOf(Color(0xFF136B35), Color(0xFF17181B)))),
        contentAlignment = Alignment.Center
    ) {
        Icon(iconeVazio, contentDescription = null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.fillMaxSize(0.4f))
        if (url.isNotBlank()) {
            AsyncImage(model = url, contentDescription = nome, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BotaoPilula(texto: String, icone: ImageVector, principal: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (principal) Destaque else Color.Transparent,
            focusedContainerColor = if (principal) Destaque else Color.White,
            contentColor = if (principal) TextoNoDestaque else Color.White,
            focusedContentColor = Color.Black
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, if (principal) Destaque else Color.White.copy(alpha = 0.35f)), shape = RoundedCornerShape(50)),
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = RoundedCornerShape(50))
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp)) {
            Icon(icone, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(texto, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun BotaoRedondo(
    icone: ImageVector,
    descricao: String,
    tamanho: Dp,
    modifier: Modifier = Modifier,
    principal: Boolean = false,
    cor: Color? = null,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(tamanho),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (principal) Destaque else Color.Transparent,
            focusedContainerColor = if (principal) Destaque else Color.White,
            contentColor = if (principal) TextoNoDestaque else (cor ?: Color.White),
            focusedContentColor = Color.Black
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = CircleShape)
        ),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icone, contentDescription = descricao, modifier = Modifier.size(tamanho * 0.5f))
        }
    }
}

private fun tempo(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
