package org.ghiras.app.data

import android.content.Context
import android.os.Build
import android.os.Environment
import org.ghiras.app.Config
import java.io.File

// مجلد التطبيق المرئي على الهاتف: Documents/غراس الخير (أندرويد 11+) أو Android/media/<التطبيق> في الأقدم؛ كلاهما بلا إذن تخزين
object Folder {
    enum class Kind(val dir: String, val note: String) {
        Docs("المستندات", "تقارير وإيصالات PDF وExcel"), Photos("الصور", "صور حفظتها من التطبيق"), Pending("بانتظار المزامنة", "ما أُدخل دون اتصال، مشفّر، ويُحذف بعد وصوله"),
        Backup("النسخ الاحتياطية", "نسخة مشفّرة يومية، تبقى آخر 3"), Updates("التحديثات", "ملف التحديث، ويُحذف بعد التثبيت")
    }
    private fun usable(d: File): Boolean = runCatching { d.mkdirs(); val t = File(d, ".t${System.nanoTime()}"); t.writeText("1"); t.delete() }.getOrDefault(false)
    @Volatile private var cached: File? = null
    fun root(ctx: Context): File = cached?.takeIf { it.isDirectory } ?: synchronized(this) {
        val name = Config.NAME + if (ctx.packageName.endsWith(".preview")) " معاينة" else ""
        val tries = ArrayList<File>()
        if (Build.VERSION.SDK_INT >= 30) @Suppress("DEPRECATION") tries += File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), name)
        @Suppress("DEPRECATION") ctx.externalMediaDirs.firstOrNull { it != null }?.let { tries += File(it, name) }
        ctx.getExternalFilesDir(null)?.let { tries += File(it, name) }
        (tries.firstOrNull(::usable) ?: File(ctx.filesDir, name).apply { mkdirs() }).also { cached = it }
    }
    fun dir(ctx: Context, k: Kind): File = File(root(ctx), k.dir).apply { mkdirs() }
    // إنشاء كامل المجلد من أول تشغيل حتى يجده المستخدم مرتباً
    fun prepare(ctx: Context) { Kind.entries.forEach { dir(ctx, it) } }
    fun unique(d: File, name: String): File { var f = File(d, name); var i = 2; val b = name.substringBeforeLast('.'); val x = name.substringAfterLast('.', ""); while (f.exists()) f = File(d, "$b (${i++})" + if (x.isEmpty()) "" else ".$x"); return f }
    fun shown(ctx: Context): String { val r = root(ctx).path; return when { "/Documents/" in r -> "المستندات (Documents) / ${root(ctx).name}"; "/Android/media/" in r -> "Android / media / ${ctx.packageName} / ${root(ctx).name}"; else -> "ملفات التطبيق / ${root(ctx).name}" } }
    data class Stat(val kind: Kind, val count: Int, val bytes: Long)
    fun stats(ctx: Context): List<Stat> = Kind.entries.map { k -> val fs = dir(ctx, k).listFiles()?.filter { it.isFile && !it.name.startsWith(".") }.orEmpty(); Stat(k, fs.size, fs.sumOf { it.length() }) }
    fun size(b: Long) = when { b <= 0 -> "فارغ"; b < 1024 * 1024 -> "${(b / 1024).coerceAtLeast(1)} ك.ب"; else -> "%.1f م.ب".format(java.util.Locale.US, b / 1048576.0) }
}
