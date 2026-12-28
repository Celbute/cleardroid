package br.com.cleardroid

import br.com.cleardroid.analyzer.files.DuplicateFinder
import br.com.cleardroid.analyzer.files.FileIdentity
import br.com.cleardroid.analyzer.apps.Usage
import br.com.cleardroid.cleaner.*
import br.com.cleardroid.data.local.ReportCodec
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

private fun file(id: Long, size: Long = 100, selected: Boolean = true, dup: String? = null, path: String = "/storage/emulated/0/Download/f$id.bin", source: Source = Source.MEDIASTORE) =
    FileItem(id, "content://f/$id", source, path.substringAfterLast('/'), "", path, FileIdentity.normalize(path), size, id * 10_000, Category.OTHER, selected = selected, dupGroup = dup, staged = false)

private fun device(free: Long = 50, ram: Long = 50, low: Boolean = false, api: Int = 34) =
    DeviceInfo("Marca", "Modelo", "14", api, "arm64-v8a", 4_000_000_000, 40_000_000 * ram, low, 100_000_000_000, 1_000_000_000 * free, emptyList(), 0, false)

private class FakeGateway(items: List<FileItem>, val consent: Boolean? = null, val broken: Set<Long> = emptySet()) : DeletionGateway {
    val disk = items.associate { it.id to it.size }.toMutableMap()
    val touched = mutableListOf<Long>()
    override suspend fun probe(item: FileItem) = disk[item.id]?.let { Probe.Exists(it) } ?: Probe.Missing
    override fun needsConsent(item: FileItem) = consent != null
    override suspend fun requestConsent(items: List<FileItem>) = consent!!.also { if (it) items.forEach { i -> delete(i) } }
    override suspend fun delete(item: FileItem): String? { touched += item.id; return if (item.id in broken) "em uso" else { disk.remove(item.id); null } }
}

class CleaningEngineTest {
    private suspend fun run(g: FakeGateway, items: List<FileItem>, kept: List<FileItem> = emptyList()): Map<Long, ItemStatus> {
        val out = mutableMapOf<Long, ItemStatus>()
        CleaningEngine(g) { kept }.clean(items) { out[it.item.id] = it.status }
        return out
    }

    @Test fun `remove somente o que foi selecionado`() = runTest {
        val items = listOf(file(1), file(2, selected = false)); val g = FakeGateway(items)
        assertEquals(mapOf(1L to ItemStatus.REMOVED, 2L to ItemStatus.SKIPPED), run(g, items))
        assertEquals(listOf(1L), g.touched)
    }
    @Test fun `falha de exclusao nunca vira sucesso`() = runTest {
        val items = listOf(file(1)); assertEquals(ItemStatus.FAILED, run(FakeGateway(items, broken = setOf(1)), items)[1])
    }
    @Test fun `recusa na janela do sistema mantem o arquivo`() = runTest {
        val items = listOf(file(1)); val g = FakeGateway(items, consent = false)
        assertEquals(ItemStatus.SKIPPED, run(g, items)[1]); assertTrue(1L in g.disk)
    }
    @Test fun `aprovacao do sistema ainda e conferida`() = runTest {
        val items = listOf(file(1), file(2)); val r = run(FakeGateway(items, consent = true, broken = setOf(2)), items)
        assertEquals(ItemStatus.REMOVED, r[1]); assertEquals(ItemStatus.FAILED, r[2])
    }
    @Test fun `arquivo alterado depois da analise e ignorado`() = runTest {
        val g = FakeGateway(listOf(file(1, size = 999))); assertEquals(ItemStatus.SKIPPED, run(g, listOf(file(1)))[1]); assertTrue(g.touched.isEmpty())
    }
    @Test fun `duplicado so sai se outra copia existir`() = runTest {
        val a = file(1, dup = "h"); val b = file(2, selected = false, dup = "h")
        assertEquals(ItemStatus.REMOVED, run(FakeGateway(listOf(a, b)), listOf(a), listOf(b))[1])
        assertEquals(ItemStatus.SKIPPED, run(FakeGateway(listOf(a)), listOf(a), listOf(b))[1])
    }
    @Test fun `itens protegidos nunca sao tocados`() = runTest {
        val items = listOf(file(1, path = "/storage/emulated/0/Android/data/x/a.bin"), file(2, path = "/data/system/a.bin"), file(3, path = "/storage/emulated/0/msgstore.db.crypt14"))
        val g = FakeGateway(items)
        assertTrue(run(g, items).values.all { it == ItemStatus.SKIPPED }); assertTrue(g.touched.isEmpty())
    }
}

