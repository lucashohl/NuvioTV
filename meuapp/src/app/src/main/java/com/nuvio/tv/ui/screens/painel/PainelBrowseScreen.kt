@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.painel

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.painel.PainelRede
import com.nuvio.tv.core.painel.painelAddonUrl
import com.nuvio.tv.core.painel.painelVersao
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Uma lista do cliente (com as categorias dela) para um tipo de conteúdo. */
data class PainelLista(val catalogoId: String, val nome: String, val categorias: List<String>)

/** Categoria escolhida: [lista] = posição da lista, [categoria] = null para "Todos". */
data class PainelFiltro(val lista: Int, val categoria: String?)

data class PainelItem(val id: String, val nome: String, val poster: String?)

private data class PainelConsulta(val filtro: PainelFiltro, val busca: String)

/**
 * Estado das telas Filmes, Séries e Canais (categorias, itens, busca e rolagem).
 * Fica vivo enquanto a tela estiver na pilha, para voltar e continuar no mesmo lugar.
 */
@HiltViewModel
class PainelBrowseViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private companion object {
        const val POR_PAGINA = 100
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
    var busca by mutableStateOf("")
        private set
    var textoBusca by mutableStateOf("")
    var carregando by mutableStateOf(false)
        private set
    val itens = mutableStateListOf<PainelItem>()
    val grade = LazyGridState()

    private var pular = 0
    private var temMais = true
    private var trabalho: Job? = null
    private var iniciado = false
    private var versaoCarregada = ""

    fun iniciar(novoTipo: String) {
        if (iniciado) {
            conferirVersao()
            return
        }
        iniciado = true
        tipo = novoTipo
        recarregarTudo()
    }

    /** O cliente trocou de lista no menu Conta: recarrega tudo desta tela. */
    private fun conferirVersao() {
        if (painelVersao(context) != versaoCarregada || painelAddonUrl(context) != base) recarregarTudo()
    }

    private fun recarregarTudo() {
        trabalho?.cancel()
        base = painelAddonUrl(context)
        versaoCarregada = painelVersao(context)
        listas = null
        erro = null
        itens.clear()
        filtro = PainelFiltro(0, null)
        busca = ""
        textoBusca = ""
        carregando = false
        viewModelScope.launch { carregarListas() }
    }

    fun escolher(novo: PainelFiltro) {
        val semBusca = busca.isEmpty()
        textoBusca = ""
        busca = ""
        if (novo == filtro && semBusca && itens.isNotEmpty()) return
        filtro = novo
        carregarItens(reiniciar = true)
    }

    fun buscar(texto: String) {
        val limpo = texto.trim()
        if (limpo == busca) return
        busca = limpo
        carregarItens(reiniciar = true)
    }

    fun carregarMais() = carregarItens(reiniciar = false)

    fun tentarDeNovo() {
        erro = null
        if (listas == null) viewModelScope.launch { carregarListas() } else carregarItens(reiniciar = true)
    }

