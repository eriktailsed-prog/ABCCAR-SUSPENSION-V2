# Estrutura e testes

Os módulos Android e Wear OS são mantidos em diretórios separados. O código e os recursos das interfaces ficam no Git; APKs, chaves de assinatura, credenciais, dependências locais e arquivos de compilação não devem ser versionados.

## Testes offline

Com um JDK disponível, rode na raiz do repositório em PowerShell:

```powershell
$out = Join-Path ([IO.Path]::GetTempPath()) ("abccar-tests-" + [guid]::NewGuid())
New-Item -ItemType Directory -Path $out | Out-Null
javac -encoding UTF-8 -d $out -sourcepath "abccar-novo/src;abccar-watch/src" `
  abccar-novo/test/ProtocolTest.java `
  abccar-novo/test/RedesignOfflineTest.java `
  abccar-novo/test/OnDemandRelayOfflineTest.java `
  abccar-watch/test/WatchScreenOfflineTest.java
if ($LASTEXITCODE) { throw "Falha de compilação dos testes" }
foreach ($test in "ProtocolTest", "RedesignOfflineTest", "OnDemandRelayOfflineTest", "WatchScreenOfflineTest") {
  java -cp $out $test
  if ($LASTEXITCODE) { throw "Falha em $test" }
}
```

Os testes não conectam relógio, celular ou veículo. O relógio usa uma sessão sob demanda com lease renovado apenas enquanto o app ou o tile está visível; Android e Wear OS devem ser atualizados juntos porque o protocolo de sessão é novo. Para build nativo é necessário o Android SDK e as dependências Wear OS correspondentes; a configuração de build e assinatura ainda precisa ser empacotada separadamente.