class AnalysisTest {
    @Test fun `duplicados exigem conteudo identico`() = runTest {
        val data = mapOf(1L to ByteArray(100) { 1 }, 2L to ByteArray(100) { 1 }, 3L to ByteArray(100) { 2 })
        val groups = DuplicateFinder { data[it.id]!!.inputStream() }.group(listOf(file(1), file(2), file(3)))
        assertEquals(listOf(listOf(1L, 2L)), groups.values.map { g -> g.map { it.id } })
    }
    @Test fun `diferenca no final do arquivo e percebida`() = runTest {
        val a = ByteArray(200_000); val b = a.copyOf().also { it[199_999] = 1 }
        assertTrue(DuplicateFinder { (if (it.id == 1L) a else b).inputStream() }.group(listOf(file(1, 200_000), file(2, 200_000))).isEmpty())
    }
    @Test fun `mesmo arquivo por dois caminhos nao e duplicado`() = runTest {
        val a = file(1, path = "/sdcard/Download/a.bin"); val b = file(2, path = "/storage/emulated/0/Download/a.bin")
        assertTrue(DuplicateFinder { ByteArray(100).inputStream() }.group(listOf(a, b)).isEmpty())
        val c = file(1, path = "/storage/extSdCard/a.bin"); val d = file(1, path = "/storage/AAAA-BBBB/a.bin", source = Source.SAF).copy(id = 2)
        assertTrue(DuplicateFinder { ByteArray(100).inputStream() }.group(listOf(c, d)).isEmpty())
    }
    @Test fun `identidade de documentos`() {
        val p = FileIdentity.pathFromDocument("com.android.externalstorage.documents", "primary:Download/A.bin")!!
        assertEquals(FileIdentity.normalize("/sdcard/Download/a.bin"), FileIdentity.normalize(p)); assertTrue(FileIdentity.isDownloads(p))
        assertNull(FileIdentity.pathFromDocument("com.android.providers.downloads.documents", "msf:12"))
    }
    @Test fun `classificacao`() {
        assertEquals(Category.APK, FileClassifier.classify("app.apk", null)); assertEquals(Category.TEMP, FileClassifier.classify("x.crdownload", null))
        assertEquals(Category.IMAGE, FileClassifier.classify("sem_ext", "image/jpeg")); assertEquals(Category.DOCUMENT, FileClassifier.classify("a.PDF", null))
    }
    @Test fun `causas por gravidade`() {
        assertEquals(Level.CRITICAL, CauseEngine.analyze(device(free = 3), null, null).first { it.id == "storage" }.level)
        assertEquals(Level.ATTENTION, CauseEngine.analyze(device(free = 20), null, null).first { it.id == "storage" }.level)
        assertTrue(CauseEngine.analyze(device(), null, null).isEmpty())
    }
    @Test fun `arquivo grande ou antigo nao conta como recuperavel`() {
        assertEquals(0, FileSummary(largeCount = 9, largeBytes = 9_000_000_000, oldDownloadsCount = 5, oldDownloadsBytes = 5_000).recoverable)
    }
    @Test fun `pontuacao ignora dimensoes nao avaliadas`() {
        val s = ScoreCalculator.calculate(device(), null, null)
        assertEquals(100, s.total); assertEquals(2, s.factors.count { it.value == null })
        assertTrue(ScoreCalculator.calculate(device(free = 5, ram = 5, low = true), null, null).total == 0)
    }
    @Test fun `relatorio sobrevive ao historico`() {
        val d = device(free = 4, low = true).copy(batteryTemp = 44.5, thermal = 2, cpu = Cpu(90, 99, true)); val f = FileSummary(listOf(CategoryTotal(Category.APK, 2, 5_000)), dupGroups = 1, dupWaste = 7, apkCount = 2, apkBytes = 5_000, oldDays = 180, growing = listOf("Pasta (+1 GB)"))
        val a = AppSummary(3, true, listOf("Grande"), listOf("Parado"), 900_000_000, listOf("Pesado")); val c = CauseEngine.analyze(d, f, a)
        val r = Report(1, ScanKind.FULL, d, f, a, listOf(Check("x", CheckStatus.LIMITED, "y")), c, RecommendationEngine.build(d, f, a, c), ScoreCalculator.calculate(d, null, a))
        assertEquals(r, ReportCodec.decode(ReportCodec.encode(r)))
    }
    @Test fun `limites de ocupacao`() {
        val l = StorageLimits()
        assertEquals(listOf(Level.INFO, Level.ATTENTION, Level.ATTENTION, Level.CRITICAL), listOf(26L, 25L, 11L, 10L).map { l.level(device(free = it)) })
        assertEquals(Level.CRITICAL, l.level(device().copy(storageTotal = 800_000_000, storageFree = 400_000_000))) // poucos bytes livres
        assertEquals(Level.INFO, StorageLimits(80, 95).level(device(free = 21)))
    }
    @Test fun `relatorio da versao anterior ainda abre`() {
        val d = device(); val r = Report(1, ScanKind.FULL, d, FileSummary(), AppSummary(1, false), emptyList(), emptyList(), emptyList(), ScoreCalculator.calculate(d, null, null))
        val old = org.json.JSONObject(ReportCodec.encode(r)).apply { getJSONObject("files").apply { remove("od"); remove("gr") }; getJSONObject("apps").apply { remove("cb"); remove("ch") } }
        assertEquals(r, ReportCodec.decode(old.toString()))
    }
    @Test fun `crescimento compara so pastas presentes nas duas analises`() {
        val now = listOf(FolderTotal("a", 1, 500_000_000), FolderTotal("nova", 1, 900_000_000), FolderTotal("b", 1, 150_000_000), FolderTotal("c", 1, 5_100_000_000))
        assertEquals(listOf("a"), GrowthDetector.detect(mapOf("a" to 100_000_000L, "b" to 100_000_000L, "c" to 5_000_000_000L), now).map { it.first.location })
    }
    @Test fun `frequencia de uso`() {
        val now = 100 * Limits.DAY_MS
        assertEquals(listOf(Usage.NONE, Usage.FREQUENT, Usage.OCCASIONAL, Usage.RARE), listOf(Usage.of(0, 0, now), Usage.of(now, 5, now), Usage.of(now - 9 * Limits.DAY_MS, 0, now), Usage.of(now - 40 * Limits.DAY_MS, 0, now)))
    }
    @Test fun `tamanhos`() { assertEquals("999 B", 999L.asSize()); assertEquals("1,5 GB", 1_500_000_000L.asSize()); assertEquals("1,0 GB", 999_900_000L.asSize()) }
}

