@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.painel

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.painel.PainelConfig
import com.nuvio.tv.core.painel.PainelFaixa
import com.nuvio.tv.core.painel.PainelMusica
import com.nuvio.tv.core.painel.PainelRede
import com.nuvio.tv.core.painel.painelToken
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

data class PainelAlbum(
    val id: Int,
    val nome: String,
    val artista: String,
    val capa: String,
    val total: Int
)

@HiltViewModel
class PainelMusicasViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    var carregando by mutableStateOf(true)
        private set
    var erro by mutableStateOf<String?>(null)
        private set
    var albuns by mutableStateOf<List<PainelAlbum>>(emptyList())
        private set
    var album by mutableStateOf<PainelAlbum?>(null)
        private set
    var faixas by mutableStateOf<List<PainelFaixa>>(emptyList())
        private set
    var carregandoFaixas by mutableStateOf(false)
        private set
    var busca by mutableStateOf("")
        private set
    var resultados by mutableStateOf<List<PainelFaixa>?>(null)
        private set

    private fun endereco(acao: String): String? {
        val t = painelToken(context) ?: return null
        return PainelConfig.URL_PAINEL.trimEnd('/') + "/api/nuvio/musica.php?t=" + t + "&acao=" + acao
    }

    fun carregar() {
        if (albuns.isNotEmpty()) return
        viewModelScope.launch {
            carregando = true
            val url = endereco("albuns")
            val r = url?.let { PainelRede.pegar(it) }
            val lista = r?.optJSONArray("albuns")
            if (lista == null) {
                erro = r?.optString("erro")?.takeIf { it.isNotBlank() } ?: "Não foi possível carregar as músicas. Confira a internet."
            } else {
                erro = null
                albuns = (0 until lista.length()).mapNotNull { i ->
                    val a = lista.optJSONObject(i) ?: return@mapNotNull null
                    PainelAlbum(a.optInt("id"), a.optString("nome"), a.optString("artista"), a.optString("capa"), a.optInt("faixas"))
                }
            }
            carregando = false
        }
    }

    fun recarregar() {
        albuns = emptyList()
        carregar()
    }

    fun abrir(a: PainelAlbum) {
        album = a
        faixas = emptyList()
        viewModelScope.launch {
            carregandoFaixas = true
            val r = endereco("faixas&album=" + a.id)?.let { PainelRede.pegar(it) }
            faixas = lerFaixas(r?.optJSONArray("faixas"))
            carregandoFaixas = false
        }
    }

    fun fecharAlbum() {
        album = null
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
            val f: JSONObject = lista.optJSONObject(i) ?: return@mapNotNull null
            PainelFaixa(
                id = f.optInt("id"),
                titulo = f.optString("titulo"),
                artista = f.optString("artista"),
                album = f.optString("album"),
                capa = f.optString("capa"),
                url = f.optString("url")
            )
        }.filter { it.url.isNotBlank() }
    }
}

