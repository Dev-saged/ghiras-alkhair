package org.ghiras.app

import android.os.Looper
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config as RConfig
import java.io.File
import java.nio.file.Files as NFiles
import java.util.Base64
import java.util.UUID

class LockPolicyTest {
    private var t = 1_000L
    private fun policy() = LockPolicy({ t }, 300_000L)

    @Test fun offByDefaultNeverLocks() { val p = policy(); p.load(false); p.onStop(); t += 3_600_000; p.onStart(); assertFalse(p.locked) }
    @Test fun shortAbsenceDoesNotLock() { val p = policy(); p.load(true); p.unlocked(); p.onStop(); t += 60_000; p.onStart(); assertFalse(p.locked) }
    @Test fun longAbsenceLocks() { val p = policy(); p.load(true); p.unlocked(); p.onStop(); t += 300_000; p.onStart(); assertTrue(p.locked) }
    @Test fun startWithoutStopDoesNotLock() { val p = policy(); p.load(true); p.unlocked(); t += 9_999_999; p.onStart(); assertFalse(p.locked) }
    @Test fun disablingClearsLock() { val p = policy(); p.load(true); assertTrue(p.locked); p.setEnabled(false); assertFalse(p.locked) }
    @Test fun enablingDoesNotLockImmediately() { val p = policy(); p.load(false); p.setEnabled(true); assertFalse(p.locked) }
}

class ShellDocTest {
    @Test fun liveNeedsBridge() {
        val pad = "x".repeat(20_000)
        assertTrue(Shell.usable("$pad globalThis.GhirasNative".toByteArray()))
        assertFalse(Shell.usable(pad.toByteArray())); assertFalse(Shell.usable("GhirasNative".toByteArray())); assertFalse(Shell.usable(null))
    }
}

class IncomingTest {
    private val dir = NFiles.createTempDirectory("in").toFile()
    private val b64 = { s: String -> Base64.getEncoder().encodeToString(s.toByteArray()) }

    @Test fun assemblesChunksInOrder() {
        val inc = Incoming(dir); val id = UUID.randomUUID().toString()
        inc.chunk(id, 0, 2, b64("مرحبا ")); inc.chunk(id, 1, 2, b64("بالعالم"))
        val f = inc.take(id, "تقرير.pdf"); assertEquals("مرحبا بالعالم", f.readText()); assertEquals("تقرير.pdf", f.name)
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsOutOfOrder() { val inc = Incoming(dir); val id = UUID.randomUUID().toString(); inc.chunk(id, 1, 2, b64("x")) }
    @Test(expected = IllegalArgumentException::class) fun rejectsBadId() { Incoming(dir).chunk("../../etc", 0, 1, b64("x")) }
    @Test(expected = IllegalArgumentException::class) fun rejectsUnknownTake() { Incoming(dir).take(UUID.randomUUID().toString(), "a") }
    @Test fun namesCannotEscape() {
        for (n in listOf("..", "../../x", "a/b\\c", "   ", "\u0000")) { val s = Incoming.safeName(n); assertFalse(s, s.contains('/') || s.contains('\\') || s.startsWith(".")); assertTrue(s.isNotBlank()); assertEquals(dir, File(dir, s).parentFile) }
    }
}

@RunWith(RobolectricTestRunner::class)
@RConfig(sdk = [34], application = App::class)
class MainActivityTest {
    @Test fun recreationNeverLocksOrFinishes() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        c.recreate(); shadowOf(Looper.getMainLooper()).idle()
        assertFalse(c.get().isFinishing); assertFalse((c.get().application as App).lock.locked)
    }
    @Test fun lockedStateKeepsAppOpen() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup(); val app = c.get().application as App
        app.lock.load(true)
        c.pause().stop().start().resume(); shadowOf(Looper.getMainLooper()).idle()
        assertFalse(c.get().isFinishing)
        app.setLock(false); c.pause().resume()
        assertFalse(app.lock.locked)
    }
    @Test fun loadsSiteInWebView() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertEquals(org.ghiras.app.Config.SITE, shadowOf(a.web).lastLoadedUrl)
        assertEquals(View.VISIBLE, a.web.visibility)
    }
}
