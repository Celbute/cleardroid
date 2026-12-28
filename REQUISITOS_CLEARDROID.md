# ClearDroid — Requisitos e Especificação Funcional

> **Objetivo:** desenvolver um aplicativo Android que ajude a recuperar e melhorar o desempenho de celulares lentos sem exigir formatação, restauração de fábrica ou perda dos dados pessoais do usuário.

- **Nome:** ClearDroid
- **Plataforma:** Android
- **Idioma inicial:** Português (Brasil)
- **Funcionamento:** prioritariamente offline
- **Root:** não obrigatório e não recomendado
- **Princípio central:** nenhuma exclusão ou ação potencialmente destrutiva sem informação clara e consentimento explícito do usuário.

---

## 1. Visão do produto

O ClearDroid é um aplicativo de diagnóstico, manutenção e otimização assistida para dispositivos Android. Seu propósito é identificar fatores que podem causar lentidão, explicar os problemas em linguagem simples e orientar ou executar ações seguras para melhorar a experiência de uso.

O aplicativo não deve se limitar a apagar arquivos temporários ou exibir uma animação de “aceleração”. Deve medir condições reais do dispositivo, diferenciar problemas de armazenamento, memória e aplicativos, e informar o que pode ou não ser corrigido.

### 1.1 Objetivos

1. Identificar possíveis causas de lentidão.
2. Encontrar arquivos desnecessários que possam ser removidos com segurança.
3. Ajudar o usuário a liberar armazenamento sem perder arquivos pessoais.
4. Identificar aplicativos que ocupam muito espaço ou podem merecer revisão.
5. Apresentar recomendações compatíveis com a versão e fabricante do Android.
6. Executar somente operações permitidas pelo sistema e autorizadas pelo usuário.
7. Comparar as condições do aparelho antes e depois das ações.
8. Funcionar em aparelhos antigos e com hardware limitado, dentro das limitações das APIs disponíveis.

### 1.2 O que o produto não promete

- Não promete transformar hardware antigo em hardware novo.
- Não promete aumentar a memória RAM física.
- Não promete eliminar toda lentidão.
- Não deve afirmar que um processo em segundo plano é prejudicial apenas por estar ativo.
- Não deve prometer limpar o cache de todos os aplicativos em qualquer versão do Android.
- Não deve encerrar processos indiscriminadamente, pois o Android pode reiniciá-los e isso pode piorar o consumo de bateria e desempenho.
- Não deve exigir root, desbloqueio do bootloader ou restauração de fábrica.

---

## 2. Público-alvo

Pessoas que possuem celulares Android lentos, especialmente:

- Aparelhos antigos ou de entrada.
- Dispositivos com pouca memória RAM.
- Celulares com armazenamento quase cheio.
- Usuários que não sabem identificar o que ocupa espaço.
- Pessoas que desejam melhorar o desempenho sem perder fotos, vídeos, conversas, documentos ou configurações.

A interface deverá ser simples e acessível para usuários com pouca experiência técnica.

---

## 3. Escopo do MVP

A primeira versão deverá priorizar funcionalidades possíveis em um aplicativo Android comum, sem root:

1. Identificação do dispositivo.
2. Diagnóstico de armazenamento.
3. Consulta de memória RAM disponível.
4. Identificação de arquivos grandes.
5. Identificação de arquivos duplicados.
6. Análise de arquivos de downloads e instaladores APK acessíveis.
7. Análise de aplicativos instalados, respeitando as restrições do Android.
8. Recomendações de otimização.
9. Exclusão seletiva de arquivos com consentimento.
10. Relatório antes e depois.
11. Funcionamento offline.

Recursos que dependam de permissões especiais, APIs restritas ou integração específica do fabricante deverão ser tratados como opcionais e nunca como condição para o funcionamento básico.

---

# 4. Requisitos funcionais

## RF01 — Identificação do dispositivo

O sistema deverá coletar, quando disponível:

