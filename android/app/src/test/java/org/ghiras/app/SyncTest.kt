package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.ghiras.app.core.Crypto
import org.ghiras.app.data.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import org.ghiras.app.FakeCloud.Companion.count
import org.ghiras.app.FakeCloud.Companion.row

// محرك المزامنة والمجلد والتحديث أمام خادم محلي يحاكي الـWorker وFirestore وأعطالهما
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = Application::class)
class SyncTest {
    private lateinit var srv: FakeCloud; private lateinit var c: Cloud
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>(); private val file get() = srv.file; private val commits get() = srv.commits; private val puts get() = srv.puts
    @Before fun up() { Folder.root(ctx).deleteRecursively(); srv = FakeCloud(); c = Cloud(ctx, srv.endpoints, MemSecrets().apply { put("session", FakeCloud.session()) }); assertTrue(c.restore()) }
    @After fun stop() { srv.stop() }
    private fun go(manual: Boolean = false) = runBlocking { c.sync(manual) }
    private fun donor(n: String) = c.repo.save("donors", mapOf("name" to n, "kind" to "individual", "active" to 1))
    private fun photo(id: String) { c.store.put("media", JSONObject().put("id", id).put("orphanId", "o1").put("kind", "portrait").put("_hlc", c.clock.now())); c.mediaFile(id).writeBytes(byteArrayOf(9)); c.store.enqueue("media", id, "o1", c.clock.now()) }

    @Test fun rejectedRecordIsIsolatedAndTheRestArrives() {
        (1..9).forEach { donor("متبرع $it") }; donor("مرفوض"); (1..9).forEach { donor("كافل $it") }; go()
        assertEquals("ok", c.state.value.status); assertEquals(1, c.state.value.blocked); assertEquals(1, c.blockedItems().size); assertFalse("لا يُعاد للأبد", c.state.value.unfinished)
        val sent = commits.joinToString(); assertTrue((1..9).all { "متبرع $it" in sent && "كافل $it" in sent })
        val n = commits.size; donor("بعد الرفض"); go(); assertTrue(commits.size > n && "بعد الرفض" in commits.last { "donors" in it })
    }
    @Test fun expiredServerSessionRenewsForPhotos() { photo("p1:portrait"); go(); assertEquals(listOf("p1:portrait"), puts.toList()); assertEquals(1, srv.logins); assertEquals(0, c.store.pending()); assertEquals("ok", c.state.value.status) }
    @Test fun badPhotoDoesNotStopOthersOrData() { photo("a:portrait"); photo("bad:portrait"); photo("z:portrait"); donor("سليم"); go(); assertEquals(setOf("a:portrait", "z:portrait"), puts.toSet()); assertEquals(1, c.state.value.blocked); assertTrue("سليم" in commits.joinToString()) }
    @Test fun failedCollectionIsReportedThenRecovered() {
        srv.pulse = JSONObject().put("donors", count(1)).put("projects", count(1)); srv.docs = hashMapOf("donors" to JSONArray().put(row("donors", "d9", JSONObject().put("id", "d9").put("name", "من السحابة").put("_hlc", "1"))), "projects" to JSONArray().put(row("projects", "j1", JSONObject().put("id", "j1").put("name", "بئر").put("_hlc", "1"))))
        srv.fail = hashMapOf("projects" to 500); go(); assertEquals("partial", c.state.value.status); assertTrue(c.state.value.unfinished); assertNotNull(c.store.get("donors", "d9")); assertNull(c.store.get("projects", "j1"))
        srv.fail = HashMap(); go(); assertEquals("ok", c.state.value.status); assertNotNull(c.store.get("projects", "j1"))
    }
    @Test fun photosArriveAfterDataWithoutBlocking() {
        srv.pulse = JSONObject().put("mediaIdx", count(1)); srv.docs = hashMapOf("mediaIdx" to JSONArray().put(row("mediaIdx", "m1:portrait", JSONObject().put("id", "m1:portrait").put("orphanId", "o1").put("kind", "portrait").put("r2", 1).put("n", -1).put("_hlc", "1"))))
        go(); assertEquals("ok", c.state.value.status); assertEquals(0, c.state.value.photosLeft); assertArrayEquals(byteArrayOf(1, 2, 3), c.mediaFile("m1:portrait").readBytes())
    }
    @Test fun serverDownKeepsEverythingAndResumes() { donor("ينتظر"); srv.down = true; go(); assertTrue(c.state.value.unfinished); assertEquals(1, c.store.pending()); assertEquals(0, c.state.value.blocked); srv.down = false; go(); assertEquals(0, c.store.pending()); assertEquals("ok", c.state.value.status) }
    @Test fun offlineIsNotAnError() { donor("دون اتصال"); srv.stop(); go(); assertEquals("offline", c.state.value.status); assertEquals(1, c.store.pending()) }

