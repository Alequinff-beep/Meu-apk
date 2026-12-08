# Iara — Assistente de IA pra código

App Android **nativo** compilado direto no GitHub Actions — igual ao Game Turbo.
Não precisa de Netlify nem de site: o app vai **dentro do APK**.

## Como funciona

- `public/` — o app em si (HTML/CSS/JS). Também abre em qualquer navegador.
- `iara-android/` — projeto Android (Kotlin) que embute a pasta `public/`
  e abre em tela cheia.
- `.github/workflows/build-apk.yml` — compila o APK a cada push na `main`
  e publica em **Releases** com a tag `iara-vX.Y.Z`.

## Baixar

Aba **Releases** → **Iara vX.Y.Z** → `Iara-vX.Y.Z.apk`.
Ou: aba **Actions** → "Compilar APK da Iara" → artefato `Iara-apk`.

Todo APK é assinado com a mesma chave (guardada no cache do Actions),
então as versões novas instalam por cima e você não perde suas conversas.
O próprio app avisa quando sai versão nova.

## Lançar uma versão nova

1. Mexa no app em `public/`.
2. Suba o número em `iara-android/version.txt` (ex.: `2.2.0`).
3. Atualize `iara-android/RELEASE_NOTES.md`.
4. Faça o push — o APK sai sozinho.

> Se a chave do cache sumir (o GitHub apaga caches sem uso há 7 dias), o
> próximo APK não instala por cima: desinstale o antigo antes. Para evitar,
> dá pra fixar a chave num secret, como no Game Turbo.