- Fabricante.
- Modelo.
- Versão e nível de API do Android.
- Arquitetura do processador.
- Memória RAM total.
- Memória RAM disponível.
- Armazenamento interno total.
- Armazenamento interno disponível.
- Estado de armazenamento removível, quando aplicável.
- Informações necessárias para determinar quais recursos são compatíveis.

O aplicativo deverá adaptar as funcionalidades às capacidades detectadas.

## RF02 — Diagnóstico inicial

O usuário deverá poder iniciar uma análise geral do aparelho.

A análise deverá verificar:

- Espaço de armazenamento disponível.
- Percentual de armazenamento utilizado.
- Memória RAM disponível no momento da consulta.
- Arquivos grandes acessíveis.
- Arquivos duplicados nas áreas autorizadas.
- Downloads antigos.
- Instaladores APK acessíveis.
- Aplicativos instalados que possam ser listados conforme as regras da versão do Android.
- Possíveis sinais de pressão de armazenamento ou memória.

O diagnóstico deverá informar quais verificações foram concluídas, quais foram limitadas por permissões e quais não são suportadas pelo dispositivo.

## RF03 — Diagnóstico de lentidão

O sistema deverá analisar indicadores disponíveis e relacioná-los a possíveis causas de lentidão.

Exemplos:

- Armazenamento interno quase cheio.
- Pouca memória RAM disponível.
- Aplicativos que ocupam muito espaço.
- Grande volume de arquivos acumulados.
- Aplicativos com consumo elevado de recursos, somente quando houver dados confiáveis e acesso permitido.
- Limitações de hardware.
- Restrições ou particularidades da versão do Android.

Cada possível causa deverá conter:

- Nome do problema.
- Descrição em linguagem simples.
- Evidência observada.
- Nível de atenção: informativo, atenção ou crítico.
- Impacto provável.
- Ação recomendada.
- Indicação se a correção pode ser feita pelo ClearDroid ou exige ação do usuário nas configurações do Android.

O aplicativo não deverá apresentar correlação como certeza. Exemplo: pouca RAM disponível pode contribuir para lentidão, mas não prova isoladamente qual aplicativo causou o problema.

## RF04 — Análise de armazenamento

O aplicativo deverá apresentar o uso do armazenamento por categorias, conforme os dados acessíveis:

- Imagens.
- Vídeos.
- Áudios.
- Documentos.
- Downloads.
- Instaladores APK.
- Outros arquivos acessíveis.
- Dados e cache do próprio ClearDroid.

Deverá permitir ordenar os arquivos por tamanho, nome, tipo e data, quando disponível.

O usuário deverá poder abrir ou visualizar os itens antes de decidir removê-los.

## RF05 — Identificação de arquivos grandes

O sistema deverá:

- Localizar arquivos grandes nas áreas às quais possui acesso.
- Apresentar nome, tamanho, tipo e localização disponível.
- Permitir ordenar do maior para o menor.
- Permitir filtrar por categoria.
- Permitir abrir, compartilhar ou selecionar o arquivo para exclusão.
- Exibir confirmação antes de excluir.

Arquivos pessoais não deverão ser classificados automaticamente como lixo apenas por serem grandes.

## RF06 — Identificação de arquivos duplicados

O sistema deverá procurar arquivos duplicados nas áreas acessíveis.

A comparação poderá utilizar:

- Tamanho.
- Nome e extensão como filtros preliminares.
- Hash do conteúdo para confirmação de igualdade, quando viável.

O sistema deverá apresentar os grupos de duplicados e permitir que o usuário escolha quais cópias deseja manter e quais deseja remover.

Não deverá excluir automaticamente nenhuma cópia.

## RF07 — Análise de downloads e instaladores

O sistema deverá identificar arquivos antigos ou potencialmente dispensáveis nas pastas acessíveis, incluindo:

- Downloads.
- Instaladores APK.
- Arquivos compactados.
- Arquivos temporários acessíveis.

