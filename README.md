# Orbit Launcher

Launcher leve estilo Tanix para o Hongtop P30 Pro (Android 14, 1 GB de RAM, 32 bits).

- Java nativo com Views programáticas, zero dependências de runtime.
- Sem serviço em segundo plano, sem anúncios e sem rastreio.
  Permissões: `KILL_BACKGROUND_PROCESSES`, só para o botão manual
  "Liberar memória" pedir o encerramento de apps do usuário em segundo
  plano; `WRITE_SETTINGS`, concessão especial que o usuário aprova na tela
  do Android para o slider "Brilho do sistema" escrever a configuração de
  brilho do sistema; `INTERNET`, só para consultar o `versao.json` e baixar
  o APK da atualização no repositório oficial; e
  `REQUEST_INSTALL_PACKAGES`, para instalar a atualização baixada dentro do
  Orbit. Sem `QUERY_ALL_PACKAGES`: a descoberta de telas do fabricante usa
  só intents declaradas no manifesto e pacotes visíveis ao Orbit.
- Paleta padrão preto e laranja; azul noite, roxo orbital e verde petróleo no Personalizar.
- Favoritos persistidos, grade de apps, opções por segurar OK, configurações rápidas
  com volume real.
- A seleção acompanha o controle: focar/hover numa categoria já troca o conteúdo,
  sem segundo clique; o foco é restaurado ao recriar cada tela.
- "Liberar memória" (início e painel Rápido) mede a RAM disponível antes/depois,
  limpa os caches do Orbit e pede o encerramento dos apps do usuário em segundo
  plano — sem apagar dados, sem mexer em sistema/launcher nativo e sem prometer
  limpeza total: o resultado mostrado é o medido no aparelho.
- Entradas/Projetor abrem o launcher nativo `com.hx.projectorlauncher`:
  HDMI, foco e trapézio são do sistema do projetor, sem controles fingidos.

## Atualizador (0.1.3)

O Orbit verifica, baixa e instala a própria atualização sem sair do launcher:

- **Verificar atualização** no painel Rápido e no Personalizar, mostrando a
  versão instalada real (lida do Android, nunca fixa no código).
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

Formato oficial do `versao.json`:

```json
{"version_name":"0.1.4","version_code":5,"apk_url":"https://github.com/Lu-a-png/Orbit-Launcher/releases/download/v0.1.4/OrbitLauncher.apk","notas":["item curto 1","item curto 2"]}
```

Ordem segura de publicação futura: primeiro criar a Release com o asset
`OrbitLauncher.apk` respondendo, só depois atualizar o `versao.json`
apontando para ela. O `versao.json` local deste projeto representa a
0.1.3/vc4 e só passa a valer quando publicado; a 0.1.3 entregue em ZIP é a
ponte, e o ciclo completo só se prova quando a próxima versão baixar dentro
do Orbit no aparelho.

## Brilho (0.1.2)

Duas camadas, sem fingir controle de lâmpada:

1. **Brilho do projetor** (painel Rápido e tela Projetor): procura uma tela
   exportada de imagem/brilho do fabricante entre os pacotes visíveis e abre
   essa tela; se não achar, abre o launcher nativo do Hongtop; em último
   caso, as configurações de exibição do Android. Quem ajusta é o sistema
   do projetor.
2. **Brilho do sistema** (slider no painel Rápido): lê e escreve
   `Settings.System.SCREEN_BRIGHTNESS` (0–255, com piso conservador de
   10 para não apagar a imagem), separado do "Brilho só do Orbit", que só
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

Referências de mecanismo, sem cópia de código: Lumen (irig-16/lumen, MIT)
pela reserva de brilho do sistema com trava de confirmação/reversão, e
Clean Beam (harshonedev/cleanbeam, MIT) pela descoberta da tela do
fabricante por intent/rótulo.

Versão 0.1.3 (versionCode 4), package `br.com.orbitlauncher.app`, minSdk 26,
targetSdk 34. Chave de assinatura e senhas ficam fora do repositório.
Histórico por versão em `CHANGELOG.md`.
