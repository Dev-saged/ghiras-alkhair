package org.ghiras.app

import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.Store
import java.io.File

// على الهاتف تتشارك الاختبارات قاعدة واحدة؛ كل اختبار يبدأ من جهاز نظيف
object TestEnv { fun clean() { val c = ApplicationProvider.getApplicationContext<android.app.Application>(); Store(c).apply { wipe(); close() }; File(c.filesDir, "media").deleteRecursively() } }