A idade do arquivo não deverá ser considerada prova de que ele é desnecessário. O aplicativo deverá mostrar os detalhes e solicitar a escolha do usuário.

## RF08 — Análise de aplicativos instalados

O sistema deverá listar os aplicativos que o Android permitir consultar, apresentando, quando disponível:

- Nome e ícone.
- Pacote do aplicativo.
- Tamanho ocupado, se obtido por API permitida.
- Data de instalação.
- Informações de utilização, somente quando houver acesso legítimo e compatibilidade.
- Possibilidade de abrir a tela de informações do aplicativo nas configurações.

O ClearDroid poderá recomendar a revisão de aplicativos grandes ou pouco utilizados, mas não deverá desinstalar aplicativos silenciosamente.

A desinstalação deverá ser realizada pelo fluxo oficial do Android, com confirmação do usuário.

## RF09 — Análise de memória RAM

O sistema deverá apresentar:

- Memória total.
- Memória disponível no momento da consulta.
- Indicador de pressão de memória, quando possível.
- Explicação sobre o que significa a informação apresentada.

A tela deverá deixar claro que a RAM disponível é uma medição momentânea e que o Android gerencia memória automaticamente.

O sistema não deverá incentivar o encerramento indiscriminado de aplicativos nem apresentar “RAM livre” como único indicador de velocidade.

## RF10 — Recomendações de otimização

O aplicativo deverá gerar recomendações baseadas nos resultados do diagnóstico.

Exemplos:

- Revisar arquivos grandes.
- Remover duplicados selecionados.
- Excluir downloads dispensáveis.
- Remover instaladores APK antigos.
- Revisar aplicativos que ocupam muito espaço.
- Liberar armazenamento.
- Verificar atualizações do Android e dos aplicativos.
- Reiniciar o aparelho quando houver motivo plausível.
- Verificar configurações de economia de bateria ou restrições de segundo plano, quando relevantes.

Cada recomendação deverá explicar o benefício esperado e os possíveis efeitos colaterais.

## RF11 — Limpeza com consentimento

O aplicativo deverá apresentar uma lista detalhada dos itens que podem ser removidos.

A tela deverá mostrar:

- Categoria.
- Nome do arquivo ou item.
- Localização, quando disponível.
- Tamanho.
- Motivo pelo qual foi sugerido para remoção.
- Caixa de seleção individual.
- Tamanho total selecionado.

Antes de executar, deverá apresentar uma confirmação com a quantidade de itens e o espaço estimado a liberar.

O sistema deverá remover exclusivamente os itens selecionados e autorizados.

## RF12 — Exclusão segura de arquivos

A exclusão deverá respeitar os mecanismos oficiais do Android.

- Utilizar Storage Access Framework, MediaStore e APIs apropriadas à versão.
- Solicitar acesso somente quando necessário.
- Utilizar o seletor do sistema quando aplicável.
- Tratar itens que exijam confirmação adicional do sistema.
- Informar quando um arquivo não puder ser removido.
- Não tentar contornar permissões ou restrições do Android.
- Não excluir diretórios ou arquivos de sistema.
- Não apagar dados privados de outros aplicativos.

Sempre que a API permitir, o aplicativo deverá preferir operações que apresentem confirmação do sistema e preservem a possibilidade de o usuário revisar a seleção.

## RF13 — Limpeza do cache

O aplicativo poderá limpar o cache que pertence ao próprio ClearDroid.

Para cache de outros aplicativos:

- Deverá respeitar as APIs e permissões oficiais.
- Não deverá prometer limpeza global quando o Android não permitir.
- Poderá direcionar o usuário à tela de configurações do aplicativo correspondente.
- Deverá explicar que limpar cache pode fazer o aplicativo reconstruir arquivos e, temporariamente, consumir mais dados ou demorar mais para abrir.

Não deverá confundir cache com dados do aplicativo. A opção “limpar dados” não deverá ser executada pelo ClearDroid.

## RF14 — Gerenciamento de aplicativos

