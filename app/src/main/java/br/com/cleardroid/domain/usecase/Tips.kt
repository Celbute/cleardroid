package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.*

/** Origem do que foi removido, para explicar o ganho e como evitar que volte. */
enum class Origin(val label: String) {
    DUPLICATE("cópias idênticas"), INSTALLER("instaladores de aplicativos"), TEMP("arquivos temporários"), MESSENGER("mídias de aplicativos de mensagens"),
    SCREENSHOT("capturas de tela"), DOWNLOAD("downloads"), VIDEO("vídeos"), IMAGE("fotos e imagens"), OTHER("outros arquivos");

    companion object {
        private val messengers = listOf("whatsapp", "telegram", "signal")
        fun of(f: FileItem): Origin {
            val dirs = AppScope.dirs(f.location)
            return when {
                f.dupGroup != null -> DUPLICATE
                f.category == Category.APK -> INSTALLER
                f.category == Category.TEMP -> TEMP
                dirs.any { d -> messengers.any(d::startsWith) } -> MESSENGER
                "screenshots" in dirs -> SCREENSHOT
                f.inDownloads -> DOWNLOAD
                f.category == Category.VIDEO -> VIDEO
                f.category == Category.IMAGE -> IMAGE
                else -> OTHER
            }
        }
    }
}

/** [gain]: o que melhorou, só com números medidos. [advice]: como evitar que volte. [id] serve para dispensar. */
data class Tip(val id: String, val gain: String, val advice: String)

object Tips {
    /** Nulo quando nada foi liberado: sem melhoria, não há o que comemorar. */
    fun cleaning(origin: Origin?, originBytes: Long, total: Long, tv: Boolean): Tip? {
        if (origin == null || originBytes <= 0 || total <= 0) return null
        val gain = if (originBytes >= total) "Tudo o que foi liberado veio de ${origin.label}." else "${originBytes.asSize()} dos ${total.asSize()} liberados vieram de ${origin.label}."
        return Tip("clean_${origin.name}", gain, when (origin) {
            Origin.DUPLICATE -> "Cópias costumam surgir ao baixar ou salvar o mesmo arquivo de novo. Antes de baixar, veja se ele já está em Arquivos."
            Origin.INSTALLER -> "Depois de instalar um aplicativo, o instalador pode ser apagado. Os da Play Store não deixam esse arquivo para trás."
            Origin.TEMP -> "Downloads interrompidos deixam restos. Quando um falhar, cancele-o no próprio aplicativo."
            Origin.MESSENGER -> "Desligue o download automático de fotos e vídeos nas configurações do aplicativo de mensagens e baixe só o que quiser guardar."
            Origin.SCREENSHOT -> "Depois de enviar ou usar uma captura, apague-a na hora. Elas se acumulam sem ninguém perceber."
            Origin.DOWNLOAD -> "O que você baixa fica guardado até ser apagado. Dê uma olhada em Downloads de vez em quando."
            Origin.VIDEO -> if (tv) "Guarde vídeos grandes em um pendrive ou veja por streaming, para não ocupar a TV." else "Gravar em 4K ocupa bem mais que em Full HD. Se não fizer falta, reduza a resolução na câmera."
            Origin.IMAGE -> if (tv) "Para mostrar fotos na TV, prefira um pendrive ou a transmissão pelo celular." else "Depois de tirar várias fotos parecidas, fique com a melhor e apague as outras no mesmo dia."
            Origin.OTHER -> "Arquivos que você quer guardar, mas quase não abre, ficam melhor em um computador ou cartão de memória."
        })
    }

    fun ownCache(freed: Long) = if (freed <= 0) null else Tip("own_cache", "${freed.asSize()} de temporários do ClearDroid foram liberados.", "Eles voltam aos poucos com o uso, e isso é normal. Não precisa repetir todo dia.")

    /** Só com ganho relevante, medido depois de uma ação escolhida pelo usuário. */
    fun ram(stopped: Int, requested: Int, gain: Long, battery: Boolean): Tip? {
        if (stopped + requested == 0 || gain < RAM_GAIN) return null
        val after = if (stopped > 0) "encerrar ${plural(stopped, "aplicativo", "aplicativos")}" else "pedir ao Android para encerrar ${plural(requested, "aplicativo", "aplicativos")}"
        return Tip("ram", "Depois de $after, há ${gain.asSize()} a mais disponíveis.",
            if (battery) "Se um deles sempre volta sozinho, limite a bateria em segundo plano nas informações do aplicativo ou desinstale-o, se não usa." else "Se um deles sempre volta sozinho e você não usa, desinstale-o.")
    }
    const val RAM_GAIN = 50_000_000L
}
