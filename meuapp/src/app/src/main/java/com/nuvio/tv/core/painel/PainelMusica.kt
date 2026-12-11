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
    val url: String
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
        val itens = lista.map { f ->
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
        }
        p.shuffleModeEnabled = embaralhar
        aleatorio = embaralhar
        val comeco = if (embaralhar) lista.indices.random() else inicio.coerceIn(0, lista.lastIndex)
        p.setMediaItems(itens, comeco, 0L)
        indice = comeco
        p.prepare()
        p.play()
        iniciarServico(context)
    }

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