    private suspend fun carregarListas() {
        val endereco = base
        if (endereco == null) {
            erro = "Aparelho ainda não ativado."
            return
        }
        val manifesto = PainelRede.pegar("$endereco/manifest.json")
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
            erro = null
        }
        if (carregando || !temMais) return
        carregando = true
        val alvo = PainelConsulta(filtro, busca)
        val inicio = pular
        trabalho = viewModelScope.launch {
            val extras = buildList {
                if (alvo.busca.isNotEmpty()) {
                    add("search=" + PainelRede.codificar(alvo.busca))
                } else {
                    alvo.filtro.categoria?.let { add("genre=" + PainelRede.codificar(it)) }
                }
                if (inicio > 0) add("skip=$inicio")
            }.joinToString("&")
            val url = "$endereco/catalog/$tipo/${PainelRede.codificar(lista.catalogoId)}" +
                (if (extras.isNotEmpty()) "/$extras" else "") + ".json"
            val resposta = PainelRede.pegar(url)
            if (alvo != PainelConsulta(filtro, busca)) return@launch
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
 * Filmes ou Séries: categorias à esquerda; busca e capas à direita.
 * 5 capas por linha ocupando todo o lado direito, com o nome embaixo.
 */
@Composable
fun PainelBrowseScreen(
    tipo: String,
    onAbrirFilme: (itemId: String, addonBaseUrl: String) -> Unit,
    onAbrirSerie: (itemId: String, addonBaseUrl: String) -> Unit,
    viewModel: PainelBrowseViewModel = hiltViewModel()
) {
    LaunchedEffect(tipo) { viewModel.iniciar(tipo) }

    val titulo = if (tipo == "series") "Séries" else "Filmes"
    var focado by remember { mutableStateOf<PainelItem?>(null) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(start = 24.dp, top = 20.dp, end = 12.dp)
    ) {
        PainelColunaCategorias(titulo = titulo, viewModel = viewModel, largura = 230.dp)

        Spacer(modifier = Modifier.width(18.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            PainelCampoBusca(
                texto = viewModel.textoBusca,
                dica = if (tipo == "series") "Buscar série pelo nome" else "Buscar filme pelo nome",
                onMudar = { viewModel.textoBusca = it },
                onBuscar = { viewModel.buscar(it) }
            )
            Text(
                text = when {
                    viewModel.busca.isNotEmpty() -> "Resultados para \"${viewModel.busca}\"" +
                        (focado?.let { " · ${it.nome}" } ?: "")
                    else -> focado?.nome ?: " "
                },
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val erro = viewModel.erro
                when {
                    erro != null -> PainelAviso(texto = erro, acao = "Tentar de novo", onAcao = viewModel::tentarDeNovo)
                    viewModel.itens.isEmpty() && (viewModel.listas == null || viewModel.carregando) -> PainelAviso(texto = "Carregando…")
                    viewModel.itens.isEmpty() -> PainelAviso(
                        texto = if (viewModel.busca.isNotEmpty()) "Nada encontrado com esse nome." else "Nada nesta categoria."
                    )
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(5),
                            state = viewModel.grade,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(viewModel.itens, key = { _, item -> item.id }) { posicao, item ->
                                PainelCapa(
                                    item = item,
                                    onFoco = { focado = item },
                                    onClick = {
                                        val endereco = viewModel.base ?: return@PainelCapa
                                        if (tipo == "series") onAbrirSerie(item.id, endereco) else onAbrirFilme(item.id, endereco)
                                    }
                                )
                                if (posicao >= viewModel.itens.size - 15) {
                                    LaunchedEffect(viewModel.itens.size) { viewModel.carregarMais() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Coluna da esquerda com o título e as categorias (usada em Filmes, Séries e Canais). */
@Composable
fun PainelColunaCategorias(titulo: String, viewModel: PainelBrowseViewModel, largura: androidx.compose.ui.unit.Dp) {
    val listas = viewModel.listas.orEmpty()
    val filtro = viewModel.filtro
    val semBusca = viewModel.busca.isEmpty()
    Column(
        modifier = Modifier
            .width(largura)
            .fillMaxHeight()
    ) {
        Text(
            text = titulo,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = NuvioTheme.colors.TextPrimary
        )
        Spacer(modifier = Modifier.height(12.dp))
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
                    PainelBotaoLista(
                        texto = "Todos",
                        selecionado = semBusca && filtro == PainelFiltro(posicao, null),
                        onClick = { viewModel.escolher(PainelFiltro(posicao, null)) }
                    )
                }
                items(lista.categorias, key = { "cat-$posicao-$it" }) { categoria ->
                    PainelBotaoLista(
                        texto = categoria,
                        selecionado = semBusca && filtro == PainelFiltro(posicao, categoria),
                        onClick = { viewModel.escolher(PainelFiltro(posicao, categoria)) }
                    )
                }
            }
        }
    }
}

/** Linha clicável no estilo das categorias (também usada na lista de canais). */
@Composable
fun PainelBotaoLista(
    texto: String,
    selecionado: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    inicio: (@Composable () -> Unit)? = null
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.colors(
            containerColor = if (selecionado) NuvioTheme.colors.BackgroundElevated else Color.Transparent,
            focusedContainerColor = NuvioTheme.colors.BackgroundElevated
        ),
        border = CardDefaults.border(
            border = if (selecionado) {
                Border(border = BorderStroke(1.dp, NuvioTheme.colors.Border), shape = RoundedCornerShape(8.dp))
            } else {
                Border.None
            },
            focusedBorder = Border(
                border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                shape = RoundedCornerShape(8.dp)
            )
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(8.dp)),
        scale = CardDefaults.scale(focusedScale = 1.02f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            if (inicio != null) {
                inicio()
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text(
                text = texto,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selecionado) FontWeight.Bold else FontWeight.Normal,
                color = if (selecionado) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun PainelCampoBusca(
    texto: String,
    dica: String,
    onMudar: (String) -> Unit,
    onBuscar: (String) -> Unit
) {
    val teclado = LocalSoftwareKeyboardController.current
    val focoCampo = remember { FocusRequester() }
    val focoSuperficie = remember { FocusRequester() }
    var editando by remember { mutableStateOf(false) }

    // Busca sozinha quando o cliente para de digitar.
    LaunchedEffect(texto) {
        delay(700L)
        val limpo = texto.trim()
        if (limpo.isEmpty() || limpo.length >= 2) onBuscar(limpo)
    }
    // Apertou OK na barra: entra no campo e abre o teclado.
    LaunchedEffect(editando) {
        if (editando) {
            runCatching { focoCampo.requestFocus() }
            teclado?.show()
        }
    }

    Surface(
        onClick = { editando = true },
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focoSuperficie),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundElevated,
            focusedContainerColor = NuvioTheme.colors.BackgroundElevated
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, NuvioTheme.colors.Border),
                shape = RoundedCornerShape(10.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, NuvioTheme.colors.FocusRing),
                shape = RoundedCornerShape(10.dp)
            )
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
            BasicTextField(
                value = texto,
                onValueChange = onMudar,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        onBuscar(texto)
                        editando = false
                        teclado?.hide()
                        runCatching { focoSuperficie.requestFocus() }
                    },
                    onDone = {
                        onBuscar(texto)
                        editando = false
                        teclado?.hide()
                        runCatching { focoSuperficie.requestFocus() }
                    }
                ),
                textStyle = TextStyle(color = NuvioTheme.colors.TextPrimary, fontSize = 18.sp),
                cursorBrush = SolidColor(if (editando) NuvioTheme.colors.TextPrimary else Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focoCampo)
                    .focusProperties { canFocus = editando }
                    .onFocusChanged {
                        if (!it.isFocused && editando) {
                            editando = false
                            teclado?.hide()
                        }
                    },
                decorationBox = { campo ->
                    Box {
                        if (texto.isEmpty()) {
                            Text(
                                text = dica,
                                style = MaterialTheme.typography.bodyLarge,
                                color = NuvioTheme.colors.TextTertiary
                            )
                        }
                        campo()
                    }
                }
            )
        }
    }
}

@Composable
private fun PainelCapa(
    item: PainelItem,
    onFoco: () -> Unit,
    onClick: () -> Unit
) {
    Column {
        Card(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { if (it.isFocused) onFoco() },
            colors = CardDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundElevated,
                focusedContainerColor = NuvioTheme.colors.BackgroundElevated
            ),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(3.dp, NuvioTheme.colors.FocusRing),
                    shape = RoundedCornerShape(8.dp)
                )
            ),
            shape = CardDefaults.shape(shape = RoundedCornerShape(8.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = item.nome,
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(6.dp)
                )
                if (item.poster != null) {
                    AsyncImage(
                        model = item.poster,
                        contentDescription = item.nome,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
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
fun PainelAviso(texto: String, acao: String? = null, onAcao: () -> Unit = {}) {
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
