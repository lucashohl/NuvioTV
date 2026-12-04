package com.nuvio.tv.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil3.compose.AsyncImage
import com.nuvio.tv.core.painel.PainelMarca
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.brandWordmarkResource

/**
 * Logo do app (tela de carregamento, menu lateral e telas de perfil).
 * Padaria: usa a logo configurada no painel; sem ela (ou sem internet), usa a logo embutida.
 */
@Composable
fun BrandWordmark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    drawableOverride: Int? = null
) {
    PainelMarca.iniciar(LocalContext.current)
    val embutida = painterResource(id = drawableOverride ?: NuvioTheme.currentTheme.brandWordmarkResource)
    val doPainel = PainelMarca.logo
    if (doPainel.isNullOrBlank()) {
        Image(
            painter = embutida,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            alpha = alpha
        )
    } else {
        AsyncImage(
            model = doPainel,
            contentDescription = contentDescription,
            modifier = modifier,
            error = embutida,
            fallback = embutida,
            contentScale = contentScale,
            alpha = alpha
        )
    }
}
