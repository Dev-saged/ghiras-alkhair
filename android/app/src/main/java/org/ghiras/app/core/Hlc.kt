package org.ghiras.app.core

// الساعة المنطقية الهجينة: <ms base36 pad9>.<عدّاد base36 pad4>.<عقدة>؛ تُقارن نصياً
class Hlc(val node: String, last: String = "") {
    private var l = 0L; private var c = 0L
    init { if (last.isNotEmpty()) { val p = last.split("."); l = p.getOrNull(0)?.toLongOrNull(36) ?: 0; c = p.getOrNull(1)?.toLongOrNull(36) ?: 0 } }
    private fun enc() = "${l.toString(36).padStart(9, '0')}.${c.toString(36).padStart(4, '0')}.$node"
    @Synchronized fun now(): String { val pt = System.currentTimeMillis(); if (pt > l) { l = pt; c = 0 } else c++; return enc() }
    @Synchronized fun recv(remote: String?): String {
        val p = (remote ?: "").split("."); val rl = p.getOrNull(0)?.toLongOrNull(36) ?: 0; val rc = p.getOrNull(1)?.toLongOrNull(36) ?: 0
        val pt = System.currentTimeMillis(); val nl = maxOf(l, rl, pt)
        c = when { nl == l && nl == rl -> maxOf(c, rc) + 1; nl == l -> c + 1; nl == rl -> rc + 1; else -> 0 }; l = nl; return enc()
    }
    val last get() = enc()
}
