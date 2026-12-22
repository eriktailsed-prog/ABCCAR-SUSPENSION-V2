# ABCCAR Suspension V2

Projeto independente de interface para controle de suspensão a ar, com um app Android e um app complementar para Galaxy Watch / Wear OS. Não é um produto oficial da ABCCAR nem da Peugeot.

> **Em desenvolvimento.** As imagens são capturas das prévias de interface, com dados fictícios. A compilação e os testes offline não substituem a validação em dispositivos reais. Este repositório não distribui APKs assinados.

## Android

| Tela | O que faz |
| --- | --- |
| Controle | Ajustes da dianteira, traseira e rodas individuais; três posições salvas; Auto, Pulso e Tudo baixo. |
| Configurações | Conexão, iluminação, controle, diagnóstico, backup e registros. |
| Diagnóstico | Consulta do estado da conexão e dos registros, com opções de exportação e limpeza. |
| Sincronização | Fluxo guiado para encontrar e configurar o módulo compatível. |
| Memórias | Seleção de uma posição e ajuste por roda. |
| Iluminação | Escolha de cores por área, com prévia antes de salvar. |

## Galaxy Watch / Wear OS

A tela redonda prioriza **Memórias 1–3**, **Descer tudo** e o estado da conexão. O relógio usa o celular como intermediário pelo Wear OS Data Layer; não se conecta diretamente ao módulo de suspensão. Esta revisão muda a tela principal do relógio, não o tile.

## Prints das prévias

| Controle no Android | Galaxy Watch |
| :---: | :---: |
| <img src="docs/prints/android-controle.png" width="300" alt="Prévia da tela de controle do app Android"> | <img src="docs/prints/galaxy-watch.png" width="340" alt="Prévia redonda do Galaxy Watch com memórias e Descer tudo"> |

**Outras telas:** [Configurações](docs/prints/android-configuracoes.png) · [Diagnóstico](docs/prints/android-diagnostico.png) · [Sincronização](docs/prints/android-sincronizacao.png) · [Memórias](docs/prints/android-memorias.png) · [Iluminação](docs/prints/android-iluminacao.png).

Para navegar sem conectar nada, clone ou baixe o ZIP e abra no navegador as prévias de [Android](abccar-novo/preview/ABC-Car-Todas-as-Telas-Android.html) ou [Galaxy Watch](abccar-watch/preview/ABC-Car-Preview-Galaxy-Watch.html). Os controles da prévia não enviam comandos ao carro.

## Código e validação

- [`abccar-novo/`](abccar-novo): Android, recursos visuais e testes offline.
- [`abccar-watch/`](abccar-watch): interface Wear OS, recursos visuais e testes offline.
- [`docs/prints/`](docs/prints): capturas geradas a partir das prévias.
- Consulte [PROJETO.md](PROJETO.md) para rodar os testes locais. A geração e assinatura dos APKs ainda não são reproduzíveis só a partir deste repositório.

A comunicação com hardware e a experiência em aparelhos reais precisam de validação separada. Não use o aplicativo com o veículo em movimento. Mantenha pessoas e objetos afastados da suspensão durante qualquer operação real.