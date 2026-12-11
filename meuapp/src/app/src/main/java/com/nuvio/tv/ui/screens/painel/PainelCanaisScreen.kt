@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.painel

import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.painel.PainelRede
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Troca .m3u8 por .ts (e o contrário): usado quando um formato não abre. */
private fun formatoAlternativo(url: String): String? = when {
    url.endsWith(".m3u8") -> url.removeSuffix(".m3u8") + ".ts"
    url.endsWith(".ts") -> url.removeSuffix(".ts") + ".m3u8"
    else -> null
}

private fun itemDeMidia(url: String): MediaItem {
    val construtor = MediaItem.Builder().setUri(url)
    if (url.endsWith(".m3u8")) construtor.setMimeType(MimeTypes.APPLICATION_M3U8)
    return construtor.build()
}

/**
 * Canais: categorias | canais da categoria | mini player.
 * Clicou no canal, já toca ao lado. Clicou de novo (ou "Tela cheia"), abre em tela cheia.
 * Em tela cheia, para baixo/para cima troca de canal.
 */
@Composable
fun PainelCanaisScreen(viewModel: PainelBrowseViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { viewModel.iniciar("channel") }
    // Canal ao vivo e música ao mesmo tempo não: pausa a música.
    LaunchedEffect(Unit) { com.nuvio.tv.core.painel.PainelMusica.pausar() }

    val context = LocalContext.current
    val escopo = rememberCoroutineScope()
    var atual by remember { mutableStateOf<PainelItem?>(null) }
    var endereco by remember { mutableStateOf<String?>(null) }
    var tentouAlternativo by remember { mutableStateOf(false) }
    var situacao by remember { mutableStateOf("Escolha um canal para assistir.") }
    var telaCheia by remember { mutableStateOf(false) }
    var mostrarNome by remember { mutableStateOf(0L) }

    val player = remember {
        ExoPlayer.Builder(context).build().apply { playWhenReady = true }
    }

    DisposableEffect(player) {
        val ouvinte = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) situacao = ""
                if (playbackState == Player.STATE_BUFFERING && atual != null) situacao = "Carregando…"
            }

            override fun onPlayerError(error: PlaybackException) {
                // Formato "híbrido": se o HLS não abrir, tenta o TS (e o contrário).
                val alternativo = endereco?.let { formatoAlternativo(it) }
                if (!tentouAlternativo && alternativo != null) {
                    tentouAlternativo = true
                    endereco = alternativo
                    player.setMediaItem(itemDeMidia(alternativo))
                    player.prepare()
                    player.play()
                } else {
                    situacao = "Não foi possível reproduzir este canal."
                }
            }
        }
        player.addListener(ouvinte)
        onDispose {
            player.removeListener(ouvinte)
            player.release()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observador = LifecycleEventObserver { _, evento ->
            if (evento == Lifecycle.Event.ON_STOP) player.pause()
            if (evento == Lifecycle.Event.ON_START && atual != null) player.play()
        }
        lifecycleOwner.lifecycle.addObserver(observador)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observador) }
    }

    fun tocar(canal: PainelItem) {
        val base = viewModel.base ?: return
        atual = canal
        situacao = "Carregando…"
        mostrarNome = System.currentTimeMillis()
        escopo.launch {
            val url = PainelRede.enderecoDoVideo(base, "channel", canal.id)
            if (atual?.id != canal.id) return@launch
            if (url == null) {
                situacao = "Canal indisponível no momento."
                player.stop()
                return@launch
            }
            tentouAlternativo = false
            endereco = url
            player.setMediaItem(itemDeMidia(url))
            player.prepare()
            player.play()
        }
    }

    fun trocarCanal(passo: Int) {
        val lista = viewModel.itens
        if (lista.isEmpty()) return
        val agora = lista.indexOfFirst { it.id == atual?.id }
        val proximo = if (agora < 0) 0 else (agora + passo + lista.size) % lista.size
        tocar(lista[proximo])
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(start = 24.dp, top = 20.dp, end = 20.dp)
    ) {
        PainelColunaCategorias(titulo = "Canais", viewModel = viewModel, largura = 210.dp)

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier
                .width(280.dp)
                .fillMaxHeight()
        ) {
            val filtro = viewModel.filtro
            Text(
                text = filtro.categoria ?: "Todos os canais",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp, start = 4.dp)
            )
            val erro = viewModel.erro
            when {
                erro != null -> PainelAviso(texto = erro, acao = "Tentar de novo", onAcao = viewModel::tentarDeNovo)
                viewModel.itens.isEmpty() && (viewModel.listas == null || viewModel.carregando) -> PainelAviso(texto = "Carregando…")
                viewModel.itens.isEmpty() -> PainelAviso(texto = "Nenhum canal nesta categoria.")
                else -> {
                    val estadoLista = rememberLazyListState()
                    LazyColumn(
                        state = estadoLista,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        itemsIndexed(viewModel.itens, key = { _, canal -> canal.id }) { posicao, canal ->
                            val tocando = atual?.id == canal.id
                            PainelBotaoLista(
                                texto = canal.nome,
                                selecionado = tocando,
                                onClick = {
                                    if (tocando && situacao.isEmpty()) telaCheia = true else tocar(canal)
                                },
                                inicio = {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0x22FFFFFF)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (canal.poster != null) {
                                            AsyncImage(
                                                model = canal.poster,
                                                contentDescription = null,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                            )
                            if (posicao >= viewModel.itens.size - 20) {
                                LaunchedEffect(viewModel.itens.size) { viewModel.carregarMais() }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(18.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(top = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            isFocusable = false
                            isFocusableInTouchMode = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            keepScreenOn = true
                        }
                    },
                    update = { view ->
                        val alvo = if (telaCheia) null else player
                        if (view.player !== alvo) view.player = alvo
                    },
                    onRelease = { view -> view.player = null },
                    modifier = Modifier.fillMaxSize()
                )
                if (situacao.isNotEmpty()) {
                    Text(
                        text = situacao,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier
                            .background(Color(0x99000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = atual?.nome ?: "",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (atual != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Card(
                    onClick = { telaCheia = true },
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
                        text = "Tela cheia",
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Aperte OK no canal de novo para tela cheia. Na tela cheia, para cima e para baixo trocam de canal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextTertiary
                )
            }
        }
    }

    if (telaCheia) {
        val foco = remember { FocusRequester() }
        Dialog(
            onDismissRequest = { telaCheia = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            // Sem a sombra que o Android põe atrás de janelas de diálogo (deixava o vídeo escuro).
            val janela = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect {
                janela?.setDimAmount(0f)
                janela?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .focusRequester(foco)
                    .focusable()
                    // Celular/tablet: deslizar para cima/baixo troca de canal; tocar mostra o nome;
                    // dois toques saem da tela cheia.
                    .pointerInput(Unit) {
                        var arrasto = 0f
                        detectVerticalDragGestures(
                            onDragStart = { arrasto = 0f },
                            onDragEnd = {
                                val limite = 60.dp.toPx()
                                if (arrasto < -limite) trocarCanal(1) else if (arrasto > limite) trocarCanal(-1)
                            }
                        ) { mudanca, delta ->
                            mudanca.consume()
                            arrasto += delta
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { mostrarNome = System.currentTimeMillis() },
                            onDoubleTap = { telaCheia = false }
                        )
                    }
                    .onKeyEvent { evento ->
                        if (evento.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (evento.key) {
                            Key.DirectionDown, Key.ChannelDown -> {
                                trocarCanal(1)
                                true
                            }
                            Key.DirectionUp, Key.ChannelUp -> {
                                trocarCanal(-1)
                                true
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                mostrarNome = System.currentTimeMillis()
                                true
                            }
                            else -> false
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            isFocusable = false
                            isFocusableInTouchMode = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            keepScreenOn = true
                        }
                    },
                    update = { view -> if (view.player !== player) view.player = player },
                    onRelease = { view -> view.player = null },
                    modifier = Modifier.fillMaxSize()
                )
                var nomeVisivel by remember { mutableStateOf(true) }
                LaunchedEffect(mostrarNome) {
                    nomeVisivel = true
                    delay(4000L)
                    nomeVisivel = false
                }
                if (nomeVisivel || situacao.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(32.dp)
                            .background(Color(0xAA000000), RoundedCornerShape(10.dp))
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = atual?.nome ?: "",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = situacao.ifEmpty { "▲ ▼ ou deslize para trocar de canal  ·  Voltar sai da tela cheia" },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xCCFFFFFF)
                        )
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(100L)
                runCatching { foco.requestFocus() }
            }
        }
    }
}
