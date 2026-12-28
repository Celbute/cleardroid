package br.com.cleardroid.data.local

import br.com.cleardroid.domain.model.*
import org.json.JSONArray
import org.json.JSONObject

/** Serializa o relatório para o histórico local (org.json já faz parte do Android). */
object ReportCodec {
    fun encode(r: Report): String = JSONObject().apply {
        put("time", r.time); put("kind", r.kind.name)
        put("device", with(r.device) { JSONObject()
            .put("man", manufacturer).put("model", model).put("rel", release).put("api", api).put("abi", abi)
            .put("rt", ramTotal).put("ra", ramAvailable).put("low", lowMemory).put("st", storageTotal).put("sf", storageFree)
            .put("rem", JSONArray(removable)).put("up", uptimeDays).put("ps", powerSave)
            .also { o -> batteryTemp?.let { o.put("bt", it) }; thermal?.let { o.put("th", it) }; cpu?.let { o.put("cpu", JSONObject().put("a", it.average).put("p", it.peak).put("s", it.sustained)) } } })
        r.files?.let { f -> put("files", JSONObject()
            .put("cat", f.categories.map { JSONObject().put("c", it.category.name).put("n", it.count).put("b", it.bytes) }.arr())
            .put("lc", f.largeCount).put("lb", f.largeBytes).put("dg", f.dupGroups).put("dw", f.dupWaste).put("ac", f.apkCount).put("ab", f.apkBytes)
            .put("tc", f.tempCount).put("tb", f.tempBytes).put("dc", f.downloadsCount).put("db", f.downloadsBytes).put("oc", f.oldDownloadsCount).put("ob", f.oldDownloadsBytes)
            .put("od", f.oldDays).put("gr", JSONArray(f.growing))) }
        r.apps?.let { put("apps", JSONObject().put("n", it.total).put("u", it.usageAccess).put("l", JSONArray(it.large)).put("un", JSONArray(it.unused)).put("cb", it.cacheBytes).put("ch", JSONArray(it.cacheHeavy))) }
        put("checks", r.checks.map { JSONObject().put("n", it.name).put("s", it.status.name).put("t", it.note) }.arr())
        put("causes", r.causes.map { JSONObject().put("id", it.id).put("t", it.title).put("d", it.description).put("e", it.evidence)
            .put("l", it.level.name).put("i", it.impact).put("a", it.action).put("by", it.byApp) }.arr())
        put("recs", r.recommendations.map { JSONObject().put("id", it.id).put("p", it.problem).put("x", it.explanation).put("a", it.action)
            .put("b", it.benefit).put("r", it.risk).put("l", it.level.name).put("t", it.target.name).put("by", it.byApp)
            .also { o -> it.assessment?.let { s -> o.put("as", JSONObject().put("i", s.impact).put("s", s.safety).put("c", s.confidence.name).put("r", s.reason)) } } }.arr())
        put("score", r.score.factors.map { f -> JSONObject().put("n", f.name).put("w", f.weight).put("r", f.reason).also { o -> f.value?.let { o.put("v", it) } } }.arr())
    }.toString()

    fun decode(s: String): Report = JSONObject(s).run {
        Report(getLong("time"), ScanKind.valueOf(getString("kind")),
            getJSONObject("device").run { DeviceInfo(getString("man"), getString("model"), getString("rel"), getInt("api"), getString("abi"),
                getLong("rt"), getLong("ra"), getBoolean("low"), getLong("st"), getLong("sf"), getJSONArray("rem").strings(), getInt("up"), getBoolean("ps"),
                if (has("bt")) getDouble("bt") else null, if (has("th")) getInt("th") else null, optJSONObject("cpu")?.run { Cpu(getInt("a"), getInt("p"), getBoolean("s")) }) },
            optJSONObject("files")?.run { FileSummary(getJSONArray("cat").objects { CategoryTotal(Category.valueOf(getString("c")), getInt("n"), getLong("b")) },
                getInt("lc"), getLong("lb"), getInt("dg"), getLong("dw"), getInt("ac"), getLong("ab"), getInt("tc"), getLong("tb"), getInt("dc"), getLong("db"), getInt("oc"), getLong("ob"),
                optInt("od", Limits.OLD_DAYS), optJSONArray("gr")?.strings().orEmpty()) },
            optJSONObject("apps")?.run { AppSummary(getInt("n"), getBoolean("u"), getJSONArray("l").strings(), getJSONArray("un").strings(), optLong("cb"), optJSONArray("ch")?.strings().orEmpty()) },
            getJSONArray("checks").objects { Check(getString("n"), CheckStatus.valueOf(getString("s")), getString("t")) },
            getJSONArray("causes").objects { Cause(getString("id"), getString("t"), getString("d"), getString("e"), Level.valueOf(getString("l")), getString("i"), getString("a"), getBoolean("by")) },
            getJSONArray("recs").objects { Recommendation(getString("id"), getString("p"), getString("x"), getString("a"), getString("b"), getString("r"), Level.valueOf(getString("l")), Destination.valueOf(getString("t")), getBoolean("by"),
                optJSONObject("as")?.run { Assessment(getInt("i"), getInt("s"), Confidence.valueOf(getString("c")), getString("r")) }) },
            Score(getJSONArray("score").objects { ScoreFactor(getString("n"), getInt("w"), if (has("v")) getInt("v") else null, getString("r")) }))
    }

    private fun List<JSONObject>.arr() = JSONArray().also { a -> forEach { a.put(it) } }
    private fun JSONArray.strings() = List(length()) { getString(it) }
    private fun <T> JSONArray.objects(f: JSONObject.() -> T) = List(length()) { getJSONObject(it).f() }
}
