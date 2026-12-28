# Entrega 1.6.0

## Concluído

- **Menu flutuante com cinco abas:** Início, Limpar, Arquivos, Aparelho e Mais, com efeito de vidro nos temas claro e escuro.
- **Na TV:** o mesmo menu fica no topo, ao alcance das setas. Voltar leva à aba Início e ao menu.
- **Dicas:** depois de uma melhoria, uma linha mostra o que mudou e como evitar que o problema volte. Aparece no resultado da limpeza, na limpeza
  rápida e na otimização de memória. Pode ser dispensada, e todas podem ser desligadas em Configurações.

## Mudanças internas

- "Limpar" e "Armazenamento" deixaram de ser telas separadas e viraram abas.
- Banco na versão 4: cada limpeza guarda de onde veio a maior parte do espaço liberado. Limpezas antigas não têm essa informação nem dica.

## Testes

- 45 testes automáticos, sem falhas; 3 são das dicas.
- Android 15: abas, dois temas, letra grande, tela deitada, exclusão conferida no disco, dica e dispensa.
- Android 6: atualização sobre a 1.5.0 com histórico mantido, e abas sem desfoque.
- Android TV 14, com o controle: abas, foco, botão voltar, dica e dispensa.
- **Não testado:** aparelhos reais e a dica de memória na tela, que só aparece com ganho de 50 MB ou mais (a regra tem teste automático).

## Próximas etapas

- Testar em celular e TV reais.
- Assistentes inteligentes, adiados a pedido.
