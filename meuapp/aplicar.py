#!/usr/bin/env python3
"""
Aplica a sua marca e a ligação com o painel no código do NuvioTV.

Rode na raiz do projeto (a pasta que tem 'app/' e 'meuapp/'):
    python3 meuapp/aplicar.py

Pode rodar quantas vezes quiser: o que já foi aplicado não é aplicado de novo.
Lê as configurações de meuapp/config.json e as imagens de meuapp/marca/.
"""
import json
import re
import shutil
import sys
from pathlib import Path

RAIZ = Path.cwd()
MEU = RAIZ / "meuapp"
APP = RAIZ / "app"
MAIN = APP / "src" / "main"
JAVA = MAIN / "java" / "com" / "nuvio" / "tv"


def falhar(msg):
    print("ERRO:", msg)
    sys.exit(1)


def ler(p):
    # newline="" mantém as quebras de linha do jeito que estão no arquivo
    with open(p, encoding="utf-8", newline="") as f:
        return f.read()


def gravar(p, txt):
    with open(p, "w", encoding="utf-8", newline="") as f:
        f.write(txt)


def trocar_uma_vez(arquivo, marcador, ancora, novo, descricao):
    """Troca 'ancora' por 'novo', só se 'marcador' ainda não estiver no arquivo."""
    txt = ler(arquivo)
    if marcador in txt:
        print(f"  = {descricao} (já aplicado)")
        return
    if ancora not in txt:
        falhar(f"não achei o ponto de encaixe para: {descricao}\n  arquivo: {arquivo}\n"
               "  (o NuvioTV pode ter mudado; me mande este erro)")
    gravar(arquivo, txt.replace(ancora, novo, 1))
    print(f"  + {descricao}")


def inserir_toque_dialogos(txt):
    """Põe ToqueTv.Janela() no começo do conteúdo de cada chamada Dialog(...) { ... }."""
    saida, i, n = [], 0, 0
    for m in re.finditer(r"(?m)^([ \t]*)Dialog\(", txt):
        if m.start() < i:
            continue
        j, prof = m.end(), 1
        while j < len(txt) and prof:
            if txt[j] == "(":
                prof += 1
            elif txt[j] == ")":
                prof -= 1
            j += 1
        k = j
        while k < len(txt) and txt[k] in " \t":
            k += 1
        if k >= len(txt) or txt[k] != "{":
            continue
        fim_linha = txt.find("\n", k)
        if fim_linha < 0 or txt[k + 1:fim_linha].strip() not in ("", "\r"):
            continue
        recuo = m.group(1) + "    "
        saida.append(txt[i:fim_linha + 1])
        saida.append(f"{recuo}com.nuvio.tv.core.painel.ToqueTv.Janela()\n")
        i = fim_linha + 1
        n += 1
    saida.append(txt[i:])
    return "".join(saida), n


