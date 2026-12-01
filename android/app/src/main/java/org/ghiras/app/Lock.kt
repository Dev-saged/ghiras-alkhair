package org.ghiras.app

// سياسة القفل منفصلة عن الشاشة: إعادة إنشاء الشاشة لا تقفل، والدخول الجديد لا يقفل، والإلغاء لا يُخرج
class LockPolicy(private val now: () -> Long = System::currentTimeMillis, private val grace: Long = Config.LOCK_GRACE_MS) {
    var enabled = false; private set
    var locked = false; private set
    private var stoppedAt = 0L
    fun load(on: Boolean) { enabled = on; locked = on }
    fun onStop() { stoppedAt = now() }
    fun onStart() { if (enabled && stoppedAt > 0 && now() - stoppedAt >= grace) locked = true }
    fun unlocked() { locked = false; stoppedAt = 0 }
    fun setEnabled(on: Boolean) { enabled = on; if (!on) locked = false }
}
