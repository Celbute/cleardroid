# Entrega 1.5.0

## Concluído

- **Android TV:** o mesmo APK abre no celular e na TV, com imagem própria no menu de aplicativos.
- **Controle remoto:** contorno no item em foco, inclusive em diálogos e listas; caixas de seleção, busca, menu e gráfico alcançados pelas setas.
- **Telas da TV:** início em duas colunas, listas com painel lateral e margem para TVs que cortam as bordas.
- **Limites da TV:** opções que o aparelho não oferece somem, com explicação. Sem bateria, nada sobre ela é mostrado.

## Arquivos criados

`ui/common/Tv.kt`, `res/layout-television/`, `res/values-television/`, `tv_banner.png`, `focus_ring.xml`, `focus_ring_list.xml`, `res/values/dimens.xml`.

## Testes

- 42 testes automáticos, sem falhas. Nenhum é específico da TV.
- Emulador Android TV 14, só com o controle remoto: abertura pelo menu, permissão, análise, exclusão conferida no disco, busca, menu, aplicativos, RAM,
  histórico, armazenamento, configurações e os dois temas.
- Emuladores de celular Android 6 e 15: atualização sobre a 1.4.0 com dados mantidos e telas de início e arquivos.
- **Não testado:** TV real, outras versões da Android TV, pendrive ou cartão na TV e avisos na TV.

## Próximas etapas

- Testar em uma TV real.
- Assistentes inteligentes, adiados a pedido.
