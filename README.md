<p align="center">
  <img src="app/src/main/res/drawable-nodpi/orbit_logo.png" alt="Orbit Launcher" width="320">
</p>

<h1 align="center">Orbit Launcher</h1>

<p align="center">
  Launcher leve estilo Tanix para o projetor <strong>Hongtop P30 Pro</strong>
  (Android 14, 1 GB de RAM, 32 bits), feito para controle remoto.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/vers%C3%A3o-0.1.3-orange" alt="Versão 0.1.3">
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-green" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Java-17-red" alt="Java 17">
  <img src="https://img.shields.io/badge/depend%C3%AAncias-zero-blue" alt="Zero dependências">
  <img src="https://img.shields.io/badge/licen%C3%A7a-GPL--3.0-lightgrey" alt="Licença GPL-3.0">
</p>

Sem serviço em segundo plano, sem anúncios e sem rastreio. O Orbit existe
para o projetor abrir rápido, navegar só com o controle e não pesar numa
máquina de 1 GB de RAM.

## O que ele faz

- **Início com favoritos** persistidos e grade de todos os apps, com opções
  ao segurar OK.
- **A seleção acompanha o controle**: focar numa categoria já troca o
  conteúdo, sem segundo clique, e o foco é restaurado ao recriar cada tela.
- **Entradas/Projetor** abrem o launcher nativo do Hongtop
  (`com.hx.projectorlauncher`): HDMI, foco e trapézio são do sistema do
  projetor, sem controles fingidos.
- **Rápido**: volume real, Wi-Fi, Bluetooth, Arquivos e Ajustes de verdade,
  sem atalho decorativo.
- **Liberar memória** (início e Rápido): mede a RAM disponível antes/depois,
  limpa os caches do Orbit e pede o encerramento dos apps do usuário em
  segundo plano — sem apagar dados, sem mexer em sistema/launcher nativo e
  sem prometer limpeza total: o resultado mostrado é o medido no aparelho.
- **Personalizar**: paleta padrão preto e laranja, mais azul noite, roxo
  orbital e verde petróleo.
- **Atualizador interno**: verifica, baixa e instala a própria atualização
  sem sair do launcher (detalhes abaixo).

## Brilho, em duas camadas

Sem fingir controle de lâmpada:

1. **Brilho do projetor** (Rápido e tela Projetor): procura uma tela
   exportada de imagem/brilho do fabricante entre os pacotes visíveis e abre
   essa tela; se não achar, abre o launcher nativo do Hongtop; em último
   caso, as configurações de exibição do Android. Quem ajusta é o sistema do
   projetor.
2. **Brilho do sistema** (slider no Rápido): lê e escreve
   `Settings.System.SCREEN_BRIGHTNESS` (0–255, com piso conservador de 10
   para não apagar a imagem), separado do "Brilho só do Orbit", que só
   escurece a própria janela. Sem a concessão "modificar configurações do
   sistema" o slider fica bloqueado e explicado, com botão para conceder.
   Na primeira escrita, o Orbit salva o valor/modo originais, aplica e pede
   confirmação visual em 10 segundos; sem confirmação, reverte sozinho.
   Depois de confirmado, o slider escreve ao ajustar e relê o valor que o
   sistema aceitou. "Restaurar brilho original" volta ao baseline salvo, e
   restaurar padrões no Personalizar preserva esse baseline e também a
   atualização dispensada.

Limite honesto: brilho do sistema pode não chegar à lâmpada neste firmware.
O teste real é mudar o slider, abrir um app de streaming e ver se o nível
acompanha fora do Orbit. Controle real de backlight/lâmpada dependeria de
provar acesso ao serviço de imagem do fabricante (Allwinner `ITvServer`),
o que ainda não foi feito no Hongtop.

## Atualizador

- **Verificar atualização** no Rápido e no Personalizar, mostrando a versão
  instalada real (lida do Android, nunca fixa no código).
- Verificação automática leve ao abrir, no máximo uma vez por dia, fora da
  thread principal e sem roubar o foco. Versão igual ou menor que a
  instalada nunca é oferecida.
- Nova versão aparece num **card compacto** na tela inicial, com "Atualizar
  agora" e "Depois" (dispensar vale só para aquela versão). Ao tocar em
  atualizar, um popup mostra "você está na X → nova Y" e as novidades.
- A concessão "instalar aplicativos desconhecidos" é pedida **antes** de
  baixar. O download acontece dentro do app, com progresso, cancelar,
  checagem de espaço e limpeza de parcial. Antes do instalador, o APK é
  conferido: pacote `br.com.orbitlauncher.app` e `versionCode` igual ao
  anunciado e maior que o instalado. Se falhar, o arquivo é apagado e o erro
  é mostrado, sem abrir o instalador.
