# Entrega 1.4.0

## Concluído

- **RAM:** cartão no início, monitor com atualização manual ou automática, gráfico (agora, 24 h, 7 e 30 dias), análise, otimização com escolha e
  confirmação, resultado separado por tipo de ação e alertas opcionais.
- **Arquivos por aplicativo:** pastas reais, navegação, miniaturas e prévia de imagem e vídeo, busca, extensão, categoria, ordenação, seleção total e exclusão confirmada.
- **Detalhes do aplicativo:** informações, arquivos acessíveis, cache e desinstalação.
- **Armazenamento:** uso por categoria, com acesso aos arquivos.
- **Histórico:** espaço liberado hoje, em 7 e 30 dias e no total; categorias por limpeza. Nomes de arquivos excluídos são apagados após 30 dias.
- **Alertas:** pouca memória, muitos arquivos grandes ou downloads antigos, nova análise recomendada. Cada um tem intervalo mínimo e pode ser desligado.
- **Desempenho:** Automático, Econômico e Completo.

## Arquivos criados

`analyzer/memory/RamMonitor.kt`, `analyzer/files/AppFiles.kt`, `data/TuningSource.kt`, `domain/usecase/RamRules.kt`, `domain/usecase/AppFolders.kt`,
`ui/ram/` (`RamActivity`, `RamOptimizeActivity`, `RamChart`), `ui/storage/StorageActivity.kt`, `ui/apps/AppDetailActivity.kt`, `ui/files/Thumbs.kt`,
`ui/common/FolderAccess.kt`, layouts `view_ram.xml` e `view_ram_history.xml`, ícones `ic_folder.xml` e `ic_search.xml`, `schemas/…/3.json`.

## Arquivos modificados

`App.kt`, `AnalyzeDevice.kt`, `AppAnalyzer.kt`, `FileScanner.kt`, `CleanController.kt`, `Database.kt` (versão 3, com migração), `Preferences.kt`, `Format.kt`, `Models.kt`,
`AppsActivity.kt`, `CleaningScreens.kt`, `DashboardActivity.kt`, `FilesActivity.kt`, `HistoryActivity.kt`, `SettingsScreens.kt`, `Notifier.kt`, `ScheduledScan.kt`,
`AndroidManifest.xml`, `activity_dashboard.xml`, `strings.xml`, `build.gradle.kts`, `RulesTest.kt`, `README.md`, `LIMITACOES_ANDROID.md`.

## Testes

- 42 testes automáticos, sem falhas (12 novos: RAM, pastas por aplicativo, navegação e modos de desempenho). As regras foram calculadas para 1 a 12 GB de RAM.
- Emuladores com Android 6 (1,6 GB) e Android 15 (2,6 GB): atualização sobre a 1.3.0, arquivos de um aplicativo, exclusão conferida no disco, encerramento
  de aplicativo, falta de memória provocada (análise e aviso) e tema escuro.
- **Não testado:** celular real, Android 7 a 14, aparelhos com 3, 4 ou 6 GB, cartão SD, WhatsApp real e os avisos de arquivos grandes e de nova análise.

## Próximas etapas

- Testar em um celular real, com WhatsApp instalado.
- Assistentes inteligentes (itens 6 e 18.11), adiados a pedido.
