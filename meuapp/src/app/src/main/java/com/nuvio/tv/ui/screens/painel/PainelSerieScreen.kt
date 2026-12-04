@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.painel

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.painel.PainelRede
import com.nuvio.tv.core.painel.painelAddonUrl
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import javax.inject.Inject

/** O que o player precisa para tocar um episódio. */
data class PainelEpisodioPlay(
    val url: String,
    val serieId: String,
    val serieNome: String,
    val poster: String?,
    val fundo: String?,
    val episodioId: String,
    val temporada: Int,
    val episodio: Int,
    val episodioTitulo: String
)

data class PainelEpisodio(
    val id: String,
    val titulo: String,
    val temporada: Int,
    val numero: Int,
    val imagem: String?,
    val resumo: String
)

@HiltViewModel
class PainelSerieViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    var nome by mutableStateOf("")
        private set
    var poster by mutableStateOf<String?>(null)
        private set
    var fundo by mutableStateOf<String?>(null)
        private set
    var descricao by mutableStateOf("")
        private set
    var detalhes by mutableStateOf("")
        private set
    var episodios by mutableStateOf<List<PainelEpisodio>>(emptyList())
        private set
    var temporadas by mutableStateOf<List<Int>>(emptyList())
        private set
    var temporada by mutableStateOf(1)
    var carregando by mutableStateOf(true)
        private set
    var erro by mutableStateOf<String?>(null)
        private set
    var abrindo by mutableStateOf<String?>(null)
        private set

    private var serieId = ""
    private var iniciado = false

    fun iniciar(id: String) {
        if (iniciado) return
        iniciado = true
        serieId = id
        viewModelScope.launch { carregar() }
    }

    fun tentarDeNovo() {
        erro = null
        carregando = true
        viewModelScope.launch { carregar() }
    }

    private suspend fun carregar() {
        val base = painelAddonUrl(context)
        if (base == null) {
            erro = "Aparelho ainda não ativado."
            carregando = false
            return
        }
        val r = PainelRede.pegar("$base/meta/series/${PainelRede.codificar(serieId)}.json")
        val meta = r?.optJSONObject("meta")
        if (meta == null) {
            erro = "Não foi possível abrir esta série."
            carregando = false
            return
        }
        nome = meta.optString("name")
        poster = meta.optString("poster").takeIf { it.startsWith("http") }
        fundo = meta.optString("background").takeIf { it.startsWith("http") }
        descricao = meta.optString("description")
        val lista = mutableListOf<PainelEpisodio>()
        val videos = meta.optJSONArray("videos")
        if (videos != null) {
            for (i in 0 until videos.length()) {
                val v = videos.optJSONObject(i) ?: continue
                val id = v.optString("id")
                if (id.isBlank()) continue
                lista.add(
                    PainelEpisodio(
                        id = id,
                        titulo = v.optString("title"),
                        temporada = v.optInt("season", 1),
                        numero = v.optInt("episode", 0),
                        imagem = v.optString("thumbnail").takeIf { it.startsWith("http") },
                        resumo = v.optString("overview")
                    )
                )
            }
        }
        val ordenados = lista.sortedWith(compareBy({ it.temporada }, { it.numero }))
        episodios = ordenados
        temporadas = ordenados.map { it.temporada }.distinct()
        temporada = temporadas.firstOrNull() ?: 1
        val generos = meta.optJSONArray("genres")
        val partes = mutableListOf<String>()
        meta.optString("releaseInfo").takeIf { it.isNotBlank() }?.let { partes.add(it) }
        if (temporadas.isNotEmpty()) {
            partes.add(if (temporadas.size == 1) "1 temporada" else "${temporadas.size} temporadas")
        }
        partes.add("${ordenados.size} episódios")
        meta.optString("imdbRating").takeIf { it.isNotBlank() }?.let { partes.add("Nota $it") }
        if (generos != null && generos.length() > 0) partes.add(generos.optString(0))
        detalhes = partes.joinToString("  ·  ")
        if (ordenados.isEmpty()) erro = "Esta série ainda não tem episódios."
        carregando = false
    }

    fun tocar(ep: PainelEpisodio, onPronto: (PainelEpisodioPlay) -> Unit, onFalha: () -> Unit) {
        if (abrindo != null) return
        val base = painelAddonUrl(context) ?: return
        abrindo = ep.id
        viewModelScope.launch {
            val url = PainelRede.enderecoDoVideo(base, "series", ep.id)
            abrindo = null
            if (url == null) {
                onFalha()
                return@launch
            }
            onPronto(
                PainelEpisodioPlay(
                    url = url,
                    serieId = serieId,
                    serieNome = nome,
                    poster = poster,
                    fundo = fundo,
                    episodioId = ep.id,
                    temporada = ep.temporada,
                    episodio = ep.numero,
                    episodioTitulo = ep.titulo
                )
            )
        }
    }
}

