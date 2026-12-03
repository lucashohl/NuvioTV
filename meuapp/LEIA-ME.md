# Seu app (base Nuvio) ligado ao painel

Não precisa instalar o Android Studio. O GitHub compila o APK de graça.

## Passo 1: ligar a ponte no painel (uma vez)

1. Envie a pasta `api/nuvio` do pacote **painel_ponte_app.zip** para `/www/wwwroot/padaria.maxgestor.pro/api/nuvio`.
2. No terminal do servidor, rode:
   ```
   bash /caminho/do/ativar-app.sh
   ```
   O fim tem que mostrar `lib.php -> 403` e `banco do app -> 403`.
3. Se quiser, ajuste `api/nuvio/config.php`. Lá ficam o nome do app, o WhatsApp de suporte que vira QR na tela de ativação, e a opção de deixar entrar com usuário e senha.

## Passo 2: criar o seu projeto no GitHub

1. Crie uma conta em github.com, se ainda não tiver.
2. Abra https://github.com/NuvioMedia/NuvioTV e clique em **Fork** e depois em **Create fork**.
   O fork fica **público**. A licença do Nuvio (GPL v3) exige que o código da sua versão fique aberto, e o fork público já cumpre isso. Não apague o arquivo LICENSE.
3. No seu fork, clique em **Add file**, depois em **Upload files**, e arraste a pasta **meuapp** inteira. Clique em **Commit changes**.
4. Clique de novo em **Add file**, depois em **Create new file**.
   - No nome do arquivo, digite exatamente `.github/workflows/gerar-meu-app.yml`.
   - Cole o conteúdo do arquivo `gerar-meu-app.yml` que veio no pacote.
   - Clique em **Commit changes**.

## Passo 3: cadastrar a chave de assinatura (uma vez)

A chave veio separada, no pacote **chave_assinatura_app.zip**. **Guarde esse pacote com cuidado.** Sem essa chave você não consegue lançar atualizações por cima do app já instalado nos clientes.

No seu fork, vá em **Settings**, depois em **Secrets and variables**, depois em **Actions**, e clique em **New repository secret**. Crie três segredos, copiando o conteúdo de cada arquivo `.txt`:

| Nome do segredo | Conteúdo |
|---|---|
| `MEUAPP_KEYSTORE_BASE64` | o texto de `MEUAPP_KEYSTORE_BASE64.txt` |
| `MEUAPP_KEYSTORE_SENHA` | o texto de `MEUAPP_KEYSTORE_SENHA.txt` |
| `MEUAPP_KEY_ALIAS` | o texto de `MEUAPP_KEY_ALIAS.txt` |

## Passo 4: gerar o APK

1. No fork, abra a aba **Actions**. Se o GitHub perguntar, clique em **I understand my workflows, go ahead and enable them**.
2. Escolha **Gerar meu app** e depois clique em **Run workflow**.
3. Espere uns 20 a 40 minutos, até aparecer o ✅.
4. Abra a execução e baixe o arquivo **meu-app** em *Artifacts*. Dentro dele está o APK.

Se der ❌, abra a execução, copie o erro e me mande.

## Como o cliente usa

1. Instala o APK e abre o app. Na tela aparece o **código do aparelho**, por exemplo `3F:A1:...`.
2. Você cadastra esse código como **MAC** no painel, em **Novo MAC**, com a lista dele.
3. Em até 10 segundos o app libera sozinho e mostra filmes, séries e canais com as capas.
   - Se o MAC tiver mais de uma lista, cada lista vira um grupo de fileiras com o nome dela.
   - Se a assinatura vencer, o app volta para a tela de ativação com o aviso. Renovou no painel, liberou.
   - Se você mudar ou adicionar listas no painel, o app atualiza sozinho na próxima abertura.

## Mudar nome, logo ou versão

- **Nome, endereço do painel e identificação:** edite `meuapp/config.json`.
  - Não troque o `application_id` depois de distribuir. Ele é o RG do app; se mudar, vira outro app.
- **Imagens:** troque em `meuapp/marca/`:
  - `logo.png`: logo deitado, com fundo transparente.
  - `icone.png`: quadrado, com 512 px ou mais.
  - `banner.png`: tela de TV, na proporção 16:9.
- **Atualização para os clientes:** aumente `versao_codigo` (1, depois 2, 3…) e `versao_nome`, e rode o **Gerar meu app** de novo.
