package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.*

/** Transforma resultados em ações explicáveis. Não executa nada. */
object RecommendationEngine {
    fun build(d: DeviceInfo, files: FileSummary?, apps: AppSummary?, causes: List<Cause>): List<Recommendation> = buildList {
        val tight = causes.firstOrNull { it.id == "storage" }?.level
        val space = tight ?: Level.INFO
        fun score(bytes: Long, safety: Int, c: Confidence, reason: String) = Assessment(RiskEngine.impact(bytes, d.storageUsedPct), safety, c, reason)
        if (files != null) {
            if (files.dupGroups > 0) add(Recommendation("duplicates", "Arquivos duplicados",
                "Há ${plural(files.dupGroups, "grupo", "grupos")} de arquivos com conteúdo idêntico.", "Escolher quais cópias manter",
                "Até ${files.dupWaste.asSize()} (estimativa).", "A exclusão é definitiva. Uma cópia de cada grupo sempre é mantida.", space, Destination.DUPLICATES, true,
                score(files.dupWaste, 85, Confidence.HIGH, "Conteúdo comparado por SHA-256")))
            if (files.apkCount > 0) add(Recommendation("installers", "Instaladores guardados",
                "Arquivos APK só servem para instalar aplicativos. O aplicativo já instalado não depende deles.", "Revisar instaladores",
                "Até ${files.apkBytes.asSize()} (estimativa).", "Para reinstalar o aplicativo por esse arquivo, será preciso baixá-lo de novo.", space, Destination.INSTALLERS, true,
                score(files.apkBytes, 75, Confidence.HIGH, "Tipo de arquivo identificado")))
            if (files.largeCount > 0) add(Recommendation("large", "Arquivos grandes",
                "${plural(files.largeCount, "arquivo ocupa", "arquivos ocupam")} mais de ${Limits.LARGE_FILE.asSize()} cada. Ser grande não significa ser lixo.",
                "Revisar arquivos grandes", "Depende do que você escolher (${files.largeBytes.asSize()} no total).",
                "Confira cada item: podem ser vídeos ou documentos importantes.", space, Destination.LARGE, true,
                score(files.largeBytes, 45, Confidence.MEDIUM, "Só você sabe o que ainda usa")))
            if (files.oldDownloadsCount + files.tempCount > 0) add(Recommendation("downloads", "Downloads antigos e temporários",
                "Há ${plural(files.oldDownloadsCount, "download", "downloads")} com mais de ${files.oldDays} dias e ${plural(files.tempCount, "arquivo temporário", "arquivos temporários")}. A idade não prova que sejam dispensáveis.",
                "Revisar downloads", "Depende do que você escolher.", "Podem existir documentos que você ainda usa.", Level.INFO, Destination.DOWNLOADS, true,
                score(files.oldDownloadsBytes + files.tempBytes, 45, Confidence.MEDIUM, "Idade é só um critério complementar")))
            if (files.growing.isNotEmpty()) add(Recommendation("growth", "Pastas que cresceram bastante",
                files.growing.joinToString("; ") + ".", "Ver pastas", "Ajuda a descobrir o que está enchendo o aparelho.", "Crescer não significa ter lixo: podem ser suas fotos e vídeos.", space, Destination.FOLDERS, true))
        } else add(Recommendation("permission", "Análise de arquivos limitada",
            "Sem acesso a arquivos, o ClearDroid não encontra duplicados nem arquivos grandes.", "Revisar permissões",
            "Diagnóstico mais completo.", "Nenhum: a leitura acontece só no aparelho.", Level.INFO, Destination.PERMISSIONS, true))
        if (tight != null) add(Recommendation("storage", "Pouco espaço livre",
            "O gerenciador do próprio Android também mostra o que ocupa espaço, inclusive áreas que o ClearDroid não acessa.", "Abrir armazenamento do Android",
            "Depende do que você escolher.", "Leia cada aviso do Android antes de confirmar.", tight, Destination.STORAGE_SETTINGS, false))
        val review = apps?.let { (it.large + it.unused).distinct() }.orEmpty()
        if (review.isNotEmpty()) add(Recommendation("apps", "Aplicativos para revisar",
            "Ocupam muito espaço ou não têm uso registrado nos últimos ${Limits.OLD_DAYS} dias: ${review.take(5).joinToString()}.", "Revisar aplicativos",
            "Libera o espaço do aplicativo que você decidir remover.", "Desinstalar apaga os dados do aplicativo que não estiverem salvos na nuvem.", space, Destination.APPS, false))
        if (apps != null && apps.cacheHeavy.isNotEmpty()) add(Recommendation("cache", "Aplicativos com muito cache",
            "Acima de ${Limits.HEAVY_CACHE.asSize()} de cache: ${apps.cacheHeavy.take(5).joinToString()}.", "Ver aplicativos por cache",
            "Até ${apps.cacheBytes.asSize()} em todos os aplicativos (estimativa). Parte volta com o uso.", "O aplicativo pode abrir mais devagar e usar mais internet por um tempo. Não use “limpar dados”, que apaga contas e conteúdo.", space, Destination.CACHE, false,
            Assessment(RiskEngine.impact(apps.cacheBytes, d.storageUsedPct), 80, Confidence.HIGH, "Tamanho informado pelo Android")))
        if (causes.any { it.id == "memory" || it.id == "uptime" || it.id == "cpu" }) add(Recommendation("restart", "Reiniciar o aparelho",
            "Reiniciar encerra falhas temporárias e libera memória de forma segura.", "Ver como reiniciar",
            "Pode aliviar a memória por algum tempo.", "Salve o que estiver fazendo antes. O efeito é temporário.", Level.INFO, Destination.RESTART, false))
        if (d.powerSave) add(Recommendation("battery", "Economia de bateria ligada",
            "O modo pode limitar o processador.", "Abrir configurações de bateria", "Pode melhorar a resposta do aparelho.",
            "A bateria pode durar menos.", Level.INFO, Destination.BATTERY, false))
        if (d.hot) add(Recommendation("heat", "Deixe o aparelho esfriar", "O calor faz o Android reduzir a velocidade para se proteger.", "Ver uso da bateria",
            "A velocidade costuma voltar quando esfria.", "Não coloque o aparelho na geladeira: a umidade pode danificá-lo.", Level.ATTENTION, Destination.BATTERY_USAGE, false))
        if (d.api < 29) add(Recommendation("updates", "Verificar atualizações",
            "Atualizações do Android corrigem falhas e podem trazer melhorias. Atualize também os aplicativos pela loja.", "Abrir configurações do sistema",
            "Mais segurança e compatibilidade.", "Exige internet, bateria e espaço livre. Nem todo modelo tem atualização.", Level.INFO, Destination.UPDATES, false))
    }.sortedWith(compareByDescending<Recommendation> { it.level }.thenByDescending { it.assessment?.impact ?: 0 })
}