/** Série com as temporadas e os episódios logo no topo, sem precisar rolar a tela. */
@Composable
fun PainelSerieScreen(
    serieId: String,
    onTocar: (PainelEpisodioPlay) -> Unit,
    viewModel: PainelSerieViewModel = hiltViewModel()
) {
    LaunchedEffect(serieId) { viewModel.iniciar(serieId) }
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
    ) {
        val fundo = viewModel.fundo
        if (fundo != null) {
            AsyncImage(
                model = fundo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.18f,
                modifier = Modifier.fillMaxSize()
            )
        }
        val erro = viewModel.erro
        when {
            viewModel.carregando -> PainelAviso(texto = "Carregando…")
            erro != null && viewModel.episodios.isEmpty() -> PainelAviso(texto = erro, acao = "Tentar de novo", onAcao = viewModel::tentarDeNovo)
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 28.dp, top = 22.dp, end = 28.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .size(width = 92.dp, height = 138.dp)
                            .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(8.dp))
                    ) {
                        val poster = viewModel.poster
                        if (poster != null) {
                            AsyncImage(
                                model = poster,
                                contentDescription = viewModel.nome,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(18.dp))
                    Column {
                        Text(
                            text = viewModel.nome,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = NuvioTheme.colors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = viewModel.detalhes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = NuvioTheme.colors.TextSecondary
                        )
                        if (viewModel.descricao.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = viewModel.descricao,
                                style = MaterialTheme.typography.bodySmall,
                                color = NuvioTheme.colors.TextSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(viewModel.temporadas, key = { "t$it" }) { t ->
                        val qtd = viewModel.episodios.count { it.temporada == t }
                        PainelChip(
                            texto = "Temporada $t  ($qtd)",
                            selecionado = viewModel.temporada == t,
                            onClick = { viewModel.temporada = t }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                val doTemporada = viewModel.episodios.filter { it.temporada == viewModel.temporada }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 28.dp, top = 2.dp, end = 4.dp)
                ) {
                    items(doTemporada, key = { it.id }) { ep ->
                        EpisodioLinha(
                            ep = ep,
                            abrindo = viewModel.abrindo == ep.id,
                            onClick = {
                                viewModel.tocar(
                                    ep = ep,
                                    onPronto = onTocar,
                                    onFalha = {
                                        Toast.makeText(context, "Não foi possível abrir este episódio.", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PainelChip(texto: String, selecionado: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.colors(
            containerColor = if (selecionado) NuvioTheme.colors.FocusRing else NuvioTheme.colors.BackgroundElevated,
            focusedContainerColor = if (selecionado) NuvioTheme.colors.FocusRing else NuvioTheme.colors.BackgroundElevated
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, NuvioTheme.colors.TextPrimary),
                shape = RoundedCornerShape(20.dp)
            )
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(20.dp)),
        scale = CardDefaults.scale(focusedScale = 1.05f)
    ) {
        Text(
            text = texto,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = if (selecionado) Color.White else NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun EpisodioLinha(ep: PainelEpisodio, abrindo: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundElevated.copy(alpha = 0.6f),
            focusedContainerColor = NuvioTheme.colors.BackgroundElevated
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                shape = RoundedCornerShape(10.dp)
            )
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(10.dp)),
        scale = CardDefaults.scale(focusedScale = 1.01f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 128.dp, height = 72.dp)
                    .background(NuvioTheme.colors.Background, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "E${ep.numero}",
                    style = MaterialTheme.typography.titleMedium,
                    color = NuvioTheme.colors.TextTertiary
                )
                if (ep.imagem != null) {
                    AsyncImage(
                        model = ep.imagem,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${ep.numero}. " + ep.titulo.ifBlank { "Episódio ${ep.numero}" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (abrindo || ep.resumo.isNotBlank()) {
                    Text(
                        text = if (abrindo) "Abrindo…" else ep.resumo,
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