O usuário deverá poder abrir a tela de informações de um aplicativo nas configurações do Android para:

- Consultar armazenamento.
- Limpar cache, se o sistema disponibilizar a opção.
- Alterar permissões.
- Desinstalar o aplicativo, se permitido.

O ClearDroid não deverá executar essas ações sem a participação do usuário no fluxo do sistema.

## RF15 — Otimização assistida

O sistema deverá oferecer um fluxo orientado de melhorias, contendo:

1. Problema identificado.
2. Explicação simples.
3. Ação recomendada.
4. Benefício esperado.
5. Riscos ou limitações.
6. Confirmação do usuário.
7. Execução ou abertura da configuração apropriada.
8. Registro do resultado.

Não deverá existir botão que prometa “acelerar tudo” por meio de operações não verificáveis.

## RF16 — Pontuação de condição do dispositivo

O aplicativo poderá apresentar uma pontuação de condição, desde que:

- A fórmula seja documentada.
- Os indicadores sejam mensuráveis.
- A pontuação não seja apresentada como benchmark universal de velocidade.
- O usuário consiga visualizar os fatores que influenciaram o resultado.

A pontuação deverá ser dividida, preferencialmente, em dimensões:

- Armazenamento.
- Memória.
- Organização de arquivos.
- Aplicativos e recomendações.

A pontuação deverá ser chamada de “condição do dispositivo” ou expressão equivalente, evitando afirmar que mede diretamente toda a velocidade do aparelho.

## RF17 — Relatório de diagnóstico

Ao terminar a análise, o sistema deverá apresentar:

- Data e horário.
- Modelo e versão do Android.
- Verificações realizadas.
- Verificações limitadas ou indisponíveis.
- Problemas encontrados.
- Recomendações.
- Espaço potencialmente recuperável.
- Indicadores de memória e armazenamento.

O espaço potencialmente recuperável deverá ser identificado como estimativa, não como espaço já liberado.

## RF18 — Relatório após limpeza

Depois de uma operação, o sistema deverá apresentar:

- Arquivos efetivamente removidos.
- Espaço efetivamente liberado, quando mensurável.
- Operações concluídas.
- Operações que falharam.
- Itens ignorados.
- Nova condição de armazenamento.
- Recomendações ainda pendentes.

## RF19 — Comparação antes e depois

O usuário deverá poder comparar:

- Armazenamento disponível antes e depois.
- Quantidade de arquivos removidos.
- Espaço liberado.
- Indicadores de RAM coletados antes e depois, com aviso de que variam continuamente.
- Recomendações resolvidas e pendentes.

O aplicativo não deverá afirmar que o celular ficou mais rápido sem uma medição confiável. Deverá distinguir espaço liberado de melhoria efetiva de desempenho.

## RF20 — Histórico

O sistema deverá registrar localmente:

- Data e horário das análises.
- Resultados gerais.
- Limpezas realizadas.
- Espaço liberado.
- Operações com falha.
- Comparações disponíveis.

O usuário deverá poder apagar o histórico.

## RF21 — Agendamento de análises

O usuário poderá configurar análises periódicas:

- Diariamente.
- Semanalmente.
- Mensalmente.
- Desativado.

Análises agendadas deverão ser leves, respeitar as restrições de bateria e execução em segundo plano e nunca excluir arquivos automaticamente.

## RF22 — Notificações

O aplicativo poderá notificar o usuário sobre:

- Armazenamento próximo do limite.
- Análise agendada concluída.
- Recomendações relevantes.
- Resultado de uma operação iniciada pelo usuário.

As notificações deverão ser configuráveis e respeitar as permissões da versão do Android.

## RF23 — Permissões

O sistema deverá:

- Solicitar permissões somente quando uma funcionalidade precisar delas.
- Explicar por que a permissão é necessária.
- Continuar funcionando com recursos reduzidos se a permissão for negada.
- Exibir as permissões concedidas.
- Orientar o usuário a alterar permissões nas configurações.
- Não solicitar acesso amplo a arquivos se o seletor do sistema resolver a necessidade.

