# Histórico de versões

## v2.0.1: HUD consertado e mais completo
- HUD e mira aparecem em qualquer jogo, não só em sessões abertas pelo Overdrive
- Tela do HUD com itens configuráveis e teste de 8 segundos
- Novos itens: RAM, consumo em watts, taxa da tela em Hz

## v2.0.0: o super app de desempenho para jogos
- Relatório de cada partida e histórico de partidas
- Mira na tela configurável
- Central de rede: teste de velocidade, detalhes do Wi-Fi e DNS mais rápido
- Teste de estabilidade (throttling) na Ferramenta GFX
- Brilho no perfil de cada jogo
- Novos atalhos no Painel: LIMPAR, MIRA, HUD, GFX, REDE

## v1.7.1: roxo e Assistente consertado na Xiaomi, Redmi e Poco
- Roxo como cor padrão (e opção Lavanda)
- Aviso e atalhos quando o Assistente está ativado mas parado (Início automático, Bateria, Acessibilidade)
- Caminho "Limpar dados › Limpar cache" da HyperOS
- Destrava sequências presas e relatório com o estado do Assistente

## v1.7.0: Modo Jogo com otimização máxima em 1 toque
- Botão Modo Jogo em destaque no Painel
- Otimização máxima automática: arquivos, cache dos apps, hibernação dos apps recentes e área de transferência
- Atalho AUTO virou LIMPAR

## v1.6.1: Painel numa tela só
- Painel sem rolagem
- Modo Jogo, temperatura e dispositivo movidos para Opções (engrenagem)
- Barra de navegação flutuante só com ícones

## v1.6.0: Overdrive (novo nome e novo visual)
- Novo nome: Overdrive
- Painel de controle com medidor de memória, ping e temperatura
- Atalhos (Auto, Hibernar, HUD, GFX, Análise) e controles rápidos (Não Perturbe, Brilho, Wi-Fi, Bateria)
- Ping do Wi-Fi e dos dados móveis com gráfico ao vivo
- Lançador de jogos com Adicionar jogo
- Ferramenta GFX com recomendações de configuração
- Controle de brilho

## v1.5.0: trabalha em segundo plano e avisa quando termina
- Tarefas em segundo plano (análise, limpeza, fotos, busca, otimização rápida)
- Progresso na notificação com botão Parar e aviso ao terminar
- Faixa de progresso dentro do app
- Alerta de temperatura durante o jogo
- Seção Notificações em Ajustes

## v1.4.0: recursos de nível CCleaner Pro
- Gerenciador de apps com ordenação por tamanho, cache, sem uso, tempo de tela e internet
- Ações em lote: desinstalar, hibernar e limpar cache
- Exceções de limpeza de cache
- Otimizador de fotos com metadados preservados
- Fotos parecidas e fotos ruins
- Limpar área de transferência e histórico de limpezas

## v1.3.0: painel no jogo, widget e limpeza mais inteligente
- Painel flutuante durante o jogo (temperatura, bateria, ping, hora)
- Widget na tela inicial com Otimizar e Modo Jogo
- Mapa do armazenamento por tipo
- Apps esquecidos (mais de 30 dias sem uso) com desinstalar
- Duplicados conferidos pelo conteúdo
- Cor de destaque personalizável

## v1.2.0: jogos no automático
- Detecção automática de jogos (liga e desliga o Modo Jogo)
- Perfil por jogo (Não Perturbe, hibernar, volume)
- Tempo jogado por jogo
- Aviso, download e instalação de atualizações pelo app
- Testar o Assistente e relatório de falhas copiável

## v1.1.0: limpeza profissional
- Análise completa (cache, temporários, miniaturas, APKs, restos, pastas vazias, lixeira, downloads antigos)
- Assistente de limpeza por acessibilidade (limpa o cache app por app, com progresso)
- Limpeza automática agendada com notificação
- Hibernar apps (forçar parada), inclusive antes de cada jogo
- Otimização rápida no Painel

## v1.0.0: primeira versão oficial
- Boas-vindas com permissões
- Bloco "Modo Jogo" no painel rápido
- Atalhos de jogos na tela inicial (abrem com o Modo Jogo)
- Tela Sobre, splash e ícone temático
- APK de lançamento (release)

## Builds de teste (antes da v1)
- **Build 3:** visual minimalista, aba Ferramentas com ping, busca de jogos, limpeza de prints, WhatsApp e duplicados
- **Build 2:** primeira versão com Painel, Modo Jogo, Jogos e Limpeza

## Como lançar uma nova versão
Mude o número em `version.txt` (por exemplo `1.1.0`), atualize `RELEASE_NOTES.md` e faça push na branch `game-turbo`. O GitHub cria a release `v1.1.0` sozinho.
