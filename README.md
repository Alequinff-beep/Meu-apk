# Iara — Assistente de IA pra código

App (PWA) que vira APK Android automaticamente pelo GitHub Actions.
O código do app fica em `public/`. A cada push na branch `main`, o Actions
compila um **APK assinado** e publica em **Releases**, pronto pra baixar.

## Como funciona

- `public/` — o app em si (abre em qualquer navegador / Netlify)
- `twa-manifest.json` — configuração do app Android (nome, cores, pacote)
- `.github/workflows/build-apk.yml` — compila o APK a cada push

## Configurar uma vez (5 minutos)

### 1. Subir pro seu GitHub
Crie um repositório vazio no GitHub (ex.: `iara`) e rode:

```bash
git remote add origin https://github.com/SEU_USUARIO/iara.git
git branch -M main
git push -u origin main
```

### 2. Adicionar os 4 segredos
No repositório: **Settings → Secrets and variables → Actions → New repository secret**.
Crie estes quatro (os valores vêm da chave que o PWABuilder gerou pra você —
o arquivo `signing.keystore` e o `signing-key-info.txt`):

| Nome | O que é |
|---|---|
| `KEYSTORE_BASE64` | a sua `signing.keystore` convertida em texto (veja abaixo) |
| `KEY_ALIAS` | o "alias" da chave (está no `signing-key-info.txt`) |
| `STORE_PASSWORD` | a senha do keystore |
| `KEY_PASSWORD` | a senha da chave (normalmente igual à do keystore) |

Para gerar o `KEYSTORE_BASE64`, rode no computador onde está a `signing.keystore`:

- **Windows (PowerShell):**
  `[Convert]::ToBase64String([IO.File]::ReadAllBytes("signing.keystore")) | Set-Clipboard`
- **Mac/Linux:**
  `base64 -w0 signing.keystore` (no Mac: `base64 -i signing.keystore`)

Cole o texto gerado no segredo `KEYSTORE_BASE64`.

> Reusar a MESMA keystore do PWABuilder é importante: assim o APK novo é uma
> atualização do que já está instalado, e a verificação do `assetlinks.json`
> continua valendo (o app abre sem a barra de endereço).

### 3. Pronto
A cada push, vá na aba **Actions** pra ver a compilação, e em **Releases**
pra baixar o `iara-<número>.apk`. Dá pra rodar manualmente também: Actions →
"Compilar APK da Iara" → **Run workflow**.

## (Opcional) Deploy automático do site
Conecte este repositório no Netlify (**Add new site → Import from Git**).
O `netlify.toml` já aponta a pasta `public/`. Assim, cada push atualiza o site,
e o APK (que é um "atalho" pro site) mostra sempre a versão mais nova sem
precisar reinstalar.

## Observação honesta
A parte de compilar o APK roda no GitHub (Java + Android SDK + Bubblewrap) e
não deu pra testar antes de te entregar. Se a primeira execução do Actions
falhar, o log diz exatamente o que faltou — me manda o erro que eu ajusto.
