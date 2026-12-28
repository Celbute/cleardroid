# ClearDroid

O ClearDroid mostra o que ocupa espaço no seu celular ou na sua TV e ajuda a liberar o que não faz falta. Ele analisa, explica e sugere;
quem decide é você. Nenhum arquivo seu é excluído sem a sua autorização.

Funciona sem internet, sem conta, sem anúncios e sem root, no Android 6.0 ou superior.

**[Ver o vídeo de demonstração](docs/video/cleardroid.mp4)**

## O que ele faz

- **Análise do aparelho:** armazenamento, memória, arquivos e aplicativos, com uma nota de 0 a 100 e recomendações explicadas.
- **Limpeza inteligente:** encontra cópias idênticas, instaladores e temporários. Cada item vem com o motivo e uma nota de segurança, e nada vem marcado.
- **Arquivos por categoria:** listas de duplicados, grandes, antigos e downloads, com miniaturas e busca.
- **Memória RAM:** uso atual, histórico de 30 dias e aviso opcional de pouca memória. Nenhum aplicativo é encerrado sozinho.
- **Aplicativos:** tamanho, cache e último uso de cada um.
- **Dicas:** depois de uma limpeza, o que melhorou e como evitar que o problema volte.
- **Análise agendada:** diária, semanal ou mensal. Avisa, mas nunca exclui.
- **Celular e Android TV:** o mesmo APK, com navegação por controle remoto e temas claro e escuro.

## O que ele não faz

- Não promete deixar o aparelho mais rápido nem mostra ganhos que não mediu.
- Não envia dados: o aplicativo nem pede permissão de internet.
- Não acessa pastas privadas de outros aplicativos. O cache deles é limpo por você, nas telas do Android.

O Android limita o que qualquer aplicativo pode ver, e isso muda conforme a versão. Veja as [limitações por versão](docs/LIMITACOES_ANDROID.md).

# Para desenvolvedores

Kotlin, Views com XML e MVVM.

## Compilar

Requer JDK 17 e Android SDK 35 (caminho em `local.properties`).

```bash
./gradlew testDebugUnitTest assembleRelease
```

O APK sai em `app/build/outputs/apk/release/app-release.apk`.

**Assinatura:** `keystore/` e `keystore.properties` ficam fora do Git. Guarde uma cópia: sem essa chave não é possível atualizar um
ClearDroid já instalado. Sem esses arquivos, a compilação usa a chave de depuração.

## Organização (`app/src/main/java/br/com/cleardroid`)

- `analyzer/`: leitura do aparelho, arquivos e aplicativos. Não depende de `cleaner/`.
- `domain/`: modelos e regras puras (causas, recomendações, pontuação, proteção).
- `cleaner/`: exclusão do que foi selecionado, com verificação de cada item.
- `compatibility/` e `permissions/`: diferenças entre versões e permissões.
- `data/`: histórico (Room) e preferências (DataStore).
- `work/`: análise agendada, verificação de memória e notificações.
- `ui/`: telas.

## Abas

`DashboardActivity` mostra cinco abas: Início, Limpar, Arquivos, Aparelho e Mais. O menu flutuante é `ui/common/TabBar.kt`; o desfoque existe só no
Android 12+, fora de TVs e de aparelhos com pouca memória. Na TV, o menu fica no topo. As outras telas abrem por cima; para voltar a uma aba, use
`DashboardActivity.at(context, Tab.X)`.

## Dicas

`domain/usecase/Tips.kt` define as dicas mostradas depois de uma melhoria: o ganho medido e como evitar que o problema volte. Sem ganho, não há dica.
`BaseActivity.tip()` as exibe, respeitando as dispensadas e a opção em Configurações.

## Modos de limpeza

- **Rápida:** só o cache e os temporários do próprio ClearDroid.
- **Inteligente:** analisa e lista cópias idênticas, instaladores, temporários e compactados antigos, com motivo e notas. Nada vem marcado;
  há um atalho para marcar os mais seguros. Exige autorização, e itens delicados pedem uma segunda.
- **Escolher o que limpar:** duplicados, arquivos grandes, antigos, downloads, instaladores e pastas vazias.

A análise agendada apenas avisa que há sugestões; nunca exclui arquivos do usuário.

## Arquivos por aplicativo

`AppScope` (em `domain/usecase/AppFolders.kt`) define quais pastas são de um aplicativo: `Android/media/<pacote>` e pastas com o nome dele na raiz
ou em Pictures, Movies, Music, Download, DCIM e Documents. Nomes genéricos, como "Camera", não contam. No Android 10+, soma os arquivos que o
sistema registra como criados pelo aplicativo. `AppFiles.refresh` relê só essas pastas, e `FolderTree` monta a navegação com o que existe.

## Memória RAM

`RamMonitor` lê os números do Android e `RamRules` decide o que dizer. Não há serviço permanente: as medições vêm do uso do app e, se o usuário
ativar, de uma verificação periódica. O histórico (`ram_samples`) guarda 30 dias.

## Android TV

O mesmo APK serve para celular e TV. Os layouts próprios ficam em `res/layout-television/`, e `ui/common/Tv.kt` reúne o contorno de foco, a navegação pelas
setas e a verificação das telas que a TV não oferece. Diálogos devem ser abertos com `present()` e páginas remontadas com `redraw()`, para não perder o foco.

Veja também [pontuação](docs/PONTUACAO.md), [limitações por versão](docs/LIMITACOES_ANDROID.md) e [entrega 1.6.0](docs/ENTREGA_1.6.0.md).