class RiskEngineTest {
    private val now = 1_000 * Limits.DAY_MS
    private fun item(id: Long, name: String, c: Category, days: Long = 30, dup: String? = null, dir: String = "Download", size: Long = 5_000_000) =
        file(id, size, false, dup, "/storage/emulated/0/$dir/$name").copy(category = c, modified = now - days * Limits.DAY_MS, inDownloads = dir == "Download")
    private fun assess(i: FileItem) = RiskEngine.assess(i, now, 50.0)
    private fun safest(vararg i: FileItem) = RiskEngine.safest(i.toList(), now).map { it.id }

    @Test fun `arquivos pessoais e desconhecidos nunca sao sugeridos por idade ou tamanho`() {
        val items = Category.entries.filter { it != Category.TEMP }.mapIndexed { n, c -> item(n + 1L, "x", c, days = 900, size = 9_000_000_000) }
        assertTrue(RiskEngine.safest(items, now).isEmpty())
        assertTrue(assess(item(1, "a.pdf", Category.DOCUMENT)).safety < 40); assertTrue(assess(item(1, "a.xyz", Category.OTHER)).safety < 40)
    }
    @Test fun `extensao sozinha nao basta para temporario`() {
        assertEquals(Confidence.LOW, assess(item(1, "x.tmp", Category.TEMP, dir = "Projetos")).confidence)
        assertEquals(listOf(1L), safest(item(1, "x.tmp", Category.TEMP), item(2, "x.tmp", Category.TEMP, dir = "Projetos"), item(3, "v.crdownload", Category.TEMP, days = 2)))
    }
    @Test fun `temporario sem data ou com data futura nao e sugerido`() {
        assertTrue(safest(item(1, "x.tmp", Category.TEMP).copy(modified = 0), item(2, "y.tmp", Category.TEMP, days = -5)).isEmpty())
    }
    @Test fun `duplicados mantem a copia mais antiga`() {
        assertEquals(listOf(1L, 3L), safest(item(1, "a.jpg", Category.IMAGE, 5, "h"), item(2, "b.jpg", Category.IMAGE, 50, "h"), item(3, "c.jpg", Category.IMAGE, 9, "h")))
        assertTrue(safest(item(1, "a.jpg", Category.IMAGE, dup = "h")).isEmpty())
    }
    @Test fun `temporarios duplicados tambem mantem uma copia`() {
        assertEquals(listOf(2L), safest(item(1, "a.tmp", Category.TEMP, 50, "h"), item(2, "b.tmp", Category.TEMP, 40, "h")))
    }
    @Test fun `grupo com copia em aplicativo de mensagem fica de fora`() {
        assertTrue(safest(item(1, "a.jpg", Category.IMAGE, 5, "h"), item(2, "b.jpg", Category.IMAGE, 50, "h", "WhatsApp/Media")).isEmpty())
    }
    @Test fun `itens protegidos tem seguranca zero`() = assertEquals(0, assess(item(1, "msgstore.db.crypt14", Category.TEMP, dup = "h")).safety)
    @Test fun `impacto cresce com tamanho e ocupacao`() {
        assertEquals(0, RiskEngine.impact(500_000, 95.0)); assertEquals(100, RiskEngine.impact(8_000_000_000, 95.0))
        assertTrue(RiskEngine.impact(100_000_000, 50.0) < RiskEngine.impact(2_000_000_000, 50.0)); assertTrue(RiskEngine.impact(100_000_000, 50.0) < RiskEngine.impact(100_000_000, 80.0))
    }
    @Test fun `pastas vazias protegidas`() {
        val ok = listOf("/storage/emulated/0/Download/Velha", "/storage/AAAA-BBBB/Fotos/2019")
        val no = listOf("/storage/emulated/0/Music", "/storage/emulated/0/Android/media/x", "/storage/emulated/0/WhatsApp/Media/Vazia", "/storage/emulated/0/Fotos/.thumb", "/data/a/b/c", "/storage/AAAA-BBBB/DCIM")
        assertTrue(ok.all(ProtectionPolicy::canRemoveEmptyDir)); assertTrue(no.none(ProtectionPolicy::canRemoveEmptyDir))
    }
}