## RF24 — Funcionamento offline

As funções principais deverão funcionar sem internet:

- Diagnóstico local.
- Análise de armazenamento acessível.
- Identificação de arquivos grandes e duplicados.
- Análise de RAM.
- Limpeza autorizada.
- Histórico.
- Recomendações baseadas em regras locais.

A conexão com internet não deverá ser obrigatória para o uso do aplicativo.

## RF25 — Tratamento de erros

O sistema deverá tratar:

- Permissão negada.
- Arquivo inacessível.
- Arquivo em uso.
- Falha de leitura.
- Falha de exclusão.
- Falta de espaço.
- Interrupção do processo.
- Aplicativo ou API incompatível.
- Dispositivo com armazenamento removível indisponível.

As mensagens deverão explicar o ocorrido e orientar o usuário sem expor detalhes técnicos desnecessários.

---

# 5. Compatibilidade com Android antigo

## RF26 — Versões suportadas

A meta inicial será suportar **Android 6.0 (API 23) ou superior**, desde que as dependências escolhidas ainda ofereçam suporte e os testes confirmem o funcionamento.

A compatibilidade deverá ser validada em aparelhos reais e em emuladores.

| Versão Android | Estratégia |
|---|---|
| Android 6 a 8 | Usar APIs disponíveis e fluxos tradicionais de permissões |
| Android 9 | Adaptar permissões e acesso a arquivos |
| Android 10 | Tratar armazenamento com escopo e mudanças de privacidade |
| Android 11 a 12 | Utilizar APIs modernas de armazenamento e permissões |
| Android 13 ou superior | Tratar permissões granulares de mídia e notificações |
| Versões futuras | Detectar recursos e adaptar comportamento |

A versão mínima deverá ser confirmada na configuração final do projeto. Não utilizar APIs recentes sem verificar alternativas para versões antigas.

## RF27 — Modo de compatibilidade

O aplicativo deverá detectar recursos indisponíveis e apresentar alternativas.

Exemplos:

- Se não puder consultar determinado dado de aplicativo, informar a limitação.
- Se não puder acessar uma pasta, permitir que o usuário a selecione pelo seletor do Android, quando aplicável.
- Se não puder excluir um item diretamente, orientar o usuário a concluir a operação pelo sistema.
- Se uma API não existir na versão instalada, ocultar ou adaptar a funcionalidade sem encerrar o aplicativo.

## RF28 — Dispositivos de baixo desempenho

O ClearDroid deverá:

- Evitar animações pesadas.
- Evitar serviços permanentes em segundo plano.
- Processar arquivos em lotes.
- Evitar carregar listas inteiras de arquivos na memória.
- Permitir cancelar análises longas.
- Pausar ou interromper operações quando o sistema exigir.
- Utilizar paginação em listas grandes.
- Minimizar consumo de bateria, RAM e armazenamento.

---

# 6. Requisitos de interface e experiência

## RF29 — Dashboard

A tela inicial deverá apresentar:

- Nome e identidade visual ClearDroid.
- Condição geral do dispositivo.
- Armazenamento usado e disponível.
- Memória RAM disponível.
- Espaço potencialmente recuperável.
- Data da última análise.
- Botão principal “Analisar celular”.
- Acesso às recomendações e ao histórico.

## RF30 — Tela de análise

Durante a análise, deverá exibir:

- Etapa atual.
- Progresso.
- Descrição do que está sendo verificado.
- Opção de cancelar.
- Aviso de que a análise não exclui arquivos.

## RF31 — Tela de resultados

Deverá organizar os resultados por categoria, gravidade e ação recomendada.

Cada item deverá explicar:

- O que foi encontrado.
- Por que merece atenção.
- O que pode ser feito.
- Se a ação é executada pelo ClearDroid ou pelo Android.

## RF32 — Tela de confirmação da limpeza

Deverá apresentar:

