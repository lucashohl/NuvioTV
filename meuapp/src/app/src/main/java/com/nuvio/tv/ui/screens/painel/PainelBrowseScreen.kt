@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.painel

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.painel.painelAddonUrl
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Uma lista do cliente (com as categorias dela) para um tipo de conteúdo. */
data class PainelLista(val catalogoId: String, val nome: String, val categorias: List<String>)

/** Categoria escolhida: [lista] = posição da lista, [categoria] = null para "Todos". */
data class PainelFiltro(val lista: Int, val categoria: String?)

data class PainelItem(val id: String, val nome: String, val poster: String?)

/**
 * Guarda o estado da tela (categorias, itens e rolagem) enquanto ela estiver na pilha,
 * para voltar do filme e continuar no mesmo lugar.
 */
@HiltViewModel
class PainelBrowseViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private companion object {
        const val POR_PAGINA = 100
        val http: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        fun codificar(valor: String): String = URLEncoder.encode(valor, "UTF-8").replace("+", "%20")
    }

    var tipo: String = "movie"
        private set
    var base: String? = null
        private set
    var listas by mutableStateOf<List<PainelLista>?>(null)
        private set
    var erro by mutableStateOf<String?>(null)
        private set
    var filtro by mutableStateOf(PainelFiltro(0, null))
        private set
    var carregando by mutableStateOf(false)
        private set
    val itens = mutableStateListOf<PainelItem>()
    val grade = LazyGridState()

    private var pular = 0
    private var temMais = true
    private var trabalho: Job? = null
    private var iniciado = false

    fun iniciar(novoTipo: String) {
        if (iniciado) return
        iniciado = true
        tipo = novoTipo
        base = painelAddonUrl(context)
        viewModelScope.launch { carregarListas() }
    }

    fun escolher(novo: PainelFiltro) {
        if (novo == filtro && itens.isNotEmpty()) return
        filtro = novo
        carregarItens(reiniciar = true)
    }

    fun carregarMais() = carregarItens(reiniciar = false)

    fun tentarDeNovo() {
        erro = null
        if (listas == null) viewModelScope.launch { carregarListas() } else carregarItens(reiniciar = true)
    }

    private suspend fun baixar(url: String): JSONObject? = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) null else JSONObject(r.body?.string().orEmpty())
            }
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun carregarListas() {
        val endereco = base
        if (endereco == null) {
            erro = "Aparelho ainda não ativado."
            return
        }
        val manifesto = baixar("$endereco/manifest.json")
        if (manifesto == null) {
            erro = "Não foi possível carregar. Confira a internet."
            return
        }
        val catalogos = manifesto.optJSONArray("catalogs")
        val achadas = mutableListOf<PainelLista>()
        if (catalogos != null) {
            for (i in 0 until catalogos.length()) {
                val c = catalogos.optJSONObject(i) ?: continue
                if (c.optString("type") != tipo) continue
                val generos = c.optJSONArray("genres")
                val categorias = mutableListOf<String>()
                if (generos != null) {
                    for (j in 0 until generos.length()) {
                        val g = generos.optString(j)
                        if (g.isNotBlank()) categorias.add(g)
                    }
                }
                achadas.add(PainelLista(c.optString("id"), c.optString("name"), categorias))
            }
        }
        listas = achadas
        if (achadas.isEmpty()) {
            erro = "Sua lista não tem conteúdo deste tipo."
        } else {
            carregarItens(reiniciar = true)
        }
    }

    private fun carregarItens(reiniciar: Boolean) {
        val endereco = base ?: return
        val lista = listas?.getOrNull(filtro.lista) ?: return
        if (reiniciar) {
            trabalho?.cancel()
            itens.clear()
            pular = 0
            temMais = true
            carregando = false
        }
        if (carregando || !temMais) return
        carregando = true
        val alvo = filtro
        val inicio = pular
        trabalho = viewModelScope.launch {
            val extras = buildList {
                alvo.categoria?.let { add("genre=" + codificar(it)) }
                if (inicio > 0) add("skip=$inicio")
            }.joinToString("&")
            val url = "$endereco/catalog/$tipo/${codificar(lista.catalogoId)}" +
                (if (extras.isNotEmpty()) "/$extras" else "") + ".json"
            val resposta = baixar(url)
            if (alvo != filtro) return@launch
            if (resposta == null) {
                if (itens.isEmpty()) erro = "Não foi possível carregar esta categoria."
                carregando = false
                return@launch
            }
            val metas = resposta.optJSONArray("metas")
            var recebidos = 0
            if (metas != null) {
                for (i in 0 until metas.length()) {
                    val m = metas.optJSONObject(i) ?: continue
                    val id = m.optString("id")
                    if (id.isBlank()) continue
                    recebidos++
                    if (itens.any { it.id == id }) continue
                    itens.add(
                        PainelItem(
                            id = id,
                            nome = m.optString("name"),
                            poster = m.optString("poster").takeIf { it.startsWith("http") }
                        )
                    )
                }
            }
            pular = inicio + recebidos
            temMais = recebidos >= POR_PAGINA
            carregando = false
        }
    }
}

