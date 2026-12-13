package com.nuvio.tv.core.painel

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Uma música da biblioteca do painel. */
data class PainelFaixa(
    val id: Int,
    val titulo: String,
    val artista: String,
    val album: String,
    val capa: String,
    val url: String,
    val duracao: Int = 0
)

/** Um álbum ou playlist da biblioteca do painel. */
data class PainelAlbum(
    val id: Int,
    val nome: String,
    val artista: String,
    val capa: String,
    val total: Int,
    val ano: Int = 0
)

/**
 * Tocador de músicas do app. Um só para o app todo: a música continua tocando
 * quando o cliente troca de menu e também com o app em segundo plano (notificação).
 */
object PainelMusica {
    private var player: ExoPlayer? = null
    private var contexto: Context? = null

    var fila by mutableStateOf<List<PainelFaixa>>(emptyList())
        private set
    var indice by mutableIntStateOf(-1)
        private set
    var tocando by mutableStateOf(false)
        private set
    var carregando by mutableStateOf(false)
        private set
    var aleatorio by mutableStateOf(false)
        private set
    var erro by mutableStateOf<String?>(null)
        private set
    /** Player.REPEAT_MODE_OFF / ALL / ONE */
    var repetir by mutableIntStateOf(Player.REPEAT_MODE_ALL)
        private set

    val atual: PainelFaixa? get() = fila.getOrNull(indice)

    fun garantir(context: Context): ExoPlayer {
        player?.let { return it }
        val app = context.applicationContext
        contexto = app
        val p = ExoPlayer.Builder(app)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true // pausa sozinho quando um filme/canal começa
            )
            .setHandleAudioBecomingNoisy(true) // fone desconectado: pausa
            .build()
        p.repeatMode = Player.REPEAT_MODE_ALL
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                tocando = isPlaying
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                indice = p.currentMediaItemIndex
                erro = null
                val f = fila.getOrNull(indice)
                val ctx = contexto
                if (f != null && ctx != null) PainelMusicaLocal.registrarTocada(ctx, f)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                carregando = playbackState == Player.STATE_BUFFERING
            }

            override fun onPlayerError(error: PlaybackException) {
                erro = "Não foi possível tocar esta música."
                if (p.mediaItemCount > 1 && p.hasNextMediaItem()) {
                    p.seekToNextMediaItem()
                    p.prepare()
                    p.play()
                }
            }
        })
        player = p
        return p
    }

    fun tocar(context: Context, lista: List<PainelFaixa>, inicio: Int, embaralhar: Boolean = false) {
        if (lista.isEmpty()) return
        val p = garantir(context)
        fila = lista
        erro = null
        val itens = lista.map { item(it) }
        p.shuffleModeEnabled = embaralhar
        aleatorio = embaralhar
        val comeco = if (embaralhar) lista.indices.random() else inicio.coerceIn(0, lista.lastIndex)
        p.setMediaItems(itens, comeco, 0L)
        indice = comeco
        p.prepare()
        p.play()
        iniciarServico(context)
    }

    private fun item(f: PainelFaixa): MediaItem =
        MediaItem.Builder()
            .setUri(f.url)
            .setMediaId(f.id.toString())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(f.titulo)
                    .setArtist(f.artista)
                    .setAlbumTitle(f.album)
                    .apply { if (f.capa.isNotBlank()) setArtworkUri(android.net.Uri.parse(f.capa)) }
                    .build()
            )
            .build()

    fun alternar() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            p.play()
        }
    }

    fun pausar() {
        player?.pause()
    }

    fun proxima() {
        player?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
    }

    fun anterior() {
        val p = player ?: return
        if (p.currentPosition > 3000L || !p.hasPreviousMediaItem()) p.seekTo(0L) else p.seekToPreviousMediaItem()
    }

    fun trocarRepetir() {
        val p = player ?: return
        p.repeatMode = when (p.repeatMode) {
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_ALL
        }
        repetir = p.repeatMode
    }

    /** Põe a música no fim da fila (ou começa a tocar, se nada estiver tocando). */
    fun adicionarNaFila(context: Context, f: PainelFaixa) {
        val p = player
        if (p == null || fila.isEmpty() || p.mediaItemCount == 0) {
            tocar(context, listOf(f), 0)
            return
        }
        p.addMediaItem(item(f))
        fila = fila + f
    }

    fun irPara(ms: Long) {
        val p = player ?: return
        p.seekTo(ms.coerceAtLeast(0L))
    }

    fun trocarAleatorio() {
        val p = player ?: return
        p.shuffleModeEnabled = !p.shuffleModeEnabled
        aleatorio = p.shuffleModeEnabled
    }

    fun pular(ms: Long) {
        val p = player ?: return
        val dur = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        p.seekTo((p.currentPosition + ms).coerceIn(0L, dur))
    }

    fun tocarIndice(i: Int) {
        val p = player ?: return
        if (i in 0 until p.mediaItemCount) {
            p.seekTo(i, 0L)
            p.play()
        }
    }

    fun posicao(): Long = player?.currentPosition ?: 0L
    fun duracao(): Long = player?.duration?.takeIf { it > 0 } ?: 0L

    fun parar() {
        player?.stop()
        player?.clearMediaItems()
        fila = emptyList()
        indice = -1
        tocando = false
    }

    private fun iniciarServico(context: Context) {
        // O app está aberto: o serviço sobe normal e o próprio Media3 o põe em primeiro plano ao tocar.
        runCatching { context.startService(Intent(context, PainelMusicaServico::class.java)) }
    }

    internal fun player(context: Context): ExoPlayer = garantir(context)
}