class RamRulesTest {
    private val now = 100 * Limits.DAY_MS
    private fun ram(available: Long, low: Boolean = false, total: Long = 4_000) = Ram(now, total, available, 300, low)
    private fun sample(minutesAgo: Long, available: Long) = RamSample(now - minutesAgo * 60_000, 4_000, available, false)
    private fun titles(r: Ram, storage: Level = Level.INFO, own: Long = 0, samples: List<RamSample> = emptyList(), days: Int = 0, free: List<String> = emptyList()) =
        RamRules.findings(r, 15, samples, storage, days, free, own)

    @Test fun `pressao segue o Android e o limite escolhido`() {
        assertEquals(Pressure.HIGH, RamRules.pressure(ram(3_000, low = true), 15)); assertEquals(Pressure.MODERATE, RamRules.pressure(ram(599), 15))
        assertEquals(Pressure.NORMAL, RamRules.pressure(ram(600), 15)); assertEquals(Pressure.NORMAL, RamRules.pressure(ram(0, total = 0), 15))
        for (gb in listOf(2L, 3L, 4L, 6L, 12L)) { val t = gb * 1_000_000_000; assertEquals(Pressure.NORMAL, RamRules.pressure(t, t / 4, false, 15)); assertEquals(Pressure.MODERATE, RamRules.pressure(t, t / 10, false, 15)) }
    }
    @Test fun `percentuais`() { assertEquals(65.0, Ram(0, 8_000, 2_800, 0, false).usedPct, 0.01); assertEquals(0.0, Ram(0, 0, 0, 0, false).usedPct, 0.0) }
    @Test fun `alerta recorrente exige varias medicoes baixas nas ultimas 24 horas`() {
        assertNull(RamRules.alert(ram(2_000), List(5) { sample(it * 30L, 100) }, 15))
        assertEquals(RamAlert.LOW, RamRules.alert(ram(100), listOf(sample(10, 100), sample(40, 100)), 15))
        assertEquals(RamAlert.RECURRING, RamRules.alert(ram(100), listOf(sample(10, 100), sample(40, 100), sample(70, 100), sample(100, 3_000)), 15))
        assertEquals(RamAlert.LOW, RamRules.alert(ram(100), List(3) { sample(3_000 + it * 30L, 100) }, 15))
    }
    @Test fun `memoria normal nao sugere encerrar nem reiniciar`() {
        val f = titles(ram(2_000), days = 60)
        assertEquals(1, f.size); assertNull(f[0].target); assertEquals(Level.INFO, f[0].level)
    }
    @Test fun `separa armazenamento, memoria e consumo proprio`() {
        assertEquals(listOf(null, RamTarget.STORAGE), titles(ram(2_000), Level.CRITICAL).map { it.target })
        assertTrue(titles(ram(2_000), own = 400_000_000).any { "ClearDroid" in it.title })
        assertTrue(titles(ram(100, low = true), days = 9).any { it.target == RamTarget.RESTART })
        assertEquals(Level.INFO, titles(ram(2_000), free = listOf("Relógio")).last().level)
    }
}