/**
 * Tela de Filmes, Séries ou Canais: categorias à esquerda, capas à direita.
 * [tipo]: movie | series | channel
 */
@Composable
fun PainelBrowseScreen(
    tipo: String,
    onAbrir: (itemId: String, itemType: String, addonBaseUrl: String, tocarDireto: Boolean) -> Unit,
    viewModel: PainelBrowseViewModel = hiltViewModel()
) {
    LaunchedEffect(tipo) { viewModel.iniciar(tipo) }

    val titulo = when (tipo) {
        "series" -> "Séries"
        "channel" -> "Canais"
        else -> "Filmes"
    }
    val canal = tipo == "channel"
    val listas = viewModel.listas.orEmpty()
    val filtro = viewModel.filtro
    val erro = viewModel.erro

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(start = 24.dp, top = 24.dp, end = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .width(250.dp)
                .fillMaxHeight()
        ) {
            Text(
                text = titulo,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary
            )
            Spacer(modifier = Modifier.height(14.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                listas.forEachIndexed { posicao, lista ->
                    if (listas.size > 1) {
                        item(key = "lista-$posicao") {
                            Text(
                                text = lista.nome,
                                style = MaterialTheme.typography.labelMedium,
                                color = NuvioTheme.colors.TextTertiary,
                                modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp)
                            )
                        }
                    }
                    item(key = "todos-$posicao") {
                        CategoriaBotao(
                            texto = "Todos",
                            selecionado = filtro == PainelFiltro(posicao, null),
                            onClick = { viewModel.escolher(PainelFiltro(posicao, null)) }
                        )
                    }
                    items(lista.categorias, key = { "cat-$posicao-$it" }) { categoria ->
                        CategoriaBotao(
                            texto = categoria,
                            selecionado = filtro == PainelFiltro(posicao, categoria),
                            onClick = { viewModel.escolher(PainelFiltro(posicao, categoria)) }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(20.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            when {
                erro != null -> Aviso(texto = erro, acao = "Tentar de novo", onAcao = viewModel::tentarDeNovo)
                viewModel.itens.isEmpty() && (viewModel.listas == null || viewModel.carregando) -> Aviso(texto = "Carregando…")
                viewModel.itens.isEmpty() -> Aviso(texto = "Nada nesta categoria.")
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (canal) 130.dp else 140.dp),
                    state = viewModel.grade,
                    contentPadding = PaddingValues(top = 52.dp, bottom = 32.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    itemsIndexed(viewModel.itens, key = { _, item -> item.id }) { posicao, item ->
                        CapaItem(
                            item = item,
                            canal = canal,
                            onClick = {
                                val endereco = viewModel.base ?: return@CapaItem
                                onAbrir(item.id, tipo, endereco, canal)
                            }
                        )
                        if (posicao >= viewModel.itens.size - 12) {
                            LaunchedEffect(viewModel.itens.size) { viewModel.carregarMais() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoriaBotao(texto: String, selecionado: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.colors(
            containerColor = if (selecionado) NuvioTheme.colors.BackgroundElevated else Color.Transparent,
            focusedContainerColor = NuvioTheme.colors.BackgroundElevated
        ),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                shape = RoundedCornerShape(8.dp)
            )
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(8.dp)),
        scale = CardDefaults.scale(focusedScale = 1.02f)
    ) {
        Text(
            text = texto,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selecionado) FontWeight.Bold else FontWeight.Normal,
            color = if (selecionado) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun CapaItem(item: PainelItem, canal: Boolean, onClick: () -> Unit) {
    Column {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundElevated,
                focusedContainerColor = NuvioTheme.colors.BackgroundElevated
            ),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(3.dp, NuvioTheme.colors.FocusRing),
                    shape = RoundedCornerShape(10.dp)
                )
            ),
            shape = CardDefaults.shape(shape = RoundedCornerShape(10.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (canal) 1f else 2f / 3f),
                contentAlignment = Alignment.Center
            ) {
                if (item.poster != null) {
                    AsyncImage(
                        model = item.poster,
                        contentDescription = item.nome,
                        contentScale = if (canal) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (canal) 14.dp else 0.dp)
                    )
                } else {
                    Text(
                        text = item.nome,
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
        Text(
            text = item.nome,
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp)
        )
    }
}

@Composable
private fun Aviso(texto: String, acao: String? = null, onAcao: () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = texto,
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextSecondary,
            textAlign = TextAlign.Center
        )
        if (acao != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Card(
                onClick = onAcao,
                colors = CardDefaults.colors(
                    containerColor = NuvioTheme.colors.BackgroundElevated,
                    focusedContainerColor = NuvioTheme.colors.BackgroundElevated
                ),
                border = CardDefaults.border(
                    focusedBorder = Border(
                        border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                        shape = RoundedCornerShape(8.dp)
                    )
                ),
                shape = CardDefaults.shape(shape = RoundedCornerShape(8.dp))
            ) {
                Text(
                    text = acao,
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }
}
