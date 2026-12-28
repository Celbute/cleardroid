package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.*

/** Relaciona indicadores medidos a causas possíveis. Nunca afirma certeza. */
object CauseEngine {
    fun analyze(d: DeviceInfo, files: FileSummary?, apps: AppSummary?, limits: StorageLimits = StorageLimits()): List<Cause> = buildList {
        val storage = limits.level(d)
        val tight = storage != Level.INFO
        if (tight) {
            val critical = storage == Level.CRITICAL
            add(Cause("storage", if (critical) "Armazenamento quase cheio" else "Pouco espaço livre",
                "Sobra menos margem para atualizações, novos aplicativos e arquivos temporários.",
                "${d.storageFree.asSize()} livres de ${d.storageTotal.asSize()} (${d.storageUsedPct.asPct()} ocupado).",
                storage,
                "Pode causar falhas ao salvar ou atualizar e contribuir para lentidão. A ocupação sozinha não prova que esta seja a causa.",
                "Escolha arquivos ou aplicativos de que não precisa mais.", true))
        }
        if (d.lowMemory || d.ramAvailablePct < 15) add(Cause("memory", "Pouca memória disponível agora",
            "A memória RAM guarda o que está em uso. Quando ela aperta, o Android fecha e reabre aplicativos.",
            "${d.ramAvailable.asSize()} disponíveis de ${d.ramTotal.asSize()}" + if (d.lowMemory) "; o Android sinaliza memória baixa." else ".",
            Level.ATTENTION, "Pode contribuir para demora ao trocar de aplicativo. A medição não indica qual aplicativo é o responsável.",
            "Reinicie o aparelho e revise aplicativos que não usa.", false))
        if (d.ramTotal in 1..2_300_000_000L) add(Cause("hardware", "Aparelho com pouca memória física",
            "Aplicativos atuais costumam pedir mais memória do que este modelo possui.",
            "Memória total: ${d.ramTotal.asSize()}.", Level.INFO, "Limita quantos aplicativos ficam abertos ao mesmo tempo.",
            "Prefira versões leves (Lite ou Go) dos aplicativos. Nenhum aplicativo aumenta a RAM física.", false))
        if (d.cpu?.sustained == true) add(Cause("cpu", "Processador ocupado durante a medição",
            "O uso ficou alto em quase todas as amostras, e não só num pico.",
            "Média de ${d.cpu.average}%, pico de ${d.cpu.peak}%, em cerca de 5 segundos antes da análise.", Level.ATTENTION,
            "Pode deixar tudo mais lento enquanto durar. O Android não informa qual aplicativo é o responsável.", "Espere alguns minutos e analise de novo. Se continuar, reinicie o aparelho.", false))
        if (d.hot) add(Cause("heat", "Aparelho quente",
            "Quando esquenta, o Android pode reduzir a velocidade do processador para se proteger.",
            listOfNotNull(d.batteryTemp?.let { "Bateria a ${it.toInt()} °C" }, d.thermal?.takeIf { it >= 2 }?.let { "o Android sinaliza restrição térmica" }).joinToString("; ") + ".",
            Level.ATTENTION, "Pode causar lentidão até esfriar.", "Tire do sol e do carregador, retire a capa e feche jogos ou a câmera.", false))
        if (d.powerSave) add(Cause("battery", "Economia de bateria ligada",
            "Esse modo pode reduzir a velocidade do processador e limitar tarefas em segundo plano.",
            "O Android informa que o modo está ativo.", Level.INFO, "Pode deixar o aparelho mais lento enquanto estiver ligado.",
            "Desligue o modo quando a bateria permitir.", false))
        if (d.uptimeDays >= 7) add(Cause("uptime", "Muito tempo sem reiniciar",
            "Falhas temporárias de aplicativos podem se acumular com o tempo.",
            "Ligado há ${d.uptimeDays} dias.", Level.INFO, "Pode contribuir para lentidão ocasional.", "Reinicie o aparelho.", false))
        if (d.api < 29) add(Cause("old_android", "Versão antiga do Android",
            "Versões antigas podem não receber mais correções, e aplicativos novos nem sempre são otimizados para elas.",
            "Android ${d.release} (API ${d.api}).", Level.INFO, "Pode limitar o desempenho e a compatibilidade.",
            "Verifique se o fabricante oferece uma atualização.", false))
        if (files != null && files.recoverable >= 100_000_000L) add(Cause("clutter", "Arquivos que talvez possam sair",
            "Foram encontradas cópias idênticas, instaladores ou temporários.",
            "${plural(files.dupGroups, "grupo de duplicados", "grupos de duplicados")}, ${plural(files.apkCount, "instalador", "instaladores")}; estimativa de ${files.recoverable.asSize()}.",
            if (tight) Level.ATTENTION else Level.INFO, "Ocupam espaço. Só ajudam no desempenho se o armazenamento estiver apertado.",
            "Revise a lista e escolha o que remover.", true))
        if (files != null && files.growing.isNotEmpty()) add(Cause("growth", "Pastas que cresceram bastante",
            "O tamanho aumentou em relação a uma análise anterior.", files.growing.joinToString("; ") + ".",
            if (tight) Level.ATTENTION else Level.INFO, "Se continuar, o espaço livre pode acabar.", "Veja o que está chegando nessas pastas.", true))
        if (files != null && files.totalCount > 10_000) add(Cause("many_files", "Muitos arquivos acumulados",
            "Galerias e buscas precisam percorrer todos eles.", "${files.totalCount} arquivos acessíveis.",
            Level.INFO, "Pode deixar a galeria e o gerenciador de arquivos mais lentos.", "Guarde arquivos antigos em outro lugar.", true))
        if (apps != null && apps.large.isNotEmpty()) add(Cause("large_apps", "Aplicativos que ocupam muito espaço",
            "Alguns aplicativos acumulam dados, como mídias e downloads internos.",
            "Acima de ${Limits.LARGE_APP.asSize()}: ${apps.large.take(5).joinToString()}.",
            if (tight) Level.ATTENTION else Level.INFO, "Reduzem o espaço livre. Ocupar espaço não significa que sejam prejudiciais.",
            "Abra os detalhes do aplicativo nas configurações.", false))
    }.sortedByDescending { it.level }
}
