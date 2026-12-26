package org.ghiras.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.BuildConfig
import org.ghiras.app.Config

// خلفية البوابة (.gate): تدرّج الصنوبر مع بقعتين مضيئتين وعروق الورقة
fun Modifier.gateBg() = drawBehind {
    drawRect(Brush.linearGradient(listOf(Raw.pine800, Raw.pine950), Offset(size.width * .4f, 0f), Offset(size.width * .6f, size.height * .8f)))
    drawCircle(Brush.radialGradient(listOf(Raw.gateA, Color.Transparent), Offset(size.width * .88f, 0f), size.width * .9f * .6f / .6f), size.width * .9f, Offset(size.width * .88f, 0f))
    drawCircle(Brush.radialGradient(listOf(Raw.gateB, Color.Transparent), Offset(0f, size.height), size.width * .8f), size.width * .8f, Offset(0f, size.height))
    veins(Color.White.copy(.06f))
}

@Composable
fun Gate(app: AppState) {
    var user by remember { mutableStateOf(app.cloud.lastUsername()) }
    var pass by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var reg by remember { mutableStateOf(false) }
    if (reg) { RegFlow { reg = false }; return }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope(); val focus = LocalFocusManager.current; val toast = LocalToast.current
    fun submit() {
        if (busy) return
        if (user.isBlank() || pass.isEmpty()) { err = "أدخل اسم المستخدم وكلمة المرور"; scope.launch { shake.animateTo(0f, keyframes { durationMillis = 450; -8f at 90; 8f at 180; -8f at 270; 8f at 360 }) }; return }
        busy = true; err = ""; focus.clearFocus()
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { app.cloud.login(user, pass) } }
                .onSuccess { app.cloud.store.kv("legacySeen", "1"); scope.launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }
                .onFailure { err = it.message ?: "تعذّر الدخول"; shake.animateTo(0f, keyframes { durationMillis = 450; -8f at 90; 8f at 180; -8f at 270; 8f at 360 }) }
            busy = false
        }
    }
    Box(Modifier.fillMaxSize().gateBg().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 24.dp), Alignment.Center) {
        val shape = webShape(30.dp, 10.dp)
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth().rise(0).graphicsLayer { translationX = shake.value * density }
                .webShadow(shape, Sh(Raw.gateShadow, 40.dp, 80.dp, (-30).dp)).clip(shape).background(P.card).padding(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Mark(52.dp)
                Column { T(Config.NAME, size = F.f500, weight = FontWeight.SemiBold, lineHeight = F.f500 * 1.2f); T(Config.TAGLINE, size = F.f200, color = P.ink2) }
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val legacy = remember { java.io.File(ctx.applicationInfo.dataDir, "app_webview").exists() && app.cloud.store.kv("legacySeen") == null }
            if (legacy) Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(P.brand.copy(.1f)).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ic("spark", 18.dp, P.brandInk); T("أصبح التطبيق أصلياً بالكامل وأسرع. سجّل دخولك مرة واحدة وتصلك بياناتك كلها من السحابة.", Modifier.weight(1f), size = F.f200) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                T("تسجيل الدخول", size = F.f600, weight = FontWeight.SemiBold, lineHeight = F.f600 * 1.3f)
                T("أدخل بيانات حسابك للمتابعة.", size = F.f200, color = P.ink2)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("اسم المستخدم", user, { user = it.take(32) }, ltr = true)
                Field("كلمة المرور", pass, { pass = it.take(128) }, password = true, ime = ImeAction.Done, onIme = ::submit, error = err.isNotEmpty())
                if (err.isNotEmpty()) T(err, size = F.f200, weight = FontWeight.Medium, color = P.danger)
                Btn("دخول", ::submit, Modifier.fillMaxWidth(), icon = "lock", busy = busy)
            }
            Btn("تسجيل يتيم جديد", { reg = true }, Modifier.fillMaxWidth(), BtnKind.Line, icon = "idcard")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.heightIn(min = 44.dp).pressable({ toast.show("تواصل مع مدير النظام لإعادة تعيين كلمة المرور", "warn") }, .96f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Ic("key", 18.dp, P.brandInk); T("نسيت كلمة المرور؟", size = F.f200, weight = FontWeight.Medium, color = P.brandInk)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Ic("shield", 18.dp, P.brandInk); T("بيانات الهويات والمحافظ مشفّرة على هذا الجهاز", Modifier.weight(1f, fill = false), size = F.f100, color = P.ink2); T("v${BuildConfig.VERSION_NAME.substringBefore('-')}", size = F.f100, color = P.ink2, num = true, maxLines = 1)
            }
        }
    }
}