- Lista dos itens selecionados.
- Tamanho total estimado.
- Aviso sobre irreversibilidade, quando aplicável.
- Botões para voltar e confirmar.
- Nenhuma seleção destrutiva pré-marcada sem justificativa clara.

## RF33 — Tela de conclusão

Deverá apresentar o resultado real da operação, sem animações ou mensagens que indiquem sucesso quando a exclusão falhou.

## RF34 — Acessibilidade e simplicidade

A interface deverá:

- Utilizar linguagem simples em português brasileiro.
- Ter textos legíveis e botões adequados para toque.
- Oferecer contraste suficiente.
- Suportar tamanhos de fonte maiores.
- Evitar depender exclusivamente de cores para comunicar gravidade.
- Funcionar em telas pequenas e aparelhos de baixa resolução.

---

# 7. Requisitos de segurança e privacidade

## RF35 — Proteção dos dados pessoais

O ClearDroid nunca deverá excluir automaticamente:

- Fotos.
- Vídeos.
- Áudios pessoais.
- Documentos.
- Conversas ou backups.
- Dados de aplicativos.
- Arquivos cuja finalidade não esteja clara.

A exclusão de qualquer arquivo pessoal deverá depender de seleção e confirmação explícitas.

## RF36 — Privacidade local

- Processar dados no próprio aparelho sempre que possível.
- Não enviar arquivos pessoais para servidores.
- Não exigir conta ou cadastro.
- Não coletar dados desnecessários.
- Não incluir publicidade invasiva.
- Disponibilizar política de privacidade.
- Permitir apagar o histórico local.

## RF37 — Transparência

O aplicativo deverá explicar:

- Quais dados são analisados.
- Quais permissões são necessárias.
- O que será removido.
- O que não pode ser analisado.
- Quais ações dependem do Android.
- Quais benefícios são estimados e quais foram efetivamente medidos.

---

# 8. Requisitos não funcionais

| ID | Requisito |
|---|---|
| RNF01 | Aplicativo nativo Android, leve e responsivo. |
| RNF02 | Funcionamento offline para as funções essenciais. |
| RNF03 | Baixo consumo de RAM e bateria. |
| RNF04 | Processamento em segundo plano somente quando necessário. |
| RNF05 | Arquitetura modular e testável. |
| RNF06 | Compatibilidade mínima planejada com Android 6.0 / API 23. |
| RNF07 | Nenhuma dependência de root. |
| RNF08 | Nenhuma dependência obrigatória de backend. |
| RNF09 | Tratamento de erros e logs locais sem dados pessoais desnecessários. |
| RNF10 | Interface adaptável a telas pequenas. |
| RNF11 | Operações de análise canceláveis sempre que tecnicamente possível. |
| RNF12 | Não bloquear a interface durante análises. |
| RNF13 | Código organizado, documentado e coberto por testes. |

---

# 9. Regras de negócio

- **RN01:** analisar não significa excluir. A análise inicial será somente leitura.
- **RN02:** toda limpeza deverá ser precedida de seleção e consentimento.
- **RN03:** o usuário deverá saber exatamente o que será removido.
- **RN04:** arquivos pessoais não serão considerados lixo apenas por tamanho, idade ou extensão.
- **RN05:** dados privados de outros aplicativos não serão acessados ou removidos por meios não autorizados.
- **RN06:** cache e dados de aplicativos são conceitos diferentes; o ClearDroid nunca deverá confundi-los.
- **RN07:** quando o Android impedir uma ação, o aplicativo deverá explicar a limitação e oferecer um caminho oficial.
- **RN08:** análises automáticas nunca executarão exclusões.
- **RN09:** espaço potencialmente recuperável é uma estimativa; espaço liberado só será registrado após confirmação da operação.
- **RN10:** a pontuação de condição não deverá ser apresentada como medição absoluta de velocidade.
- **RN11:** nenhuma funcionalidade poderá depender de root.
- **RN12:** negar uma permissão não deverá impedir o uso das funcionalidades que não dependem dela.

---

