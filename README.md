# Sol's RNG Auto Fisher v5.3 — minigame experimental

Esta versão adiciona uma tentativa de automação visual do minigame de pesca.

## O que mudou
- A captura interna passou de 64x36 para 192x108 para melhorar a leitura das faixas finas.
- O detector procura a faixa móvel no trilho superior por contraste/saturação, sem depender exclusivamente da cor azul.
- O detector procura o marcador vermelho no trilho inferior.
- O app envia um toque curto quando o marcador entra na faixa-alvo, com intervalo mínimo para evitar toques contínuos.
- O bloqueio anti-cancelamento Fish/Exit da v5.2 foi mantido.

## Como testar
1. Instale a versão compilada pelo workflow Android (ou abra o projeto no Android Studio).
2. No Moto G35 5G, ative a acessibilidade e a captura de tela.
3. Abra o jogo em paisagem, na tela de pesca.
4. Faça a calibração novamente: a grade mudou de resolução nesta versão.
5. Inicie o Auto Fish e observe o status. Durante o minigame deve aparecer `MINIGAME: acompanhando faixa móvel` e, quando houver alinhamento, `MINIGAME: faixa alinhada • toque automático`.

## Limitações importantes
- Esta é uma implementação experimental baseada na posição relativa dos trilhos observada nas capturas enviadas (faixa superior perto de 64,5% da altura e marcador inferior perto de 71,2%).
- A detecção depende do layout/escala do jogo. Se o Roblox mover os trilhos, o detector poderá não encontrá-los.
- O vídeo enviado não contém uma sequência completa de vários movimentos distintos da faixa; portanto, a lógica ainda precisa ser validada no aparelho real.
- O projeto-fonte não é um APK instalado. A compilação requer Android Studio/Android SDK ou o workflow GitHub Actions incluído.