/** Mantém a música tocando com o app em segundo plano e mostra os controles na notificação. */
class PainelMusicaServico : MediaSessionService() {
    private var sessao: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val abrir = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        sessao = MediaSession.Builder(this, PainelMusica.player(this))
            .setId("padaria_musica")
            .apply { if (abrir != null) setSessionActivity(abrir) }
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = sessao

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App fechado pelo cliente: para a música.
        PainelMusica.parar()
        stopSelf()
    }

    override fun onDestroy() {
        sessao?.release()
        sessao = null
        super.onDestroy()
    }
}


/**
 * O que o cliente guarda no aparelho: músicas curtidas, álbuns salvos e tocadas recentemente.
 * Os endereços são guardados sem o código de acesso ({T}), que é posto de volta na hora de usar.
 */
object PainelMusicaLocal {
    private const val PREFS = "painel_musica_local"
    private const val MAX_RECENTES = 20

    var curtidas by mutableStateOf<List<PainelFaixa>>(emptyList())
        private set
    var salvos by mutableStateOf<List<PainelAlbum>>(emptyList())
        private set
    var recentes by mutableStateOf<List<PainelFaixa>>(emptyList())
        private set
    private var carregado = false

    fun carregar(context: Context) {
        if (carregado) return
        carregado = true
        val pr = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val t = painelToken(context).orEmpty()
        curtidas = lerFaixas(pr.getString("curtidas", null), t)
        recentes = lerFaixas(pr.getString("recentes", null), t)
        salvos = runCatching {
            val a = org.json.JSONArray(pr.getString("salvos", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                PainelAlbum(o.optInt("id"), o.optString("nome"), o.optString("artista"), comToken(o.optString("capa"), t), o.optInt("total"))
            }
        }.getOrDefault(emptyList())
    }

    fun curtida(f: PainelFaixa): Boolean = curtidas.any { it.id == f.id }
    fun salvo(a: PainelAlbum): Boolean = salvos.any { it.id == a.id }

    fun trocarCurtida(context: Context, f: PainelFaixa) {
        carregar(context)
        curtidas = if (curtida(f)) curtidas.filterNot { it.id == f.id } else listOf(f) + curtidas
        gravar(context)
    }

    fun trocarSalvo(context: Context, a: PainelAlbum) {
        carregar(context)
        salvos = if (salvo(a)) salvos.filterNot { it.id == a.id } else listOf(a) + salvos
        gravar(context)
    }

    fun registrarTocada(context: Context, f: PainelFaixa) {
        carregar(context)
        recentes = (listOf(f) + recentes.filterNot { it.id == f.id }).take(MAX_RECENTES)
        gravar(context)
    }

    private fun gravar(context: Context) {
        val salvosJson = org.json.JSONArray()
        salvos.forEach { a ->
            salvosJson.put(org.json.JSONObject().put("id", a.id).put("nome", a.nome).put("artista", a.artista)
                .put("capa", semToken(a.capa)).put("total", a.total))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("curtidas", escreverFaixas(curtidas))
            .putString("recentes", escreverFaixas(recentes))
            .putString("salvos", salvosJson.toString())
            .apply()
    }

    private fun semToken(url: String) = url.replace(Regex("([?&]t=)[^&]+"), "$1{T}")
    private fun comToken(url: String, t: String) = url.replace("{T}", t)

    private fun escreverFaixas(lista: List<PainelFaixa>): String {
        val a = org.json.JSONArray()
        lista.forEach { f ->
            a.put(org.json.JSONObject().put("id", f.id).put("titulo", f.titulo).put("artista", f.artista)
                .put("album", f.album).put("capa", semToken(f.capa)).put("url", semToken(f.url)).put("duracao", f.duracao))
        }
        return a.toString()
    }

    private fun lerFaixas(json: String?, t: String): List<PainelFaixa> = runCatching {
        val a = org.json.JSONArray(json ?: "[]")
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            PainelFaixa(o.optInt("id"), o.optString("titulo"), o.optString("artista"), o.optString("album"),
                comToken(o.optString("capa"), t), comToken(o.optString("url"), t), o.optInt("duracao"))
        }
    }.getOrDefault(emptyList())
}