class AppFoldersTest {
    private val wa = AppScope("com.whatsapp", "WhatsApp")
    private fun dirs(l: String) = AppScope.dirs(l)
    private fun total(l: String, n: Int = 1, b: Long = 10) = FolderTotal(l, n, b)

    @Test fun `reconhece as pastas do aplicativo`() {
        listOf("Interno › Android › media › com.whatsapp › WhatsApp › Media › WhatsApp Images", "Interno › WhatsApp › Media", "Interno › Pictures › WhatsApp", "Cartão ou outro volume › WhatsApp").forEach { assertTrue(it, wa.owns(dirs(it))) }
        listOf("Interno › Android › media › com.whatsapp.w4b › X", "Interno › WhatsApp Business", "Interno › Pictures", "Interno", "Interno › Trabalho › WhatsApp").forEach { assertFalse(it, wa.owns(dirs(it))) }
    }
    @Test fun `nome generico nao toma posse de pastas do usuario`() {
        for (n in listOf("Camera", "Música", "Downloads", "Pictures", "Go")) assertEquals(n, 1, AppScope("a.b", n).roots.size)
    }
    @Test fun `caminho ate a pasta`() { assertTrue(wa.onRoute(dirs("Interno › Android"))); assertTrue(wa.onRoute(emptyList())); assertTrue(wa.onRoute(dirs("Interno › DCIM"))); assertFalse(wa.onRoute(dirs("Interno › DCIM › Camera"))); assertFalse(wa.onRoute(dirs("Interno › Trabalho"))) }
    @Test fun `consulta escapa curingas e casa os argumentos`() {
        val (sql, args) = AppScope("com.meu_app", "Meu 100%").where
        assertEquals(sql.count { it == '?' }, args.size); assertEquals("com.meu_app", args.last()); assertTrue(args.any { "meu\\_app" in it }); assertTrue(args.any { "100\\%" in it })
    }
    @Test fun `navegacao pula niveis unicos`() {
        val m = "Interno › Android › media › com.whatsapp › WhatsApp › Media"
        val rows = listOf(total("$m › WhatsApp Images", 3, 300), total("$m › WhatsApp Images › Sent", 1, 50), total("$m › WhatsApp Video", 1, 900))
        val root = FolderTree.at(rows, null)
        assertEquals(m, root.base); assertEquals(listOf("WhatsApp Video", "WhatsApp Images"), root.children.map { it.label })
        assertEquals(4, root.children[1].count); assertEquals(350L, root.children[1].bytes)
        assertEquals(listOf("Sent"), FolderTree.at(rows, "$m › WhatsApp Images").children.map { it.label })
    }
    @Test fun `navegacao com uma pasta, nenhuma ou dois volumes`() {
        assertEquals("Interno › DCIM", FolderTree.at(listOf(total("Interno › DCIM")), null).base)
        assertEquals(FolderTree.Node(null, emptyList()), FolderTree.at(emptyList(), null))
        assertEquals(2, FolderTree.at(listOf(total("Interno › X"), total("Cartão ou outro volume › X")), null).children.size)
    }
    @Test fun `modo de desempenho se adapta a memoria`() {
        for (gb in listOf(1L, 2L)) assertEquals(Tuning.ECONOMY, Tuning.of(Performance.AUTO, gb * 1_000_000_000, false))
        for (gb in listOf(3L, 4L, 8L)) assertEquals(Tuning.NORMAL, Tuning.of(Performance.AUTO, gb * 1_000_000_000, false))
        assertEquals(Tuning.ECONOMY, Tuning.of(Performance.AUTO, 8_000_000_000, true)); assertTrue(Tuning.of(Performance.FULL, 1, true).minDuplicate < Tuning.NORMAL.minDuplicate)
    }
}

