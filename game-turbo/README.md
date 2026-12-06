# ⚡ Game Turbo

App Android (Kotlin, sem bibliotecas externas) para deixar o celular pronto pra jogar.

## O que ele faz

- **Painel**: RAM, armazenamento, bateria e temperatura em tempo real, com aviso quando o celular está esquentando (a maior causa de travadas em jogo).
- **Modo Jogo**: liga o Não Perturbe pra nenhuma notificação atrapalhar a partida. Desliga com um toque e volta como estava.
- **Jogos**: lista os jogos instalados. Tocar abre o jogo já com o Modo Jogo ligado. Segurar marca/desmarca um app como jogo.
- **Limpeza**: abre a limpeza do próprio Android (cache e temporários) e encontra fotos, vídeos e áudios acima de 50 MB pra você escolher o que apagar.

O app não "limpa a RAM" fechando outros apps, porque no Android isso não acelera nada (eles reabrem e gastam mais bateria).

## Como baixar

A cada push na branch `game-turbo`, o GitHub Actions compila o APK e publica em **Releases** (`Game Turbo (build N)`). Basta baixar o `.apk` pelo celular e instalar (Android 11 ou mais novo).