def kotlin_str(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'


def main():
    if not (APP / "build.gradle.kts").exists() or not MEU.exists():
        falhar("rode este script na raiz do projeto NuvioTV (onde ficam as pastas app/ e meuapp/).")

    cfg = json.loads(ler(MEU / "config.json"))
    nome = cfg["nome"].strip()
    painel = cfg["painel_url"].strip().rstrip("/")
    app_id = cfg["application_id"].strip()
    versao_nome = str(cfg.get("versao_nome", "1.0.0")).strip()
    versao_codigo = int(cfg.get("versao_codigo", 1))

    if not re.match(r"^https?://[^/\s]+$", painel):
        falhar("painel_url precisa ser só o endereço, ex.: http://padaria.maxgestor.pro")
    if not re.match(r"^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$", app_id):
        falhar("application_id inválido. Use algo como pro.maxgestor.padaria (minúsculas, com pontos).")
    if app_id.startswith("com.nuvio"):
        falhar("escolha um application_id seu (não pode começar com com.nuvio).")

    print("1) Copiando os arquivos novos")
    for origem in (MEU / "src").rglob("*"):
        if origem.is_file():
            destino = RAIZ / origem.relative_to(MEU / "src")
            destino.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(origem, destino)
            print("  +", destino.relative_to(RAIZ))

    pasta_cfg = JAVA / "core" / "painel"
    pasta_cfg.mkdir(parents=True, exist_ok=True)
    gravar(pasta_cfg / "PainelConfig.kt",
           "package com.nuvio.tv.core.painel\n\n"
           "/** Gerado por meuapp/aplicar.py a partir de meuapp/config.json. */\n"
           "object PainelConfig {\n"
           f"    const val URL_PAINEL = {kotlin_str(painel)}\n"
           f"    const val NOME_APP = {kotlin_str(nome)}\n"
           "}\n")
    print("  + PainelConfig.kt (painel:", painel + ")")

    print("2) Ligando a tela de ativação na abertura do app")
    main_activity = JAVA / "MainActivity.kt"
    trocar_uma_vez(main_activity, "import com.nuvio.tv.core.painel.PainelSessao",
                   "import com.nuvio.tv.ui.components.StartupDestination\n",
                   "import com.nuvio.tv.ui.components.StartupDestination\n"
                   "import com.nuvio.tv.core.painel.PainelEstado\n"
                   "import com.nuvio.tv.core.painel.PainelSessao\n"
                   "import com.nuvio.tv.ui.screens.painel.PainelLoginScreen\n",
                   "imports")
    trocar_uma_vez(main_activity, "lateinit var painelSessao: PainelSessao",
                   "    lateinit var experienceModeDataStore: ExperienceModeDataStore\n",
                   "    lateinit var experienceModeDataStore: ExperienceModeDataStore\n\n"
                   "    @Inject\n"
                   "    lateinit var painelSessao: PainelSessao\n",
                   "injeção da sessão do painel")
    trocar_uma_vez(main_activity, "val painelEstado by painelSessao.estado.collectAsState()",
                   "            val authState by authManager.authState.collectAsState()\n",
                   "            val authState by authManager.authState.collectAsState()\n"
                   "            val painelEstado by painelSessao.estado.collectAsState()\n",
                   "estado do painel na tela")
    trocar_uma_vez(main_activity, "PainelLoginScreen(",
                   "                    if (!surfaceContentReady) {\n"
                   "                        // Still loading auth state; nothing to show yet.\n"
                   "                    } else if (\n",
                   "                    if (painelEstado !is PainelEstado.Liberado) {\n"
                   "                        // Painel: só entra quem estiver liberado.\n"
                   "                        startupDestination = StartupDestination.Setup\n"
                   "                        PainelLoginScreen(\n"
                   "                            sessao = painelSessao,\n"
                   "                            onSair = { finish() }\n"
                   "                        )\n"
                   "                    } else if (!surfaceContentReady) {\n"
                   "                        // Still loading auth state; nothing to show yet.\n"
                   "                    } else if (\n",
                   "bloqueio até liberar")
    trocar_uma_vez(main_activity, "painelSessao.verificar()",
                   "    override fun onResume() {\n        super.onResume()\n",
                   "    override fun onResume() {\n        super.onResume()\n"
                   "        lifecycleScope.launch { painelSessao.verificar() }\n",
                   "conferir o painel ao abrir/voltar ao app")

    print("3) Sem addons padrão do Nuvio (o app usa só o do painel)")
    trocar_uma_vez(JAVA / "data" / "local" / "AddonPreferences.kt", "private fun getDefaultAddons(): Set<String> = emptySet()",
                   'private fun getDefaultAddons(): Set<String> = setOf(\n'
                   '        "https://v3-cinemeta.strem.io",\n'
                   '        "https://opensubtitles-v3.strem.io"\n'
                   '    )',
                   "private fun getDefaultAddons(): Set<String> = emptySet()",
                   "addons padrão")

    print("4) Nome, identificação e versão do app")
    gradle = APP / "build.gradle.kts"
    txt = ler(gradle)
    txt2 = re.sub(r'(defaultConfig\s*\{[^}]*?applicationId\s*=\s*)"[^"]*"', lambda m: m.group(1) + f'"{app_id}"', txt, count=1, flags=re.S)
    txt2 = re.sub(r'(defaultConfig\s*\{[^}]*?versionCode\s*=\s*)\d+', lambda m: m.group(1) + str(versao_codigo), txt2, count=1, flags=re.S)
    txt2 = re.sub(r'(defaultConfig\s*\{[^}]*?versionName\s*=\s*)"[^"]*"', lambda m: m.group(1) + f'"{versao_nome}"', txt2, count=1, flags=re.S)
    # Desliga a atualização automática do Nuvio oficial (senão o app ofereceria trocar pelo Nuvio).
    txt2 = re.sub(r'(create\("full"\)\s*\{.*?FEATURE_IN_APP_UPDATES_ENABLED",\s*)"true"', r'\1"false"', txt2, count=1, flags=re.S)
    if f'applicationId = "{app_id}"' not in txt2:
        falhar("não consegui trocar o applicationId no app/build.gradle.kts")
    gravar(gradle, txt2)
    print(f"  + applicationId={app_id}  versão={versao_nome} ({versao_codigo})  atualizador do Nuvio desligado")

    n = 0
    for strings in (MAIN / "res").glob("values*/strings.xml"):
        s = ler(strings)
        novo = re.sub(r'(<string name="app_name"[^>]*>)[^<]*(</string>)', lambda m: m.group(1) + nome.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'") + m.group(2), s)
        if novo != s:
            gravar(strings, novo)
            n += 1
    print(f"  + nome '{nome}' em {n} idioma(s)")

    print("6) Menu lateral: Filmes, Canais, Séries e Conta (sem Biblioteca)")
    trocar_uma_vez(main_activity, "import androidx.compose.material.icons.filled.LiveTv",
                   "import androidx.compose.material.icons.filled.Home\n",
                   "import androidx.compose.material.icons.filled.Home\n"
                   "import androidx.compose.material.icons.filled.AccountCircle\n"
                   "import androidx.compose.material.icons.filled.LiveTv\n"
                   "import androidx.compose.material.icons.filled.Movie\n"
                   "import androidx.compose.material.icons.filled.Tv\n",
                   "ícones do menu")
    trocar_uma_vez(main_activity, 'add("painel_filmes")',
                   "                            add(Screen.Home.route)\n",
                   "                            add(Screen.Home.route)\n"
                   '                            add("painel_filmes")\n'
                   '                            add("painel_canais")\n'
                   '                            add("painel_series")\n'
                   '                            add("painel_conta")\n',
                   "telas do menu como telas principais")
    def item_menu(rota, nome, icone):
        return ("                            add(\n"
                "                                DrawerItem(\n"
                f'                                    route = "{rota}",\n'
                f'                                    label = "{nome}",\n'
                f"                                    icon = Icons.Default.{icone}\n"
                "                                )\n"
                "                            )\n")
    ancora_home = ("                            add(\n"
                   "                                DrawerItem(\n"
                   "                                    route = Screen.Home.route,\n"
                   "                                    label = strNavHome,\n"
                   "                                    icon = Icons.Default.Home\n"
                   "                                )\n"
                   "                            )\n")
    trocar_uma_vez(main_activity, 'route = "painel_filmes"', ancora_home,
                   ancora_home + item_menu("painel_filmes", "Filmes", "Movie")
                   + item_menu("painel_canais", "Canais", "LiveTv")
                   + item_menu("painel_series", "Séries", "Tv"),
                   "itens Filmes, Canais e Séries no menu")
    ancora_biblioteca = ("                            add(\n"
                         "                                DrawerItem(\n"
                         "                                    route = Screen.Library.route,\n"
                         "                                    label = strNavLibrary,\n"
                         "                                    iconRes = R.raw.sidebar_library\n"
                         "                                )\n"
                         "                            )\n")
    trocar_uma_vez(main_activity, 'route = "painel_conta"', ancora_biblioteca,
                   item_menu("painel_conta", "Conta", "AccountCircle"),
                   "Biblioteca trocada por Conta")

    nav_host = JAVA / "ui" / "navigation" / "NuvioNavHost.kt"
    trocar_uma_vez(nav_host, "import com.nuvio.tv.ui.screens.painel.PainelBrowseScreen",
                   "import com.nuvio.tv.ui.screens.search.DiscoverScreen\n",
                   "import com.nuvio.tv.ui.screens.search.DiscoverScreen\n"
                   "import com.nuvio.tv.ui.screens.painel.PainelBrowseScreen\n"
                   "import com.nuvio.tv.ui.screens.painel.PainelCanaisScreen\n"
                   "import com.nuvio.tv.ui.screens.painel.PainelContaScreen\n"
                   ,
                   "import das telas do painel")
    rotas = ""
    for rota, tipo in (("painel_filmes", "movie"), ("painel_series", "series")):
        rotas += (f'        rootComposable("{rota}") {{\n'
                  "            PainelBrowseScreen(\n"
                  f'                tipo = "{tipo}",\n'
                  "                onAbrirFilme = { itemId, addonBaseUrl ->\n"
                  "                    navController.navigate(\n"
                  "                        Screen.Detail.createRoute(\n"
                  "                            itemId = itemId,\n"
                  '                            itemType = "movie",\n'
                  "                            addonBaseUrl = addonBaseUrl\n"
                  "                        )\n"
                  "                    )\n"
                  "                },\n"
                  "                onAbrirSerie = { itemId, addonBaseUrl ->\n"
                  "                    navController.navigate(\n"
                  "                        Screen.Detail.createRoute(\n"
                  "                            itemId = itemId,\n"
                  '                            itemType = "series",\n'
                  "                            addonBaseUrl = addonBaseUrl\n"
                  "                        )\n"
                  "                    )\n"
                  "                }\n"
                  "            )\n"
                  "        }\n\n")
    rotas += ('        rootComposable("painel_canais") {\n'
              "            PainelCanaisScreen()\n"
              "        }\n\n"
              '        rootComposable("painel_conta") {\n'
              "            PainelContaScreen()\n"
              "        }\n\n"
              )
    trocar_uma_vez(nav_host, 'rootComposable("painel_filmes")',
                   "        rootComposable(Screen.Library.route) {\n",
                   rotas + "        rootComposable(Screen.Library.route) {\n",
                   "rotas das telas Filmes, Canais, Séries e Conta")

    print("10) Configurações mais simples")
    telas_ajustes = JAVA / "ui" / "screens" / "settings"
    trocar_uma_vez(telas_ajustes / "SettingsCatalog.kt", "SettingsCategory.LAYOUT, SettingsCategory.TRACKING -> false",
                   "        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable\n",
                   "        SettingsCategory.WATCH_PARTY, SettingsCategory.LAYOUT, SettingsCategory.TRACKING -> false\n",
                   "sem Assistir juntos, Layout e Rastreamento")
    trocar_uma_vez(telas_ajustes / "PlaybackSettingsModel.kt", "section != PlaybackSection.P2P &&",
                   "        section != PlaybackSection.BUFFER_NETWORK || settings.usesExoPlayerEngine\n",
                   "        section != PlaybackSection.P2P &&\n"
                   "            (section != PlaybackSection.BUFFER_NETWORK || settings.usesExoPlayerEngine)\n",
                   "sem Streams P2P (modo avançado)")
    trocar_uma_vez(telas_ajustes / "EssentialPlaybackSettingsContent.kt", "if (false) SettingsToggleRow(\n                        title = stringResource(R.string.essential_p2p_streams)",
                   "                    SettingsToggleRow(\n                        title = stringResource(R.string.essential_p2p_streams),",
                   "                    if (false) SettingsToggleRow(\n                        title = stringResource(R.string.essential_p2p_streams),",
                   "sem Streams P2P (modo simples)")


    print("11) Menu sem Busca e sem Configurações; série com temporadas mais para cima")
    for rota, rotulo, icone in (("Screen.Search.route", "strNavSearch", "R.raw.sidebar_search"),
                                ("Screen.Settings.route", "strNavSettings", "R.raw.sidebar_settings")):
        bloco = ("                            add(\n"
                 "                                DrawerItem(\n"
                 f"                                    route = {rota},\n"
                 f"                                    label = {rotulo},\n"
                 f"                                    iconRes = {icone}\n"
                 "                                )\n"
                 "                            )\n")
        txt = ler(main_activity)
        if bloco in txt:
            gravar(main_activity, txt.replace(bloco, "", 1))
            print(f"  + {rotulo} removido do menu")
        else:
            print(f"  = {rotulo} (já removido)")
    trocar_uma_vez(JAVA / "ui" / "screens" / "detail" / "HeroSection.kt", 'meta.apiType.equals("series", ignoreCase = true)) 440.dp',
                   "targetValue = if (isTrailerPlaying) maxOf(540.dp, screenHeight) else 540.dp,",
                   'targetValue = if (isTrailerPlaying) maxOf(540.dp, screenHeight) else if (meta.apiType.equals("series", ignoreCase = true)) 440.dp else 540.dp,',
                   "temporadas e episódios aparecem sem rolar")


    print("12) Clicou, já toca (sem escolher a fonte) em filmes, séries e canais")
    ajustes_player = JAVA / "data" / "local" / "PlayerSettingsDataStore.kt"
    trocar_uma_vez(ajustes_player, "val streamAutoPlayMode: StreamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM,",
                   "val streamAutoPlayMode: StreamAutoPlayMode = StreamAutoPlayMode.MANUAL,",
                   "val streamAutoPlayMode: StreamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM,",
                   "reprodução automática como padrão")
    trocar_uma_vez(ajustes_player, "} ?: StreamAutoPlayMode.FIRST_STREAM,\n                streamAutoPlaySource",
                   "} ?: StreamAutoPlayMode.MANUAL,\n                streamAutoPlaySource",
                   "} ?: StreamAutoPlayMode.FIRST_STREAM,\n                streamAutoPlaySource",
                   "reprodução automática ao ler os ajustes")


    print("13) Versão da Play Store com a sua identificação")
    trocar_uma_vez(gradle, f'applicationId = "{app_id}" // Padaria: Play Store',
                   'applicationId = "com.nuvio.app"',
                   f'applicationId = "{app_id}" // Padaria: Play Store',
                   "identificação da versão Play Store")

    print("7) Sem aviso de atualização do Nuvio oficial")
    full = APP / "src" / "full" / "java" / "com" / "nuvio" / "tv"
    trocar_uma_vez(full / "core" / "build" / "AppFeaturePolicy.kt", "val inAppUpdatesEnabled: Boolean = false",
                   "val inAppUpdatesEnabled: Boolean = true",
                   "val inAppUpdatesEnabled: Boolean = false",
                   "botão de atualizar escondido")
    atualizador = full / "updater" / "UpdateViewModel.kt"
    trocar_uma_vez(atualizador, "Padaria: o app não procura atualização",
                   "    fun checkForUpdates(force: Boolean, showNoUpdateFeedback: Boolean) {\n",
                   "    fun checkForUpdates(force: Boolean, showNoUpdateFeedback: Boolean) {\n"
                   "        if (APP_PAINEL_SEM_ATUALIZADOR) return // Padaria: o app não procura atualização do Nuvio\n",
                   "busca de atualização desligada")
    trocar_uma_vez(atualizador, "APP_PAINEL_SEM_ATUALIZADOR) {\n            UpdateJobService.cancelPeriodicCheck",
                   "    private fun syncBackgroundJobs() {\n",
                   "    private fun syncBackgroundJobs() {\n"
                   "        if (APP_PAINEL_SEM_ATUALIZADOR) {\n"
                   "            UpdateJobService.cancelPeriodicCheck(context)\n"
                   "            UpdateJobService.cancelIdleInstall(context)\n"
                   "            return\n"
                   "        }\n",
                   "verificação em segundo plano desligada")
    trocar_uma_vez(atualizador, "private const val APP_PAINEL_SEM_ATUALIZADOR",
                   "\n@HiltViewModel\nclass UpdateViewModel",
                   "\nprivate const val APP_PAINEL_SEM_ATUALIZADOR = true\n\n@HiltViewModel\nclass UpdateViewModel",
                   "constante do atualizador")

    print("8) Um APK só para celular, TV Box, Android TV e Fire Stick")
    trocar_uma_vez(gradle, 'abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a"))',
                   "    defaultConfig {\n",
                   "    defaultConfig {\n"
                   '        ndk { abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a")) }\n',
                   "só processadores ARM (todos os aparelhos reais)")
    trocar_uma_vez(gradle, "isEnable = false // Padaria: um APK só",
                   "            isEnable = !buildingAppBundle\n",
                   "            isEnable = false // Padaria: um APK só\n",
                   "sem dividir por aparelho")

    print("14) Tamanho da letra (tela Conta)")
    trocar_uma_vez(main_activity, "PainelFonte.iniciar(this)",
                   "super.onCreate(savedInstanceState)\n",
                   "super.onCreate(savedInstanceState)\n"
                   "        com.nuvio.tv.core.painel.PainelFonte.iniciar(this)\n",
                   "lê o tamanho de letra escolhido")
    trocar_uma_vez(main_activity, "val painelEscalaFonte = ",
                   "                val clampedFontScaleDensity = remember(systemDensity) {\n"
                   "                    Density(\n"
                   "                        density = systemDensity.density,\n"
                   "                        fontScale = systemDensity.fontScale.coerceAtMost(MAX_SUPPORTED_FONT_SCALE)\n"
                   "                    )\n"
                   "                }\n",
                   "                val painelEscalaFonte = com.nuvio.tv.core.painel.PainelFonte.escala\n"
                   "                val clampedFontScaleDensity = remember(systemDensity, painelEscalaFonte) {\n"
                   "                    Density(\n"
                   "                        density = systemDensity.density,\n"
                   "                        fontScale = systemDensity.fontScale.coerceAtMost(MAX_SUPPORTED_FONT_SCALE) * painelEscalaFonte\n"
                   "                    )\n"
                   "                }\n",
                   "letra do app todo segue a escolha")

    print("15) Toque na tela (celular e tablet)")
    trocar_uma_vez(main_activity, "ToqueTv.instalar(window)",
                   "    override fun onResume() {\n        super.onResume()\n",
                   "    override fun onResume() {\n        super.onResume()\n"
                   "        com.nuvio.tv.core.painel.ToqueTv.instalar(window)\n",
                   "toque vira OK do controle")
    trocar_uma_vez(main_activity, "ToqueTv.semToque(isSidebarExpanded)",
                   "                    hazeState = if (modernSidebarBlurEnabled) sidebarHazeState else null,\n"
                   "                    modifier = Modifier\n",
                   "                    hazeState = if (modernSidebarBlurEnabled) sidebarHazeState else null,\n"
                   "                    modifier = Modifier\n"
                   "                        .then(com.nuvio.tv.core.painel.ToqueTv.semToque(isSidebarExpanded))\n",
                   "botão do menu fechado não atrapalha o menu aberto")
    trocar_uma_vez(main_activity, "ToqueTv.areaQueFecha",
                   "        if (showSidebar && (sidebarVisible || sidebarShowExpandedPanel)) {\n",
                   "        if (showSidebar && isSidebarExpanded && !sidebarCollapsePending) {\n"
                   "            // Toque fora do menu aberto: fecha o menu.\n"
                   "            Box(\n"
                   "                modifier = Modifier\n"
                   "                    .fillMaxSize()\n"
                   "                    .then(com.nuvio.tv.core.painel.ToqueTv.areaQueFecha {\n"
                   "                        pendingContentFocusTransfer = true\n"
                   "                        sidebarCollapsePending = true\n"
                   "                    })\n"
                   "            )\n"
                   "        }\n"
                   "        if (showSidebar && (sidebarVisible || sidebarShowExpandedPanel)) {\n",
                   "toque fora fecha o menu")
    # Diálogos do Nuvio são janelas separadas: liga o toque nelas também.
    for arq in sorted((JAVA / "ui").rglob("*.kt")):
        if "painel" in arq.parts:
            continue
        txt = ler(arq)
        if "import androidx.compose.ui.window.Dialog\n" not in txt and "import androidx.compose.ui.window.Dialog\r\n" not in txt:
            continue
        if "ToqueTv.Janela()" in txt:
            print(f"  = toque no diálogo de {arq.name} (já aplicado)")
            continue
        novo, n = inserir_toque_dialogos(txt)
        if n:
            gravar(arq, novo)
            print(f"  + toque em {n} diálogo(s) de {arq.name}")

    print("16) Sempre deitado (horizontal) no celular e no tablet")
    manifesto = APP / "src" / "main" / "AndroidManifest.xml"
    txt = ler(manifesto)
    if 'android:screenOrientation="landscape"' in txt:
        print("  = tela travada na horizontal (já aplicado)")
    else:
        n = txt.count('            android:configChanges="orientation|')
        if n == 0:
            falhar("não achei as telas no AndroidManifest.xml para travar na horizontal")
        txt = txt.replace('            android:configChanges="orientation|',
                          '            android:screenOrientation="landscape"\n'
                          '            android:configChanges="orientation|')
        gravar(manifesto, txt)
        print(f"  + tela travada na horizontal ({n} telas)")
    # Android 16 em tablet ignora a trava sem este aviso no app.
    trocar_uma_vez(manifesto, "PROPERTY_COMPAT_ALLOW_RESTRICTED_RESIZABILITY",
                   '        <activity\n            android:name=".MainActivity"\n',
                   '        <property\n'
                   '            android:name="android.window.PROPERTY_COMPAT_ALLOW_RESTRICTED_RESIZABILITY"\n'
                   '            android:value="true" />\n\n'
                   '        <activity\n            android:name=".MainActivity"\n',
                   "trava vale também em tablet com Android 16")

    print("17) Player: botões de voltar/avançar 10 s e toque duplo no celular")
    player = JAVA / "ui" / "screens" / "player" / "PlayerScreen.kt"
    trocar_uma_vez(player, "import androidx.compose.material.icons.filled.Replay10",
                   "import androidx.compose.material.icons.filled.Pause\n",
                   "import androidx.compose.material.icons.filled.Pause\n"
                   "import androidx.compose.material.icons.filled.Replay10\n"
                   "import androidx.compose.material.icons.filled.Forward10\n",
                   "ícones de voltar/avançar")
    trocar_uma_vez(player, "icon = Icons.Default.Replay10",
                   "                    val canPause = uiState.isPlaying || uiState.isExoBufferingWithPlayIntent\n",
                   "                    ControlButton(\n"
                   "                        icon = Icons.Default.Replay10,\n"
                   "                        contentDescription = \"Voltar 10 segundos\",\n"
                   "                        onClick = onSeekBackward,\n"
                   "                        upFocusRequester = progressUpTarget,\n"
                   "                        onDownKey = onHideControls,\n"
                   "                        onFocused = onResetHideTimer\n"
                   "                    )\n\n"
                   "                    val canPause = uiState.isPlaying || uiState.isExoBufferingWithPlayIntent\n",
                   "botão voltar 10 s")
    trocar_uma_vez(player, "icon = Icons.Default.Forward10",
                   "                    if (showNextEpisodeButton) {\n",
                   "                    ControlButton(\n"
                   "                        icon = Icons.Default.Forward10,\n"
                   "                        contentDescription = \"Avançar 10 segundos\",\n"
                   "                        onClick = onSeekForward,\n"
                   "                        upFocusRequester = progressUpTarget,\n"
                   "                        onDownKey = onHideControls,\n"
                   "                        onFocused = onResetHideTimer\n"
                   "                    )\n\n"
                   "                    if (showNextEpisodeButton) {\n",
                   "botão avançar 10 s")
    trocar_uma_vez(player, "com.nuvio.tv.core.painel.ToquePlayer(",
                   "        // Controls overlay\n        AnimatedVisibility(\n            visible = playerControlsVisible,\n",
                   "        // Padaria: toque no vídeo (1 toque = controles; 2 toques = voltar/avançar 10 s)\n"
                   "        com.nuvio.tv.core.painel.ToquePlayer(\n"
                   "            ativo = uiState.error == null &&\n"
                   "                !uiState.showEpisodesPanel && !uiState.showSourcesPanel &&\n"
                   "                !uiState.showChaptersPanel && !uiState.showPartyPanel &&\n"
                   "                !uiState.showAudioOverlay && !uiState.showSubtitleOverlay &&\n"
                   "                !uiState.showSubtitleStylePanel && !uiState.showSubtitleDelayOverlay &&\n"
                   "                !uiState.showMoreDialog && !postPlayRecommendationState.isVisible,\n"
                   "            onToque = {\n"
                   "                if (uiState.showPauseOverlay) {\n"
                   "                    viewModel.onEvent(PlayerEvent.OnSetPlaybackPaused(paused = false))\n"
                   "                } else {\n"
                   "                    viewModel.onEvent(PlayerEvent.OnToggleControls)\n"
                   "                }\n"
                   "            },\n"
                   "            onPular = { frente ->\n"
                   "                viewModel.onEvent(PlayerEvent.OnSeekBy(if (frente) 10_000L else -10_000L))\n"
                   "            }\n"
                   "        )\n\n"
                   "        // Controls overlay\n        AnimatedVisibility(\n            visible = playerControlsVisible,\n",
                   "toque e toque duplo no vídeo")

    print("18) Assinatura completa (v1+v2+v3): alguns tablets Xiaomi recusam o APK sem a v1")
    trocar_uma_vez(gradle, "enableV1Signing = true // Padaria",
                   "            storePassword = releaseStorePasswordValue\n        }\n",
                   "            storePassword = releaseStorePasswordValue\n"
                   "            enableV1Signing = true // Padaria: aparelhos Xiaomi\n"
                   "            enableV2Signing = true\n"
                   "            enableV3Signing = true\n"
                   "        }\n",
                   "assinatura v1, v2 e v3")

    print("19) Músicas (biblioteca do painel)")
    trocar_uma_vez(main_activity, "import androidx.compose.material.icons.filled.LibraryMusic",
                   "import androidx.compose.material.icons.filled.Tv\n",
                   "import androidx.compose.material.icons.filled.Tv\n"
                   "import androidx.compose.material.icons.filled.LibraryMusic\n",
                   "ícone Músicas")
    trocar_uma_vez(main_activity, 'add("painel_musicas")',
                   '                            add("painel_series")\n',
                   '                            add("painel_series")\n'
                   '                            add("painel_musicas")\n',
                   "Músicas como tela principal")
    trocar_uma_vez(main_activity, 'route = "painel_musicas"',
                   item_menu("painel_series", "Séries", "Tv"),
                   item_menu("painel_series", "Séries", "Tv") + item_menu("painel_musicas", "Músicas", "LibraryMusic"),
                   "item Músicas no menu")
    trocar_uma_vez(nav_host, "import com.nuvio.tv.ui.screens.painel.PainelMusicasScreen",
                   "import com.nuvio.tv.ui.screens.painel.PainelContaScreen\n",
                   "import com.nuvio.tv.ui.screens.painel.PainelContaScreen\n"
                   "import com.nuvio.tv.ui.screens.painel.PainelMusicasScreen\n",
                   "import da tela Músicas")
    trocar_uma_vez(nav_host, 'rootComposable("painel_musicas")',
                   '        rootComposable("painel_conta") {\n',
                   '        rootComposable("painel_musicas") {\n'
                   "            PainelMusicasScreen()\n"
                   "        }\n\n"
                   '        rootComposable("painel_conta") {\n',
                   "rota da tela Músicas")
    trocar_uma_vez(APP / "src" / "main" / "AndroidManifest.xml", "PainelMusicaServico",
                   "        <service\n            android:name=\".core.player.ExternalPlaybackKeepAliveService\"\n",
                   "        <service\n"
                   "            android:name=\".core.painel.PainelMusicaServico\"\n"
                   "            android:exported=\"true\"\n"
                   "            android:foregroundServiceType=\"mediaPlayback\">\n"
                   "            <intent-filter>\n"
                   "                <action android:name=\"androidx.media3.session.MediaSessionService\" />\n"
                   "            </intent-filter>\n"
                   "        </service>\n\n"
                   "        <service\n            android:name=\".core.player.ExternalPlaybackKeepAliveService\"\n",
                   "serviço que mantém a música tocando")

    print("9) Imagens da marca")
    aplicar_imagens(nome)
    print("\nPRONTO. Agora é só compilar (o GitHub Actions faz isso sozinho).")


def aplicar_imagens(nome):
    try:
        from PIL import Image, ImageDraw, ImageFont
    except ImportError:
        falhar("falta o Pillow: pip install pillow")

    marca = MEU / "marca"
    logo_p, icone_p, banner_p = marca / "logo.png", marca / "icone.png", marca / "banner.png"
    if not logo_p.exists() or not icone_p.exists():
        falhar("coloque meuapp/marca/logo.png (logo deitado, fundo transparente) e meuapp/marca/icone.png (quadrado).")

    logo = Image.open(logo_p).convert("RGBA")
    icone = Image.open(icone_p).convert("RGBA")
    banner = Image.open(banner_p).convert("RGBA") if banner_p.exists() else None

    def caber(img, w, h, fundo=(0, 0, 0, 0), margem=0.0):
        tela = Image.new("RGBA", (w, h), fundo)
        mw, mh = int(w * (1 - 2 * margem)), int(h * (1 - 2 * margem))
        c = img.copy()
        c.thumbnail((mw, mh), Image.LANCZOS)
        tela.alpha_composite(c, ((w - c.width) // 2, (h - c.height) // 2))
        return tela

    def cobrir(img, w, h):
        r = max(w / img.width, h / img.height)
        c = img.resize((max(1, int(img.width * r)), max(1, int(img.height * r))), Image.LANCZOS)
        x, y = (c.width - w) // 2, (c.height - h) // 2
        return c.crop((x, y, x + w, y + h))

    def salvar(img, destino):
        # Mantém o mesmo formato do arquivo original.
        if destino.suffix.lower() == ".webp":
            img.save(destino, "WEBP", quality=95)
        else:
            img.save(destino, "PNG")

    trocados = 0
    for pasta in (MAIN / "res").iterdir():
        if not pasta.is_dir() or not (pasta.name.startswith("drawable") or pasta.name.startswith("mipmap")):
            continue
        for arq in pasta.iterdir():
            base = arq.stem
            if arq.suffix.lower() not in (".png", ".webp"):
                continue
            try:
                w, h = Image.open(arq).size
            except Exception:
                continue
            if base.startswith("app_logo_wordmark"):
                salvar(caber(logo, w, h), arq)
            elif base == "app_logo_mark":
                salvar(caber(icone, w, h), arq)
            elif base.startswith("ic_launcher"):
                salvar(cobrir(icone, w, h), arq)
            elif base.startswith("banner"):
                if banner is not None:
                    salvar(cobrir(banner, w, h), arq)
                else:
                    salvar(caber(logo, w, h, fundo=(14, 14, 16, 255), margem=0.12), arq)
            else:
                continue
            trocados += 1
    print(f"  + {trocados} imagens trocadas (logo, ícones e banner da TV)")


if __name__ == "__main__":
    main()
