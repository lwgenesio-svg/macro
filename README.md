# Sol's RNG Auto Fisher v5

- Captura de tela (MediaProjection) + calibração automática: o app aprende que parte da tela muda durante a pesca.
- Pesca lendo a tela: lança, reage ao minigame/resultado e detecta inventário cheio.
- Passos com WASD (arrasta o analógico) e marcadores de toque.
- Ciclo: resetar -> ir ao local -> pescar -> resetar -> vender -> resetar -> ir ao local...

## Gerar o APK
GitHub Actions: .github/workflows/build.yml gera o app-debug.apk em Actions > Artifacts.


## Ajuste v5.1
- Posição padrão do toque de pesca ajustada para o botão Fish na captura de referência em paisagem (x=41,5%, y=75,2%).
- Se já havia uma posição manual salva, ela continua sendo usada; use “Redefinir” em “Botão pescar” para aplicar a nova posição padrão.
