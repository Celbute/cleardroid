# Limitações por versão do Android

| Android | Leitura de arquivos | Exclusão | Aplicativos |
|---|---|---|---|
| 6 a 7.1 (API 23 a 25) | Armazenamento compartilhado, com permissão | Direta, após confirmação no app. No cartão SD, só por pasta escolhida | Apenas tamanho do instalador |
| 8 a 9 (API 26 a 28) | Igual | Igual | Tamanho completo com acesso aos dados de uso |
| 10 (API 29) | Igual, com `requestLegacyExternalStorage` | Igual | Igual |
| 11 a 12 (API 30 a 32) | Fotos, vídeos e áudios. Demais arquivos só por pasta ou arquivo escolhido | Mídia exige também a confirmação do sistema | Igual |
| 13 (API 33) | Igual, com permissões separadas por tipo de mídia | Igual | Igual; notificações exigem permissão |
| 14 ou superior | Igual, e o usuário pode liberar só algumas fotos e vídeos | Igual | Igual |

- O app não pede "acesso a todos os arquivos" (`MANAGE_EXTERNAL_STORAGE`), conforme RF23. Por isso, a partir do Android 11,
  documentos, APKs e compactados dependem do seletor. O sistema não permite liberar a pasta Downloads inteira.
- Só aparecem aplicativos com ícone na tela inicial (`<queries>`), sem `QUERY_ALL_PACKAGES`.
- Cache de outros aplicativos, uso de processador por aplicativo e reinício não estão disponíveis a aplicativos comuns.
- Duplicados: comparados por SHA-256. Automático e Completo começam em 10 KB e 1 KB; Econômico (ou Automático com menos de 2,5 GB de RAM) compara de 100 KB a 200 MB.
  Arquivos cuja localização física não é conhecida ficam de fora, para que um
  mesmo arquivo visto por dois caminhos nunca pareça duplicado.
- Backups (`.crypt*`, `.bak`, `.vcf` etc.), `Android/data` e `Android/obb` nunca são listados nem excluídos.

## Diagnóstico de desempenho (versão 1.3.0)

- **Processador:** `/proc/stat` só pode ser lido por aplicativos comuns até o Android 7. Depois disso o uso é informado como não suportado.
- **Bateria por aplicativo, segundo plano e inicialização:** não há API para aplicativos comuns. O ClearDroid abre a tela de bateria do Android.
- **Cache de outros aplicativos:** o tamanho exige Android 8+ e acesso aos dados de uso; a limpeza é feita pelo usuário nas configurações.
- **Frequência de uso:** o Android guarda o detalhe diário por cerca de 7 dias; depois só há a data do último uso.
- **Resíduos de aplicativos desinstalados:** `Android/data` e `Android/obb` não são acessados, e não é possível provar a origem de outras pastas.
- **Pastas vazias no Android 11+:** só dentro das pastas que o usuário incluir.

## Memória RAM (versão 1.4.0)

- **Memória por aplicativo:** não é informada a aplicativos comuns nas versões suportadas. O app diz isso e não mostra estimativas. Também por isso não há alerta de
  consumo por aplicativo. Só o consumo do próprio ClearDroid é medido.
- **Aplicativos ativos agora:** também não são informados. Há apenas "parado até você abrir", último uso (com permissão) e a isenção da economia de bateria.
- **Encerrar aplicativos:** até o Android 13, o app pede ao sistema que encerre os processos em segundo plano dos aplicativos marcados. O sistema decide e
  não confirma. A partir do Android 14, só o usuário pode encerrar, em Informações do app › Forçar parada; na volta, o app confere se o Android marcou como parado.
- **Nunca oferecidos para encerrar:** aplicativos do sistema, teclado, tela inicial, telefone, mensagens e acessibilidade.
- **Verificação periódica:** o Android pode atrasá-la para economizar bateria. O intervalo é aproximado.

## Arquivos por aplicativo (versão 1.4.0)

- `Android/data`, `Android/obb` e a área privada não são acessados. O total mostrado é só o dos arquivos acessíveis.
- No Android 11+, fotos, vídeos e áudios aparecem com a permissão de mídia. Documentos e outros tipos exigem autorizar a pasta pelo seletor do sistema.
- A associação por nome de pasta pode falhar se o aplicativo usar outro nome. No Android 14+, o sistema pode ocultar quem criou o arquivo.
- Duplicados só são conhecidos depois de uma análise completa. Arquivos encontrados depois dela ainda não foram comparados.

## Android TV (versão 1.5.0)

- **Pastas e arquivos escolhidos:** a Android TV 14 testada não tem o seletor do sistema. O app verifica isso em cada aparelho; sem o seletor, as opções somem e,
  no Android 11+, só fotos, vídeos e áudios ficam acessíveis. Documentos, APKs e compactados não.
- **Encerrar aplicativos e limpar cache:** feitos por você nas configurações da TV, com as mesmas regras do celular.
- **Bateria:** sem bateria, as informações e verificações sobre ela não aparecem.
- **Avisos:** a TV pode não mostrar notificações de aplicativos. Os resultados continuam disponíveis dentro do ClearDroid.
- **Compartilhar arquivos:** a opção não aparece na TV.