- Só HTTPS do próprio repositório é aceito, sem token. Erro de rede ou
  arquivo ainda não publicado nunca vira "atualizado" falso.

Fonte lida pelo app:
`https://raw.githubusercontent.com/Lu-a-png/Orbit-Launcher/main/versao.json`

Formato do `versao.json`:

```json
{"version_name":"0.1.4","version_code":5,"apk_url":"https://github.com/Lu-a-png/Orbit-Launcher/releases/download/v0.1.4/OrbitLauncher.apk","notas":["item curto 1","item curto 2"]}
```

Ordem segura de publicação: primeiro criar a Release com o asset
`OrbitLauncher.apk` respondendo, só depois atualizar o `versao.json`
apontando para ela. A 0.1.3 é a ponte: o ciclo completo só se prova quando
a próxima versão for publicada e baixar dentro do Orbit no aparelho.

## Motores

| Peça | Motor |
| --- | --- |
| Linguagem | Java 17, sem Kotlin |
| Interface | Views programáticas do Android, sem XML de layout e sem biblioteca de UI |
| Dependências de runtime | **Zero** — só o Android |
| Testes | JUnit 4 (19 testes da lógica pura em `OrbitLogic`) |
| Build | Gradle + Android Gradle Plugin, `minSdk 26`, `targetSdk 34` |
| Compilação e publicação | GitHub Actions: prova manual sem publicar; tag `vX.Y.Z` publica a Release e atualiza o `versao.json` |
| Assinatura | Chave definitiva fora do repositório, injetada por segredos no CI; debug e release usam a mesma chave, nunca uma efêmera |

A lógica que dá para testar sem aparelho (versões, brilho, memória) mora em
`OrbitLogic.java`, separada da tela. A descoberta de telas do fabricante usa
só intents declaradas no manifesto e pacotes visíveis ao Orbit — sem
`QUERY_ALL_PACKAGES`.

## Permissões

Só quatro, cada uma com um motivo:

| Permissão | Para quê |
| --- | --- |
| `KILL_BACKGROUND_PROCESSES` | Botão manual "Liberar memória" pedir o encerramento de apps do usuário em segundo plano |
| `WRITE_SETTINGS` | Slider "Brilho do sistema" escrever a configuração de brilho (concessão especial aprovada pelo usuário na tela do Android) |
| `INTERNET` | Consultar o `versao.json` e baixar o APK da atualização no repositório oficial |
| `REQUEST_INSTALL_PACKAGES` | Instalar a atualização baixada dentro do Orbit |

## Estrutura

```
app/src/main/java/br/com/orbitlauncher/app/
  MainActivity.java        telas, foco do controle, Rápido, Personalizar
  OrbitLogic.java          lógica pura testável (versão, brilho, memória)
  UpdateFileProvider.java  entrega o APK baixado ao instalador
app/src/test/              testes JUnit da lógica
changelog/                 histórico, um arquivo por versão
tools/build-manual.sh      compilação manual (aapt2 + javac + d8)
versao.json                versão anunciada ao atualizador do app
```

## Compilar

Pelo GitHub Actions (caminho oficial): execução manual do workflow
"Compilar e publicar" compila, testa e assina sem publicar; uma tag
`vX.Y.Z` igual ao `versionName` publica a Release com `OrbitLauncher.apk`
e atualiza o `versao.json` em seguida.

Localmente, com JDK 21 e Android SDK instalados:

```bash
./gradlew clean testDebugUnitTest assembleDebug   # testes + debug descartado
./gradlew assembleRelease                         # release assinado
```

A assinatura lê as variáveis `ORBIT_KEYSTORE_FILE`,
`ORBIT_KEYSTORE_PASSWORD`, `ORBIT_KEY_ALIAS` e `ORBIT_KEY_PASSWORD` (no CI,
vindas dos segredos do repositório) ou um `signing.properties` fora do
projeto. Sem nenhum dos dois, a compilação para com erro claro — nunca
assina com chave efêmera em silêncio.

## Versões

Histórico completo em [CHANGELOG.md](CHANGELOG.md), um arquivo por versão
na pasta [`changelog/`](changelog/).

- [0.1.3](changelog/0.1.3.md) — atualizador interno
- [0.1.2](changelog/0.1.2.md) — brilho do projetor e do sistema
- [0.1.1](changelog/0.1.1.md) — foco acompanha a categoria, Liberar memória
- [0.1.0](changelog/0.1.0.md) — primeira versão

Versão atual: **0.1.3** (`versionCode 4`), pacote
`br.com.orbitlauncher.app`.

## Referências de mecanismo

Sem cópia de código: Lumen (irig-16/lumen, MIT) pela reserva de brilho do
sistema com trava de confirmação/reversão, e Clean Beam
(harshonedev/cleanbeam, MIT) pela descoberta da tela do fabricante por
intent/rótulo.

## Licença

[GPL-3.0](LICENSE).
