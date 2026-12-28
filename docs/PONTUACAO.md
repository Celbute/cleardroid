# Condição do dispositivo: fórmula

A pontuação vai de 0 a 100 e descreve condições medidas no momento. Não é um teste de velocidade.
Código: `domain/usecase/ScoreCalculator.kt`.

| Dimensão | Peso | 0 pontos | 100 pontos |
|---|---|---|---|
| Armazenamento | 40 | 5% livre ou menos | 25% livre ou mais |
| Memória | 25 | 10% disponível ou menos | 30% disponível ou mais; máximo 20 se o Android sinalizar memória baixa |
| Organização de arquivos | 20 | recuperável estimado de 10% do armazenamento ou mais | nada recuperável |
| Aplicativos | 15 | 10 ou mais aplicativos para revisar | nenhum |

Entre os extremos a escala é linear. Uma dimensão sem dados (por exemplo, sem permissão) não é avaliada e
seu peso é redistribuído entre as demais. "Para revisar" significa ocupar 1 GB ou mais, ou não ter uso registrado em 90 dias.

**Recuperável (estimativa)** = cópias excedentes de duplicados + instaladores APK + temporários. Arquivos grandes ou antigos não entram.

# Notas de cada arquivo

Regras fixas em `domain/usecase/RiskEngine.kt`. Elas classificam; não selecionam nem excluem.

| Situação | Segurança | Confiança |
|---|---|---|
| Item protegido (backups, dados de aplicativos) | 0 | alta |
| Cópia idêntica por SHA-256 | 85 | alta |
| Cópia idêntica com uma das cópias em pasta de aplicativo de mensagem | 55 | alta |
| Temporário com origem conhecida, parado há 7 dias ou mais | 85 | alta |
| Temporário com origem conhecida, parado há 1 a 7 dias | 70 | média |
| Temporário só pelo nome, ou sem data confiável | 45 | baixa |
| APK com 7 dias ou mais / mais recente | 75 / 60 | alta / média |
| Compactado | 50 | média |
| Mídia pessoal com 50 MB ou mais / menor | 45 / 30 | média |
| Documento | 20 | média |
| Tipo desconhecido | 10 | baixa |

- **90 a 100:** limpeza rápida (só o cache do próprio ClearDroid). **70 a 89:** confirmação. **40 a 69:** segunda confirmação, com os itens
  listados. **0 a 39:** nunca sugerido; se o usuário escolher por conta própria, também passa pela segunda confirmação.
- O atalho "Marcar os mais seguros" usa nota 80 ou mais, exclui confiança baixa e mantém a cópia mais antiga de cada grupo.
- **Impacto (0 a 100)** mede só espaço: escala logarítmica de 1 MB (0) a 4 GB (80), mais 10 com 75% de ocupação ou 20 com 90%.

# Ocupação

Atenção em 75% e crítico em 90% (configuráveis). Menos de 2 GB livres também conta como atenção, e menos de 500 MB como crítico.

# Crescimento de pastas

Compara com a análise completa mais antiga dos últimos 30 dias, com ao menos um dia de diferença. Avisa quando a pasta cresceu 100 MB ou mais
e pelo menos 20%. Pastas ausentes em uma das análises não entram na comparação.
