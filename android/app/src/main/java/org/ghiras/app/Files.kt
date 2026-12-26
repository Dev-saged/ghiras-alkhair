package org.ghiras.app

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.media.MediaScannerConnection
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import org.ghiras.app.data.Folder
import org.ghiras.app.push.Messaging
import java.io.File
import java.io.FileOutputStream
import java.util.Base64

// تجميع الملفات القادمة من الموقع على أجزاء ثم حفظها أو مشاركتها أو طباعتها
class Incoming(private val dir: File) {
    private val parts = HashMap<String, Int>()
    fun chunk(fid: String, i: Int, of: Int, b64: String) {
        require(Regex("^[0-9a-f-]{36}$").matches(fid) && i in 0 until of && of in 1..4000) { "جزء غير صالح" }
        require(parts.getOrDefault(fid, 0) == i) { "ترتيب الأجزاء غير صحيح" }
        FileOutputStream(File(dir, "$fid.part"), i > 0).use { it.write(Base64.getDecoder().decode(b64)) }
        parts[fid] = i + 1
    }
    fun take(fid: String, name: String): File {
        val src = File(dir, "$fid.part"); require(parts.remove(fid) != null && src.exists()) { "الملف غير مكتمل" }
        val out = File(dir, safeName(name)); if (out.exists()) out.delete(); src.renameTo(out); return out
    }
    companion object {
        fun safeName(n: String) = n.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), " ").trim().trimStart('.').take(120).ifBlank { "ملف" }
    }
}

object Files {
    fun uriFor(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)

    // كل ما يُحفظ يذهب إلى مجلد التطبيق المرئي (المستندات أو الصور)، ثم إشعار للفتح
    fun save(ctx: Context, f: File, mime: String): Uri {
        val out = Folder.unique(Folder.dir(ctx, if (mime.startsWith("image/")) Folder.Kind.Photos else Folder.Kind.Docs), f.name); f.copyTo(out, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(out.path), arrayOf(mime), null); val uri = uriFor(ctx, out)
        f.delete()
        val open = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(ctx, uri.hashCode(), Intent.createChooser(open, "فتح").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(uri.toString(), 2, NotificationCompat.Builder(ctx, Messaging.CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("حُفظ في مجلد ${Config.NAME}").setContentText(out.name).setContentIntent(pi).setAutoCancel(true).build()) }
        Toast.makeText(ctx, "حُفظ في مجلد «${Config.NAME}»", Toast.LENGTH_SHORT).show()
        return uri
    }

    fun share(ctx: Context, f: File, mime: String) {
        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uriFor(ctx, f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "مشاركة"))
    }
    fun shareText(ctx: Context, text: String, title: String) = ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, title), "مشاركة"))

    fun print(ctx: Context, f: File) {
        val pm = ctx.getSystemService(PrintManager::class.java)
        pm.print(f.nameWithoutExtension, object : PrintDocumentAdapter() {
            override fun onLayout(o: PrintAttributes?, n: PrintAttributes?, c: CancellationSignal?, cb: LayoutResultCallback, b: Bundle?) {
                if (c?.isCanceled == true) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(PrintDocumentInfo.Builder(f.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }
            override fun onWrite(p: Array<out PageRange>?, d: ParcelFileDescriptor, c: CancellationSignal?, cb: WriteResultCallback) {
                runCatching { FileOutputStream(d.fileDescriptor).use { o -> f.inputStream().use { it.copyTo(o) } }; cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }.onFailure { cb.onWriteFailed(it.message) }
            }
        }, null)
    }
}