# 10. Arquitetura técnica recomendada

## 10.1 Tecnologias

| Camada | Tecnologia sugerida |
|---|---|
| Linguagem | Kotlin |
| Plataforma | Android nativo |
| Interface | Android Views com XML |
| Arquitetura | MVVM |
| Persistência local | Room |
| Preferências | DataStore, se compatível com a versão mínima; alternativa compatível quando necessário |
| Tarefas agendadas | WorkManager, validando a versão mínima das dependências |
| Arquivos | Storage Access Framework e MediaStore |
| Concorrência | Kotlin Coroutines, com versões compatíveis |
| Injeção de dependência | Preferencialmente manual no MVP |
| Testes | JUnit e testes instrumentados Android |

As versões das bibliotecas deverão ser escolhidas de acordo com a API mínima definida. Não atualizar uma dependência sem verificar se ela mantém suporte ao Android 6.0.

## 10.2 Organização sugerida de módulos

```text
cleardroid/
├── app/
│   ├── ui/
│   │   ├── dashboard/
│   │   ├── scan/
│   │   ├── results/
│   │   ├── cleaning/
│   │   ├── recommendations/
│   │   ├── history/
│   │   └── settings/
│   ├── domain/
│   │   ├── model/
│   │   ├── repository/
│   │   └── usecase/
│   ├── data/
│   │   ├── local/
│   │   ├── repository/
│   │   └── preferences/
│   ├── analyzer/
│   │   ├── storage/
│   │   ├── memory/
│   │   ├── files/
│   │   └── apps/
│   ├── cleaner/
│   ├── compatibility/
│   └── permissions/
├── docs/
└── README.md
```

## 10.3 Separação de responsabilidades

- **Analyzer:** coleta informações e identifica possíveis problemas; não exclui arquivos.
- **Recommendation Engine:** transforma resultados em recomendações explicáveis.
- **Cleaning Engine:** executa somente operações selecionadas e autorizadas.
- **Compatibility Layer:** centraliza diferenças entre versões do Android.
- **Permission Manager:** solicita e verifica permissões no momento adequado.
- **History Repository:** mantém histórico local das análises e operações.

A camada de análise deverá ser independente da camada de limpeza para impedir que uma varredura execute exclusões acidentalmente.

---

# 11. Critérios de aceitação

O MVP será considerado aceito quando:

- [ ] Identificar fabricante, modelo e versão do Android.
- [ ] Exibir armazenamento total, utilizado e disponível.
- [ ] Exibir informações de RAM disponíveis.
- [ ] Analisar arquivos nas áreas autorizadas.
- [ ] Identificar arquivos grandes.
- [ ] Identificar duplicados sem excluí-los automaticamente.
- [ ] Apresentar possíveis causas de lentidão com explicações.
- [ ] Informar limitações de acesso impostas pelo Android.
- [ ] Permitir selecionar arquivos para remoção.
- [ ] Solicitar confirmação antes de excluir.
- [ ] Não apagar dados pessoais sem autorização.
- [ ] Exibir o resultado real da limpeza.
- [ ] Comparar informações antes e depois.
- [ ] Funcionar sem internet nas funções essenciais.
- [ ] Não exigir root.
- [ ] Continuar utilizável quando uma permissão for negada.
- [ ] Ser testado em pelo menos um aparelho antigo e um aparelho Android recente.

---

# 12. Plano de desenvolvimento

## Fase 1 — Fundação

- Criar projeto Android em Kotlin.
- Configurar API mínima e dependências compatíveis.
- Criar navegação e identidade visual.
- Implementar identificação do dispositivo.
- Implementar camada de compatibilidade.

## Fase 2 — Diagnóstico

- Implementar leitura de armazenamento.
- Implementar análise de RAM.
- Implementar análise de arquivos acessíveis.
- Implementar identificação de arquivos grandes.
- Implementar identificação de duplicados.
- Criar relatório de diagnóstico.

## Fase 3 — Recomendações