@Composable
fun PainelMusicasScreen(viewModel: PainelMusicasViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.carregar() }

    val album = viewModel.album
    BackHandler(enabled = album != null) { viewModel.fecharAlbum() }
    BackHandler(enabled = album == null && viewModel.resultados != null) { viewModel.mudarBusca("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(start = 24.dp, end = 32.dp, top = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = album?.nome ?: "Músicas",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (album == null && viewModel.albuns.isNotEmpty()) {
                Box(modifier = Modifier.width(360.dp)) {
                    PainelCampoBusca(
                        texto = viewModel.busca,
                        dica = "Buscar música, artista ou álbum",
                        onMudar = viewModel::mudarBusca,
                        onBuscar = viewModel::buscar
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val resultados = viewModel.resultados
            when {
                viewModel.carregando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                viewModel.erro != null -> PainelAviso(viewModel.erro.orEmpty(), "Tentar de novo") { viewModel.recarregar() }
                album != null -> TelaAlbum(
                    album = album,
                    faixas = viewModel.faixas,
                    carregando = viewModel.carregandoFaixas,
                    onTocar = { i, misturar -> PainelMusica.tocar(context, viewModel.faixas, i, misturar) }
                )
                resultados != null -> if (resultados.isEmpty()) {
                    PainelAviso("Nenhuma música encontrada para \"${viewModel.busca.trim()}\".")
                } else {
                    ListaFaixas(resultados, mostrarAlbum = true) { i -> PainelMusica.tocar(context, resultados, i) }
                }
                viewModel.albuns.isEmpty() -> PainelAviso("Ainda não há músicas por aqui.")
                else -> GradeAlbuns(viewModel.albuns, viewModel::abrir)
            }
        }
        BarraTocando()
    }
}

@Composable
private fun GradeAlbuns(albuns: List<PainelAlbum>, onAbrir: (PainelAlbum) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 6.dp, bottom = 18.dp, start = 6.dp, end = 6.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(albuns, key = { it.id }) { a ->
            Column {
                Card(
                    onClick = { onAbrir(a) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    colors = CardDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundElevated,
                        focusedContainerColor = NuvioTheme.colors.BackgroundElevated
                    ),
                    border = CardDefaults.border(
                        focusedBorder = Border(
                            border = BorderStroke(3.dp, NuvioTheme.colors.FocusRing),
                            shape = RoundedCornerShape(12.dp)
                        )
                    ),
                    shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
                    scale = CardDefaults.scale(focusedScale = 1.06f)
                ) {
                    Capa(url = a.capa, nome = a.nome, modifier = Modifier.fillMaxSize())
                }
                Text(
                    text = a.nome,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp)
                )
                Text(
                    text = listOf(a.artista, "${a.total} música" + if (a.total == 1) "" else "s").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun TelaAlbum(
    album: PainelAlbum,
    faixas: List<PainelFaixa>,
    carregando: Boolean,
    onTocar: (Int, Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(modifier = Modifier.width(220.dp)) {
            Capa(
                url = album.capa,
                nome = album.nome,
                modifier = Modifier
                    .size(200.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Spacer(Modifier.height(10.dp))
            if (album.artista.isNotBlank()) {
                Text(album.artista, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, maxLines = 2)
            }
            Text("${album.total} música" + if (album.total == 1) "" else "s", style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextTertiary)
            Spacer(Modifier.height(14.dp))
            if (faixas.isNotEmpty()) {
                BotaoTexto("Tocar tudo", Icons.Default.PlayArrow) { onTocar(0, false) }
                Spacer(Modifier.height(10.dp))
                BotaoTexto("Aleatório", Icons.Default.Shuffle) { onTocar(0, true) }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when {
                carregando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                faixas.isEmpty() -> PainelAviso("Este álbum ainda não tem músicas.")
                else -> ListaFaixas(faixas, mostrarAlbum = false) { i -> onTocar(i, false) }
            }
        }
    }
}

@Composable
private fun ListaFaixas(faixas: List<PainelFaixa>, mostrarAlbum: Boolean, onTocar: (Int) -> Unit) {
    val atual = PainelMusica.atual
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp, horizontal = 4.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(faixas, key = { _, f -> f.id }) { i, f ->
            val ehAtual = atual?.id == f.id
            Surface(
                onClick = { onTocar(i) },
                modifier = Modifier.fillMaxWidth(),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (ehAtual) NuvioTheme.colors.BackgroundElevated else Color.Transparent,
                    focusedContainerColor = NuvioTheme.colors.BackgroundElevated
                ),
                border = ClickableSurfaceDefaults.border(
                    focusedBorder = Border(
                        border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                        shape = RoundedCornerShape(10.dp)
                    )
                ),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Box(modifier = Modifier.width(34.dp), contentAlignment = Alignment.CenterStart) {
                        if (ehAtual) {
                            Icon(
                                imageVector = if (PainelMusica.tocando) Icons.Default.MusicNote else Icons.Default.Pause,
                                contentDescription = null,
                                tint = NuvioTheme.colors.FocusRing,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Text("${i + 1}", color = NuvioTheme.colors.TextTertiary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (mostrarAlbum) {
                        Capa(url = f.capa, nome = f.album, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)))
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = f.titulo,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (ehAtual) FontWeight.Bold else FontWeight.Normal,
                            color = if (ehAtual) NuvioTheme.colors.FocusRing else NuvioTheme.colors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = listOf(f.artista, if (mostrarAlbum) f.album else "").filter { it.isNotBlank() }.joinToString(" · ")
                        if (sub.isNotBlank()) {
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Barra de baixo com a música que está tocando. */
@Composable
private fun BarraTocando() {
    val atual = PainelMusica.atual ?: return
    var posicao by remember { mutableLongStateOf(0L) }
    var duracao by remember { mutableLongStateOf(0L) }
    LaunchedEffect(atual.id, PainelMusica.tocando) {
        while (true) {
            posicao = PainelMusica.posicao()
            duracao = PainelMusica.duracao()
            delay(500L)
        }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp)) {
        // Progresso
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(NuvioTheme.colors.BackgroundElevated)
        ) {
            val fracao = if (duracao > 0) (posicao.toFloat() / duracao).coerceIn(0f, 1f) else 0f
            Box(
                modifier = Modifier
                    .fillMaxWidth(fracao)
                    .fillMaxHeight()
                    .background(NuvioTheme.colors.FocusRing)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Capa(url = atual.capa, nome = atual.album, modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(atual.titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = PainelMusica.erro ?: listOf(atual.artista, tempo(posicao) + " / " + tempo(duracao)).filter { it.isNotBlank() }.joinToString("  ·  ")
                Text(sub, style = MaterialTheme.typography.bodySmall, color = if (PainelMusica.erro != null) NuvioTheme.colors.Error else NuvioTheme.colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                BotaoIcone(Icons.Default.Shuffle, "Aleatório", destaque = PainelMusica.aleatorio) { PainelMusica.trocarAleatorio() }
                BotaoIcone(Icons.Default.SkipPrevious, "Anterior") { PainelMusica.anterior() }
                BotaoIcone(
                    if (PainelMusica.tocando || PainelMusica.carregando) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (PainelMusica.tocando) "Pausar" else "Tocar",
                    grande = true
                ) { PainelMusica.alternar() }
                BotaoIcone(Icons.Default.SkipNext, "Próxima") { PainelMusica.proxima() }
            }
        }
    }
}

private fun tempo(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun Capa(url: String, nome: String, modifier: Modifier) {
    Box(
        modifier = modifier.background(
            androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF5A0000), Color(0xFF151515)))
        ),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.fillMaxSize(0.4f))
        if (url.isNotBlank()) {
            AsyncImage(model = url, contentDescription = nome, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BotaoIcone(
    icone: ImageVector,
    descricao: String,
    grande: Boolean = false,
    destaque: Boolean = false,
    onClick: () -> Unit
) {
    val tam = if (grande) 54.dp else 44.dp
    Surface(
        onClick = onClick,
        modifier = Modifier.size(tam),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (grande) NuvioTheme.colors.FocusRing else NuvioTheme.colors.BackgroundElevated,
            focusedContainerColor = if (grande) NuvioTheme.colors.FocusRing else Color.White,
            contentColor = if (grande) Color.White else if (destaque) NuvioTheme.colors.FocusRing else NuvioTheme.colors.TextPrimary,
            focusedContentColor = if (grande) Color.White else Color.Black
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(border = BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(50))
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icone, contentDescription = descricao, modifier = Modifier.size(if (grande) 30.dp else 24.dp))
        }
    }
}

@Composable
private fun BotaoTexto(texto: String, icone: ImageVector, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundElevated,
            focusedContainerColor = NuvioTheme.colors.FocusRing,
            contentColor = NuvioTheme.colors.TextPrimary,
            focusedContentColor = Color.White
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
        ) {
            Icon(icone, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(texto, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Start)
        }
    }
}
