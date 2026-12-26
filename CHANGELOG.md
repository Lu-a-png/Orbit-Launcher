# Changelog — Orbit Launcher

## 0.1.3

- Atualizador interno: verificar atualização no Rápido e no Personalizar,
  verificação automática leve no máximo uma vez por dia, card compacto de
  nova versão na tela inicial e popup com novidades.
- Download dentro do app com progresso, cancelar, concessão de instalar
  pedida antes de baixar e validação do APK (pacote e versão) antes do
  instalador do Android.
- Novas permissões: `INTERNET` só para consultar/baixar a atualização do
  repositório oficial e `REQUEST_INSTALL_PACKAGES` para instalar a versão
  baixada. Sem token, sem rastreio e sem serviço em segundo plano.
- A 0.1.3 entregue em ZIP é a ponte: o ciclo completo só se prova quando a
  próxima versão for publicada e baixar dentro do Orbit.

## 0.1.2

- Brilho do projetor: procura a tela de imagem/brilho do fabricante e abre;
  sem ela, abre o launcher nativo do Hongtop.
- Brilho do sistema em slider separado, com concessão especial, piso de
  segurança, trava de primeira vez com confirmação/reversão e restaurar
  brilho original. Slider antigo renomeado para "Brilho só do Orbit".

## 0.1.1

- Categoria acompanha o foco do controle: focar/hover troca o conteúdo sem
  segundo clique, com foco restaurado ao recriar cada tela.
- Liberar memória no início e no Rápido, medindo RAM antes/depois e pedindo
  encerramento de apps do usuário em segundo plano, sem prometer limpeza
  total.

## 0.1.0

- Primeira versão: launcher estilo Tanix horizontal, favoritos, todos os
  apps com opções ao segurar OK, Entradas/Projetor abrindo o launcher nativo,
  Wi-Fi/Bluetooth/Arquivos/Ajustes reais, Rápido com volume e brilho da
  janela e Personalizar com quatro paletas.
