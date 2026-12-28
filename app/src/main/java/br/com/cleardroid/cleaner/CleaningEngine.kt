package br.com.cleardroid.cleaner

import br.com.cleardroid.domain.model.FileItem
import br.com.cleardroid.domain.model.ItemResult
import br.com.cleardroid.domain.model.ItemStatus.*
import br.com.cleardroid.domain.usecase.ProtectionPolicy

sealed interface Probe {
    data class Exists(val size: Long) : Probe
    data object Missing : Probe
    data object Inaccessible : Probe
}

/** Acesso às APIs oficiais de exclusão; separado para que as regras sejam testáveis. */
interface DeletionGateway {
    suspend fun probe(item: FileItem): Probe
    /** Verdadeiro se o Android exigir a confirmação do próprio sistema para este item. */
    fun needsConsent(item: FileItem): Boolean
    /** Pede a confirmação do sistema, que executa a exclusão. Falso se o usuário recusar. */
    suspend fun requestConsent(items: List<FileItem>): Boolean
    /** Tenta excluir. Devolve uma explicação quando já se sabe que falhou. */
    suspend fun delete(item: FileItem): String?
}

/**
 * Exclui somente itens selecionados. Cada item é conferido antes, e só conta como removido
 * depois de uma nova consulta confirmar que ele não existe mais.
 */
class CleaningEngine(private val gateway: DeletionGateway, private val keptCopies: suspend (String) -> List<FileItem>) {
    suspend fun clean(items: List<FileItem>, onResult: suspend (ItemResult) -> Unit) {
        val consent = mutableListOf<FileItem>()
        for (item in items) {
            val refusal = refusal(item)
            when {
                refusal != null -> onResult(ItemResult(item, SKIPPED, refusal))
                gateway.needsConsent(item) -> consent += item
                else -> onResult(verify(item, gateway.delete(item)))
            }
        }
        if (consent.isEmpty()) return
        val approved = gateway.requestConsent(consent)
        for (item in consent) {
            val r = verify(item, null)
            onResult(if (!approved && r.status == FAILED) ItemResult(item, SKIPPED, "Você não confirmou a exclusão na janela do Android.") else r)
        }
    }

    private suspend fun refusal(item: FileItem): String? {
        if (!item.selected) return "Não estava selecionado."
        if (ProtectionPolicy.isProtected(item.path, item.name)) return "Item protegido pelo ClearDroid."
        when (val p = gateway.probe(item)) {
            Probe.Missing -> return "O arquivo não existe mais."
            Probe.Inaccessible -> return "O Android não permitiu acessar o arquivo."
            is Probe.Exists -> if (p.size != item.size) return "O arquivo mudou depois da análise. Analise de novo para revisá-lo."
        }
        if (item.dupGroup != null) {
            val keeper = keptCopies(item.dupGroup).any { it.id != item.id && !it.selected && (gateway.probe(it) as? Probe.Exists)?.size == item.size }
            if (!keeper) return "Nenhuma outra cópia foi encontrada; este arquivo foi mantido."
        }
        return null
    }

    private suspend fun verify(item: FileItem, error: String?): ItemResult = when (gateway.probe(item)) {
        Probe.Missing -> ItemResult(item, REMOVED, "Exclusão confirmada.")
        is Probe.Exists -> ItemResult(item, FAILED, error ?: "O Android não excluiu o arquivo. Tente pelo gerenciador de arquivos do aparelho.")
        Probe.Inaccessible -> ItemResult(item, FAILED, error ?: "Não foi possível confirmar a exclusão.")
    }
}