    @Test fun pendingFolderFillsOfflineAndEmptiesAfterSync() {
        val v = Vault(ctx, c); donor("محفوظ على الهاتف"); v.mirror(); val dir = Folder.dir(ctx, Folder.Kind.Pending); val f = dir.listFiles()!!.single { it.name.endsWith(".ghiras") }
        assertFalse("مشفّر", "محفوظ" in String(f.readBytes())); go(); v.mirror(); assertEquals(emptyList<String>(), dir.listFiles()!!.map { it.name })
    }
    @Test fun backupRestoresOnAnotherPhoneAndNeverOverwritesNewer() {
        val a = donor("الاسم القديم"); val v = Vault(ctx, c); val f = v.backup(); val bytes = f.readBytes()
        c.repo.save("donors", mapOf("name" to "الاسم الأحدث"), a.getString("id")); go(); v.restore(bytes); assertEquals("الاسم الأحدث", c.store.get("donors", a.getString("id"))!!.getString("name")); assertEquals("لا يُرسل القديم", 0, c.store.pending())
        c.store.wipe(); val r = v.restore(bytes); assertTrue(r.added > 0); assertEquals(1, r.queued); assertEquals("الاسم القديم", c.store.get("donors", a.getString("id"))!!.getString("name"))
        assertTrue(runCatching { v.restore(bytes.copyOf(bytes.size - 3)) }.isFailure); assertTrue(runCatching { v.restore("ملف آخر".toByteArray()) }.isFailure)
    }
    @Test fun dailyBackupKeepsThree() { donor("س"); val d = Folder.dir(ctx, Folder.Kind.Backup); listOf("2026-01-01", "2026-01-02", "2026-01-03", "2026-01-04").forEach { File(d, "نسخة $it.ghiras").writeText("x") }; Vault(ctx, c).backup(); assertEquals(3, d.listFiles()!!.size); assertFalse(File(d, "نسخة 2026-01-02.ghiras").exists()) }

    private fun rel(sha: String) = Release("99.0.0", "${srv.base}/app.apk", sha, file.size.toLong(), listOf("جديد"), "")
    private val sha get() = Crypto.hex(java.security.MessageDigest.getInstance("SHA-256").digest(file))
    @Test fun updateResumesFromWhereItStoppedAndRejectsForeignApk() {
        val up = Updater(ctx); up.init(); up.state.value = UpState(UpPhase.Found, rel(sha), 0, file.size.toLong()); val dir = Folder.dir(ctx, Folder.Kind.Updates); File(dir, "ghiras-alkhair-99.0.0.apk.part").writeBytes(file.copyOf(120_000))
        val e = runCatching { up.fetch({ false }) { _, _ -> } }.exceptionOrNull(); assertEquals(listOf("bytes=120000-"), srv.ranges.toList()); assertTrue("بصمة صحيحة وتوقيع غريب: $e", e is SecurityException); assertEquals("لا يبقى ملف غير موثوق", 0, dir.listFiles()!!.size)
    }
    @Test fun corruptUpdateIsDeleted() { val up = Updater(ctx); up.init(); up.state.value = UpState(UpPhase.Found, rel("00"), 0, file.size.toLong()); assertTrue(runCatching { up.fetch({ false }) { _, _ -> } }.exceptionOrNull() is IllegalStateException); assertEquals(emptyList<String>(), Folder.dir(ctx, Folder.Kind.Updates).listFiles()!!.map { it.name }) }
    @Test fun oldInstallersAreRemovedAfterUpdate() { val d = Folder.dir(ctx, Folder.Kind.Updates); File(d, "ghiras-alkhair-1.0.0.apk").writeText("x"); File(d, "ghiras-alkhair-99.0.0.apk").writeText("x"); Updater(ctx).cleanup(); assertEquals(listOf("ghiras-alkhair-99.0.0.apk"), d.listFiles()!!.map { it.name }) }
}
