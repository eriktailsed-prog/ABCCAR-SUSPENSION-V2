# ABC Car+ (`br.eriktails.abccar`)

Aplicativo Android alternativo para controlar o módulo **ABC Car** por BLE GATT. Foi criado a partir da análise estática do APK oficial (`com.abccar.remotecontrol` 1.1.1), sem acesso ao fabricante, com foco em:

- instalar **lado a lado** com o app oficial (pacote e assinatura próprios);
- manter compatibilidade com o mesmo fluxo BLE e os mesmos comandos já presentes no APK original;
- corrigir fragilidades do cliente original sem inventar comandos novos;
- reduzir permissões e dependências (sem Firebase/Ads/Internet, sem câmera, sem armazenamento externo).

## O que o app faz

- **Sincronização/onboarding** (`DiscoverActivity`): escaneia BLE, conecta ao módulo, executa o handshake de sincronização e consulta os recursos instalados (iluminação/sensor/controle antigo), com etapa de calibração quando o módulo não informa recursos.
- **Controle principal** (`MainActivity`): comandos direcionais dianteiros/traseiros, memórias 1–3, ajuste automático, modo pulso, descida total e reset de válvulas ao soltar direcionais.
- **Memórias** (`MemorySettingsActivity`): edição das quatro alturas por memória, teste e gravação.
- **Iluminação** (`ColorsActivity` / `SelectColorActivity`): seleção de cor para luz de fundo e comandos especiais.
- **Configurações** (`SettingsActivity`): tempo de luz de fundo, tipo de layout, vibração, manter tela ligada, sincronizar novo controle e desconectar.
- **Reconexão**: estado de conexão explícito, timeouts com limpeza de GATT, fila serializada de escritas e reconexão manual/automática ao retomar a tela principal.

## Decisões técnicas

- Java puro com APIs do Android (`minSdk 24`, `targetSdk 36`, `compileSdk 36`), sem AndroidX nem bibliotecas de terceiros.
- Pacote próprio `br.eriktails.abccar`; nenhum provider, receiver ou activity exportada além do launcher.
- Permissões: `BLUETOOTH_SCAN` (com `neverForLocation`), `BLUETOOTH_CONNECT`; em Android ≤ 11, permissões legadas de Bluetooth e localização (`maxSdkVersion=30`). Sem `INTERNET`, `READ_PHONE_STATE`, `CAMERA` ou armazenamento.
- Estado local em `SharedPreferences` privado (`abccar_prefs`); nenhum dado é enviado para a rede.
- Camada de protocolo isolada em `core/Protocol.java`, `core/Command.java`, `core/ColorLight.java`, `core/Status.java`; transporte BLE/serialização em `ble/BleManager.java`; handshake em `ble/OnboardingSession.java`.

## Build

Requer JDK, plataforma Android 36 (`android.jar`) e build-tools 36 (`aapt2`, `d8`, `zipalign`, `apksigner`). O script usa por padrão:

- JDK: `F:\Projetos\REA\tools\jdk-25.0.5.1`
- `android.jar`: `C:\Program Files (x86)\Android\android-sdk\platforms\android-36\android.jar`
- build-tools: `F:\Projetos\REA\.android-sdk\build-tools\36.0.0`

Overrides opcionais: `ABC_JAVA_HOME`, `ABC_ANDROID_JAR`, `ABC_BUILD_TOOLS`.

```powershell
powershell -ExecutionPolicy Bypass -File F:\Projetos\REA\abccar-novo\tools\build.ps1 -Test
```

Saída: `dist\ABCCarPlus-1.0.0.apk` (assinado com chave de desenvolvimento local em `keystore\abccar-dev.jks`, senha `abccar-dev` — não usar para publicação).

Testes JVM do protocolo (sem Android/carro):

```powershell
powershell -ExecutionPolicy Bypass -File F:\Projetos\REA\abccar-novo\tools\build.ps1 -Test -NoBuild
```

## Instalação lado a lado com o oficial

- O pacote é `br.eriktails.abccar`, portanto pode coexistir com `com.abccar.remotecontrol`.
- Não conecte as duas versões ao módulo ao mesmo tempo: encerre/desconecte uma antes de usar a outra.
- O novo app não lê as preferências privadas do oficial; na primeira execução, sincronize o módulo uma vez pela tela de descoberta.

## Limites conhecidos

- O comportamento foi derivado estaticamente do APK original; não houve testes ativos no veículo.
- Não há comandos novos além dos já suportados pelo APK oficial.
- a lista de comandos/codificação interna permanece isolada em `core/` e não é documentada aqui.
- Possíveis diferenças de firmware do módulo só podem ser confirmadas com documentação do fabricante ou teste autorizado com o carro parado.

## Diagnóstico de falhas de conexão

- **Logcat:** todos os eventos BLE/GATT/sincronização são gravados com a tag `AbcCarPlus` (`adb logcat -s AbcCarPlus`).
- **Arquivo local:** `files/diagnostics.log` (limitado a ~128 KB), sem payloads completos nem segredos.
- **No app:** `Configurações → Diagnóstico → Abrir logs` abre uma tela com o log em tempo real (atualiza a cada 1 s, com **Pausar/Retomar**, **Atualizar agora**, **Copiar log**, **Compartilhar** e **Limpar registro**). A tela de erro da sincronização também tem o botão **Ver diagnóstico**.
- O handshake agora consome notificações bufereadas recebidas entre o descriptor write e o início da sessão (evita perder o aceite inicial) e há timeout para descoberta de serviços/CCCD.

## Status do build (19/12/2026 — 1.0.3)

- Testes JVM: `PROTOCOL_TESTS_OK`.
- APK assinado: `dist\ABCCarPlus-1.0.3.apk` (90.585 bytes).
- SHA-256: `71E411D41234A8BC78126CBAA975B2B1C57BCDF6B656429E5C57FD185669A2B3`.
- Assinatura: APK Signature Scheme v2 e v3 verificados.
- Manifesto verificado: pacote `br.eriktails.abccar`, somente `SplashActivity` exportada (`MAIN`/`LAUNCHER`), demais activities `exported=false`; sem permissões de rede, câmera, telefonia ou armazenamento.
- 1.0.3 instalada no S23 (`versionCode 4`):
  - log em tela própria (tempo real, pausa, cópia, compartilhamento e limpeza);
  - resumo no topo do log (aparelho, Android, versão, Bluetooth, permissões, estado BLE, endereço salvo);
  - promoção automática para READY se a primeira notificação chegar durante `DISCOVERING`;
  - descoberta/CCCD com timeout e log de UUIDs dos serviços;
  - solicitação padrão de ativação do Bluetooth na tela principal e na descoberta;
  - log rotativo local (mantém metade recente ao passar de 128 KB) e captura de exceções não tratadas;
  - botão “Ver logs de conexão” na tela principal.