class TipsTest {
    private fun at(location: String, c: Category = Category.VIDEO, dup: String? = null) = file(1, dup = dup).copy(location = location, category = c)

    @Test fun `origem segue a causa mais especifica`() {
        assertEquals(Origin.DUPLICATE, Origin.of(at("Interno › WhatsApp › Media", dup = "g")))
        assertEquals(Origin.MESSENGER, Origin.of(at("Interno › Android › media › com.whatsapp › WhatsApp › Media")))
        assertEquals(Origin.SCREENSHOT, Origin.of(at("Interno › Pictures › Screenshots", Category.IMAGE)))
        assertEquals(Origin.INSTALLER, Origin.of(at("Interno › Download", Category.APK)))
        assertEquals(Origin.VIDEO, Origin.of(at("Interno › DCIM › Camera")))
    }
    @Test fun `sem melhoria medida nao ha dica`() {
        assertNull(Tips.cleaning(Origin.VIDEO, 0, 0, false)); assertNull(Tips.cleaning(null, 10, 10, false))
        assertNull(Tips.ownCache(0)); assertNull(Tips.ram(0, 0, 900_000_000, true)); assertNull(Tips.ram(2, 0, 49_000_000, true))
    }
    @Test fun `dica informa so a parte medida`() {
        assertTrue(Tips.cleaning(Origin.DUPLICATE, 60_000_000, 80_000_000, false)!!.gain.startsWith("60 MB dos 80 MB liberados"))
        assertTrue(Tips.cleaning(Origin.DUPLICATE, 80_000_000, 80_000_000, false)!!.gain.startsWith("Tudo o que foi liberado"))
        assertTrue("4K" !in Tips.cleaning(Origin.VIDEO, 1, 1, true)!!.advice)
        assertTrue(Tips.ram(0, 2, 90_000_000, false)!!.gain.startsWith("Depois de pedir ao Android"))
    }
}