- Criar regras de diagnóstico.
- Classificar gravidade.
- Explicar possíveis causas de lentidão.
- Criar recomendações com benefícios e limitações.

## Fase 4 — Limpeza segura

- Criar seleção de arquivos.
- Implementar fluxo de consentimento.
- Implementar exclusão por APIs oficiais.
- Tratar falhas e permissões adicionais.
- Criar relatório de limpeza.

## Fase 5 — Histórico e acabamento

- Implementar histórico local.
- Implementar comparação antes e depois.
- Implementar configurações.
- Implementar notificações opcionais.
- Revisar acessibilidade e consumo de recursos.

## Fase 6 — Testes de compatibilidade

Testar em diferentes versões e fabricantes, incluindo:

- Aparelho com pouca RAM.
- Aparelho com armazenamento quase cheio.
- Aparelho com muitos arquivos.
- Aparelho com cartão SD, quando disponível.
- Aparelho com permissões negadas.
- Aparelho Android antigo.
- Aparelho Android recente.

---

# 13. Diretrizes para o Claude Code

Ao implementar o ClearDroid, seguir obrigatoriamente estas orientações:

1. Desenvolver um aplicativo Android nativo em Kotlin.
2. Não utilizar root ou comandos privilegiados.
3. Não implementar funções falsas de “RAM booster”, “CPU cooler” ou aceleração sem efeito mensurável.
4. Não encerrar processos de outros aplicativos indiscriminadamente.
5. Não prometer limpar o cache global de outros aplicativos quando a versão do Android não permitir.
6. Não utilizar APIs obsoletas sem necessidade e sem alternativa documentada.
7. Antes de adicionar uma biblioteca, verificar a compatibilidade com a API mínima.
8. Separar análise, recomendação e exclusão em componentes diferentes.
9. Fazer a análise inicial em modo somente leitura.
10. Exigir consentimento explícito para cada operação de limpeza.
11. Não apagar dados de aplicativos, fotos, vídeos, documentos ou conversas automaticamente.
12. Implementar tratamento de permissões negadas e recursos indisponíveis.
13. Priorizar baixo consumo de memória, bateria e armazenamento.
14. Criar testes para as regras de segurança e exclusão.
15. Documentar limitações específicas de cada versão do Android.
16. Não considerar uma operação concluída antes de verificar seu resultado.
17. Não inventar dados de desempenho ou espaço liberado.
18. Entregar o projeto em etapas funcionais, mantendo o aplicativo compilável a cada etapa.

## 13.1 Ordem de implementação solicitada

Começar pela estrutura do projeto, configuração de compatibilidade e dashboard. Em seguida, implementar o diagnóstico somente leitura. Somente depois de validar a análise, desenvolver a limpeza autorizada.

Não implementar todas as funcionalidades de uma vez. Cada fase deverá compilar, ser testável e ter seus critérios de aceitação verificados antes de avançar.

---

# 14. Resultado esperado

O resultado deverá ser um aplicativo Android chamado **ClearDroid**, capaz de ajudar o usuário a entender por que seu celular está lento e a realizar ações seguras para melhorar sua condição sem precisar formatar o aparelho.

A experiência principal deverá seguir este fluxo:

1. O usuário abre o ClearDroid.
2. O aplicativo identifica o dispositivo.
3. O usuário inicia uma análise.
4. O ClearDroid verifica os recursos disponíveis e identifica possíveis problemas.
5. O aplicativo explica as causas prováveis da lentidão.
6. O usuário escolhe quais recomendações deseja seguir.
7. O aplicativo apresenta os itens e ações antes de executá-los.
8. O usuário autoriza a limpeza.
9. O ClearDroid executa somente as operações permitidas.
10. O aplicativo apresenta o resultado e compara as condições antes e depois.

**Definição de sucesso:** ajudar o usuário a recuperar espaço, reduzir problemas evitáveis e melhorar a experiência de uso do Android, preservando seus dados pessoais e sem exigir restauração de fábrica.
