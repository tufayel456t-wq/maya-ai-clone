# Maya AI Clone — সম্পূর্ণ Code ও কীভাবে বানানো হয়েছে

Repo: https://github.com/tufayel456t-wq/maya-ai-clone

## ১. কীভাবে বানানো হয়েছে (ধাপে ধাপে)

1. **Project setup:** Android Studio ছাড়াই Gradle দিয়ে Kotlin + Jetpack Compose project (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`)। minSdk 26, targetSdk 34।
2. **Manifest:** Permission (INTERNET, মাইক, ক্যামেরা, কল) আর Accessibility Service ঘোষণা।
3. **MayaAccessibilityService.kt:** ফোনের স্ক্রিন পড়া, click, type, scroll, back/home। অন্য অ্যাপ কন্ট্রোলের মূল অংশ।
4. **Brain.kt:** তিনটা অংশ।
   - `MemoryStore`: memory node সেভ করে (SharedPreferences এ JSON)।
   - `Prefs`: API key আর ভাষা সেভ করে।
   - `Brain.local()`: বাংলা/English কমান্ড regex দিয়ে ধরে। অ্যাপ খোলা, কল, WhatsApp, টর্চ, সার্চ, স্ক্রিন কন্ট্রোল ফোনেই হয়, AI লাগে না।
   - `Brain.ai()`: local কমান্ড না মিললে Gemini REST API কল করে। ছবি পাঠাতে পারে, আর উত্তরের শেষে `MEMORY: ... | type` থাকলে memory graph-এ নোড যোগ করে।
5. **MainActivity.kt:** Compose UI। তিনটা ট্যাব: Maya (chat + মাইক orb + ক্যামেরা), Memory (graph, zoom/drag), Settings (API key + Accessibility)। ভয়েস ইনপুট `RecognizerIntent` (bn-BD / en-US), আউটপুট `TextToSpeech`।
6. **GitHub Actions:** `.github/workflows/build-apk.yml` APK build করে Releases এ দেয়।

**Flow:** মাইক/টেক্সট → `Brain.local()` মিললে সরাসরি কাজ → না মিললে Gemini → উত্তর স্ক্রিনে + কথায়।

## ২. জানা সীমাবদ্ধতা

- Model এখন fixed: `gemini-2.5-flash`। Settings এ model বদলানোর অপশন নেই (তুমি বললে এটা বাদ, কিন্তু চাইলে পরে যোগ করা যায়: `Prefs` এ `model` field আর `Brain.ai()` এর URL এ বসানো)।
- নাম ধরে কল (contacts) নেই, শুধু নম্বর।

## ৩. সব ফাইলের পূর্ণ Code

### `settings.gradle.kts`
```kotlin
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "MayaClone"
include(":app")
```

### `build.gradle.kts`
```kotlin
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20" apply false
}
```

### `gradle.properties`
```properties
org.gradle.jvmargs=-Xmx3g
android.useAndroidX=true
```

### `app/build.gradle.kts`
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "online.mayaclone"
    compileSdk = 34
    defaultConfig {
        applicationId = "online.mayaclone"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}
dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
}
```

### `app/src/main/AndroidManifest.xml`
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET"/>
    <uses-permission android:name="android.permission.RECORD_AUDIO"/>
    <uses-permission android:name="android.permission.CALL_PHONE"/>
    <uses-permission android:name="android.permission.CAMERA"/>
    <uses-permission android:name="android.permission.FLASHLIGHT"/>
    <queries>
        <intent><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent>
        <intent><action android:name="android.speech.RecognitionService"/></intent>
        <intent><action android:name="android.intent.action.TTS_SERVICE"/></intent>
    </queries>
    <application android:label="Maya" android:icon="@android:drawable/ic_btn_speak_now"
        android:usesCleartextTraffic="false" android:theme="@style/Theme.Maya">
        <activity android:name=".MainActivity" android:exported="true" android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN"/>
                <category android:name="android.intent.category.LAUNCHER"/>
            </intent-filter>
        </activity>
        <service android:name=".MayaAccessibilityService" android:exported="false"
            android:label="Maya Control" android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter><action android:name="android.accessibilityservice.AccessibilityService"/></intent-filter>
            <meta-data android:name="android.accessibilityservice" android:resource="@xml/accessibility_config"/>
        </service>
    </application>
</manifest>
```

### `app/src/main/res/values/themes.xml`
```xml
<resources><style name="Theme.Maya" parent="android:Theme.Material.NoActionBar">
<item name="android:windowBackground">#0B0F14</item><item name="android:statusBarColor">#0B0F14</item><item name="android:navigationBarColor">#0B0F14</item></style></resources>
```

### `app/src/main/res/xml/accessibility_config.xml`
```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowStateChanged|typeWindowContentChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagDefault|flagRetrieveInteractiveWindows|flagReportViewIds"
    android:canRetrieveWindowContent="true" android:canPerformGestures="true"
    android:notificationTimeout="100"/>
```

### `app/src/main/java/online/mayaclone/MayaAccessibilityService.kt`
```kotlin
package online.mayaclone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Lets Maya read the screen and tap / type / scroll in any app. */
class MayaAccessibilityService : AccessibilityService() {
    companion object {
        var instance: MayaAccessibilityService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun screenText(): String {
        val sb = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || d > 25) return
            val t = n.text?.toString() ?: n.contentDescription?.toString()
            if (!t.isNullOrBlank()) sb.append(t).append(if (n.isClickable) " [button]" else "").append('\n')
            for (i in 0 until n.childCount) walk(n.getChild(i), d + 1)
        }
        walk(rootInActiveWindow, 0)
        return sb.toString().take(6000)
    }

    private fun findByText(text: String): AccessibilityNodeInfo? =
        rootInActiveWindow?.findAccessibilityNodeInfosByText(text)?.firstOrNull()

    fun clickText(text: String): Boolean {
        var n = findByText(text)
        while (n != null && !n.isClickable) n = n.parent
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    fun typeText(text: String): Boolean {
        val f = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    fun swipe(up: Boolean) {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val (y1, y2) = if (up) m.heightPixels * 0.7f to m.heightPixels * 0.3f else m.heightPixels * 0.3f to m.heightPixels * 0.7f
        val p = Path().apply { moveTo(x, y1); lineTo(x, y2) }
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 300)).build(), null, null)
    }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun recents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
}
```

### `app/src/main/java/online/mayaclone/Brain.kt`
```kotlin
package online.mayaclone

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class MemNode(val label: String, val type: String)

/** Persistent memory (the "Memory Network"). */
class MemoryStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("maya_mem", Context.MODE_PRIVATE)
    val nodes = ArrayList<MemNode>()

    init {
        val arr = JSONArray(sp.getString("nodes", "[]"))
        for (i in 0 until arr.length()) arr.getJSONObject(i).let { nodes.add(MemNode(it.getString("l"), it.getString("t"))) }
    }

    fun add(label: String, type: String): Boolean {
        val l = label.trim().take(40)
        if (l.isEmpty() || nodes.any { it.label.equals(l, true) }) return false
        nodes.add(MemNode(l, type.trim().lowercase()))
        save(); return true
    }

    fun remove(n: MemNode) { nodes.remove(n); save() }

    private fun save() {
        val arr = JSONArray()
        nodes.forEach { arr.put(JSONObject().put("l", it.label).put("t", it.type)) }
        sp.edit().putString("nodes", arr.toString()).apply()
    }
}

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("maya_prefs", Context.MODE_PRIVATE)
    var apiKey: String get() = sp.getString("key", "") ?: ""; set(v) = sp.edit().putString("key", v.trim()).apply()
    var lang: String get() = sp.getString("lang", "bn") ?: "bn"; set(v) = sp.edit().putString("lang", v).apply()
}

object Brain {
    private val aliases = mapOf(
        "হোয়াটসঅ্যাপ" to "whatsapp", "হোয়াটসঅ্যাপ" to "whatsapp", "ইউটিউব" to "youtube", "ফেসবুক" to "facebook",
        "ক্যামেরা" to "camera", "গ্যালারি" to "gallery", "ক্রোম" to "chrome", "সেটিংস" to "settings",
        "মেসেঞ্জার" to "messenger", "টেলিগ্রাম" to "telegram", "ইনস্টাগ্রাম" to "instagram", "গুগল ম্যাপ" to "maps",
        "ক্যালকুলেটর" to "calculator", "ঘড়ি" to "clock", "জিমেইল" to "gmail", "টিকটক" to "tiktok"
    )
    private val openWords = listOf("open", "launch", "start", "kholo", "khulo", "khol", "koro", "করো", "খোলো", "খুলো", "খোল", "ওপেন", "চালু", "please", "plz", "the", "app", "ta", "টা")

    /** Returns spoken reply if handled locally, else null. */
    fun local(ctx: Context, raw: String): String? {
        val q = raw.trim().lowercase()
        val svc = MayaAccessibilityService.instance
        fun needSvc(): String = "Accessibility Control চালু করো — Settings এ Maya Control অন করো। / Please enable Maya Control in Accessibility."

        if (Regex("(torch|flash ?light|ফ্ল্যাশ|টর্চ)").containsMatchIn(q)) {
            val on = !Regex("(off|bondho|বন্ধ)").containsMatchIn(q)
            return try {
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                cm.setTorchMode(cm.cameraIdList[0], on)
                if (on) "টর্চ জ্বালিয়েছি। Torch on." else "টর্চ বন্ধ। Torch off."
            } catch (e: Exception) { "টর্চ চালানো গেলো না।" }
        }
        if (Regex("(read (the )?screen|screen (e|a) ki|স্ক্রিনে কি|স্ক্রিন পড়)").containsMatchIn(q)) {
            return svc?.screenText()?.ifBlank { "স্ক্রিনে কিছু পাইনি।" } ?: needSvc()
        }
        if (Regex("^(go )?back$|^(পিছনে|ফিরে যাও|back koro|peeche)").containsMatchIn(q)) return svc?.let { it.back(); "Back." } ?: needSvc()
        if (Regex("^(go )?home$|হোম|home e jao").containsMatchIn(q)) return svc?.let { it.home(); "Home." } ?: needSvc()
        if (Regex("scroll down|নিচে|niche").containsMatchIn(q)) return svc?.let { it.swipe(true); "Scroll down." } ?: needSvc()
        if (Regex("scroll up|উপরে|upore").containsMatchIn(q)) return svc?.let { it.swipe(false); "Scroll up." } ?: needSvc()
        Regex("^(click|tap|press|ক্লিক করো|চাপ)\\s+(.+)").find(q)?.let { m ->
            return svc?.let { if (it.clickText(m.groupValues[2])) "Clicked ${m.groupValues[2]}." else "'${m.groupValues[2]}' পাইনি।" } ?: needSvc()
        }
        Regex("^(type|write|লিখো|লেখো)\\s+(.+)").find(raw.trim(), 0)?.let { m ->
            return svc?.let { if (it.typeText(m.groupValues[2])) "লিখেছি।" else "কোনো টেক্সট বক্স ফোকাসে নেই।" } ?: needSvc()
        }

        val digits = raw.filter { it.isDigit() || it == '+' }
        val bnDigits = raw.map { if (it in '০'..'৯') ('0' + (it - '০')) else it }.joinToString("").filter { it.isDigit() || it == '+' }
        val num = if (digits.length >= 6) digits else if (bnDigits.length >= 6) bnDigits else ""
        if (num.isNotEmpty() && Regex("whatsapp|হোয়াটসঅ্যাপ").containsMatchIn(q)) {
            val msg = raw.substringAfter(num.takeLast(4), "").replace(Regex("(?i)(whatsapp|message|msg|bolo|pathao|এ|লিখো|পাঠাও)"), "").trim()
            val url = "https://wa.me/${num.removePrefix("+")}?text=" + URLEncoder.encode(msg, "UTF-8")
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "WhatsApp খুলছি।"
        }
        if (num.isNotEmpty() && Regex("call|ফোন|কল|dial").containsMatchIn(q)) {
            val granted = ctx.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            ctx.startActivity(Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$num")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "$num নম্বরে কল করছি।"
        }
        Regex("(?:search|google|খোঁজো|সার্চ)\\s+(?:for\\s+)?(.+)").find(q)?.let {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(it.groupValues[1], "UTF-8"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "সার্চ করছি: ${it.groupValues[1]}"
        }
        // open app
        if (openWords.any { q.contains(it) } && q.split(" ").size <= 6) {
            var name = q
            aliases.forEach { (k, v) -> name = name.replace(k, v) }
            openWords.forEach { name = name.replace(Regex("(^|\\s)${Regex.escape(it)}(\\s|$)"), " ") }
            name = name.trim()
            if (name.isNotEmpty()) {
                val pm = ctx.packageManager
                val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == name }
                    ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(name) }
                if (hit != null) {
                    pm.getLaunchIntentForPackage(hit.activityInfo.packageName)?.let {
                        ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        return "${hit.loadLabel(pm)} খুলছি। Opening ${hit.loadLabel(pm)}."
                    }
                }
            }
        }
        return null
    }

    /** Ask Gemini. Optional image (camera). Returns reply; new memories are saved to [mem]. */
    fun ai(prefs: Prefs, mem: MemoryStore, text: String, image: Bitmap?, history: List<Pair<String, String>>): String {
        if (prefs.apiKey.isBlank()) return "AI চালাতে Settings এ Gemini API Key দাও (aistudio.google.com এ ফ্রি)। / Add a free Gemini API key in Settings."
        val sys = "You are Maya, a warm voice-first AI assistant on the user's Android phone. Reply in the SAME language the user used " +
            "(Bangla in Bengali script, or English; if they write Banglish, answer in Bangla). Be short and spoken-friendly, no markdown. " +
            "Known memories about the user: " + mem.nodes.joinToString("; ") { "${it.label} (${it.type})" } + ". " +
            "If the user reveals a new durable fact (person, preference, plan, project, device), add a final line exactly: MEMORY: <short label> | <person|preference|plan|project|device>."
        val contents = JSONArray()
        history.takeLast(8).forEach { (role, t) ->
            contents.put(JSONObject().put("role", if (role == "user") "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", t))))
        }
        val parts = JSONArray().put(JSONObject().put("text", text))
        if (image != null) {
            val bos = ByteArrayOutputStream(); image.compress(Bitmap.CompressFormat.JPEG, 80, bos)
            parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))))
        }
        contents.put(JSONObject().put("role", "user").put("parts", parts))
        val body = JSONObject().put("contents", contents)
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
        return try {
            val c = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 60000
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("x-goog-api-key", prefs.apiKey)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val resp = (if (c.responseCode in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
            if (c.responseCode !in 200..299) return "API error ${c.responseCode}: " + (runCatching { JSONObject(resp).getJSONObject("error").getString("message") }.getOrDefault(resp.take(150)))
            var out = JSONObject(resp).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
            Regex("MEMORY:\\s*(.+?)\\s*\\|\\s*(\\w+)").find(out)?.let { mem.add(it.groupValues[1], it.groupValues[2]); out = out.replace(it.value, "").trim() }
            out
        } catch (e: Exception) { "নেটওয়ার্ক সমস্যা: ${e.message}" }
    }
}
```

### `app/src/main/java/online/mayaclone/MainActivity.kt`
```kotlin
package online.mayaclone

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val Bg = Color(0xFF0B0F14)
private val Card = Color(0xFF151B23)
private val Accent = Color(0xFF2DD4BF)
private val Warm = Color(0xFFF59E0B)
private val Dim = Color(0xFF8B98A8)

data class Msg(val fromUser: Boolean, val text: String)

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) {}
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Card)) {
                MayaApp { text, lang -> tts?.let { it.language = if (lang == "bn") Locale("bn", "BD") else Locale.US; it.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "m") } }
            }
        }
    }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}

@Composable
fun MayaApp(speak: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val mem = remember { MemoryStore(ctx) }
    var memVer by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var lang by remember { mutableStateOf(prefs.lang) }
    val msgs = remember { mutableStateListOf(Msg(false, "আমি Maya. মাইক চাপো আর বলো — যেমন \"WhatsApp খোলো\" বা \"Open YouTube\".")) }
    var busy by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun run(text: String, img: Bitmap? = null) {
        if (text.isBlank() && img == null) return
        msgs.add(Msg(true, if (img != null) "📷 $text" else text)); busy = true
        val hist = msgs.dropLast(1).map { (if (it.fromUser) "user" else "model") to it.text }
        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                (if (img == null) runCatching { Brain.local(ctx, text) }.getOrNull() else null)
                    ?: Brain.ai(prefs, mem, text.ifBlank { "এই ছবিতে কি আছে? What is in this picture?" }, img, hist)
            }
            memVer++
            msgs.add(Msg(false, reply)); busy = false
            speak(reply, if (reply.any { it in '\u0980'..'\u09FF' }) "bn" else "en")
            listState.animateScrollToItem(msgs.size - 1)
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { run(it) }
    }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp -> if (bmp != null) run(input.also { input = "" }, bmp) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) { permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA, Manifest.permission.CALL_PHONE)) }

    fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == "bn") "bn-BD" else "en-US")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (lang == "bn") "বলো…" else "Speak…")
        runCatching { micLauncher.launch(i) }.onFailure { msgs.add(Msg(false, "এই ফোনে Voice input নেই।")) }
    }

    Scaffold(containerColor = Bg, bottomBar = {
        NavigationBar(containerColor = Card) {
            listOf(Icons.Default.Mic to "Maya", Icons.Default.Hub to "Memory", Icons.Default.Settings to "Settings").forEachIndexed { i, (ic, l) ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(ic, l) }, label = { Text(l) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("maya", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(" · command", fontSize = 22.sp, color = Dim)
                        Spacer(Modifier.weight(1f))
                        FilterChip(lang == "bn", { lang = "bn"; prefs.lang = "bn" }, { Text("বাংলা") })
                        Spacer(Modifier.width(6.dp))
                        FilterChip(lang == "en", { lang = "en"; prefs.lang = "en" }, { Text("EN") })
                    }
                    LazyColumn(Modifier.weight(1f).padding(vertical = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(msgs) { m ->
                            Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                                Text(m.text, color = Color.White, modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                                    .background(if (m.fromUser) Color(0xFF134E4A) else Card).padding(12.dp))
                            }
                        }
                        if (busy) item { Text("Maya ভাবছে…", color = Dim) }
                    }
                    Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Open YouTube", "টর্চ জ্বালাও", "Read screen", "আমার নাম তুফায়েল").forEach {
                            AssistChip(onClick = { run(it) }, label = { Text(it, fontSize = 12.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text(if (lang == "bn") "লেখো বা বলো…" else "Type or speak…") },
                            singleLine = true, shape = RoundedCornerShape(24.dp))
                        IconButton({ camLauncher.launch(null) }) { Icon(Icons.Default.CameraAlt, "camera", tint = Dim) }
                        IconButton({ run(input.also { input = "" }) }) { Icon(Icons.Default.Send, "send", tint = Accent) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Orb(busy) { listen() }
                }
                1 -> MemoryGraph(mem, memVer) { memVer++ }
                else -> SettingsTab(prefs)
            }
        }
    }
}

@Composable
fun Orb(busy: Boolean, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "o")
    val s by t.animateFloat(1f, 1.15f, infiniteRepeatable(tween(if (busy) 500 else 1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(88.dp).scale(s).alpha(0.25f).clip(CircleShape).background(Accent))
        Box(Modifier.size(68.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Accent, Color(0xFF0F766E)))).clickable { onClick() }, contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Mic, "mic", tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

private val typeColor = mapOf("person" to Color(0xFFF472B6), "preference" to Color(0xFFFBBF24), "plan" to Color(0xFF60A5FA),
    "project" to Color(0xFF34D399), "device" to Color(0xFFA3A3A3))

@Composable
fun MemoryGraph(mem: MemoryStore, ver: Int, changed: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var sel by remember { mutableStateOf<MemNode?>(null) }
    var newLabel by remember { mutableStateOf("") }
    val types = listOf("person", "preference", "plan", "project", "device")
    Column(Modifier.fillMaxSize()) {
        Text("Maya Memory · ${mem.nodes.size} nodes", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
        Text("পিঞ্চ করে জুম, টেনে সরাও, নোডে ট্যাপ করো", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        var size by remember { mutableStateOf(Offset(1f, 1f)) }
        fun pos(n: MemNode): Offset {
            val ti = types.indexOf(n.type).coerceAtLeast(0)
            val group = mem.nodes.filter { it.type == n.type }
            val gi = group.indexOf(n)
            val a = ti * 2 * Math.PI / types.size
            val hub = Offset(cos(a).toFloat() * 280f, sin(a).toFloat() * 280f)
            val b = gi * 2 * Math.PI / maxOf(group.size, 1) + a
            val r = 70f + 18f * (group.size / 4)
            return Offset(hub.x + cos(b).toFloat() * r, hub.y + sin(b).toFloat() * r)
        }
        Canvas(Modifier.weight(1f).fillMaxWidth()
            .pointerInput(Unit) { detectTransformGestures { _, p, z, _ -> scale = (scale * z).coerceIn(0.4f, 3f); pan += p } }
            .pointerInput(ver) {
                detectTapGestures { tap ->
                    val c = Offset(size.x / 2, size.y / 2)
                    sel = mem.nodes.minByOrNull { hypot((c + pan + pos(it) * scale - tap).x, (c + pan + pos(it) * scale - tap).y) }
                        ?.takeIf { hypot((c + pan + pos(it) * scale - tap).x, (c + pan + pos(it) * scale - tap).y) < 50f }
                }
            }) {
            size = Offset(this.size.width, this.size.height)
            val c = Offset(size.x / 2, size.y / 2) + pan
            val paint = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 26f; isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER }
            types.forEachIndexed { i, ty ->
                val a = i * 2 * Math.PI / types.size
                val hub = c + Offset(cos(a).toFloat() * 280f, sin(a).toFloat() * 280f) * scale
                drawLine(Color(0x33FFFFFF), c, hub, 2f)
                drawCircle((typeColor[ty] ?: Dim).copy(alpha = .35f), 14f * scale, hub)
                drawIntoCanvas { it.nativeCanvas.drawText(ty, hub.x, hub.y - 20f * scale, paint.apply { textSize = 22f * scale.coerceAtLeast(.7f) }) }
            }
            mem.nodes.forEach { n ->
                val p = c + pos(n) * scale
                val a = types.indexOf(n.type).coerceAtLeast(0) * 2 * Math.PI / types.size
                drawLine(Color(0x33FFFFFF), p, c + Offset(cos(a).toFloat() * 280f, sin(a).toFloat() * 280f) * scale, 1.5f)
                drawCircle((typeColor[n.type] ?: Dim).copy(alpha = .25f), 26f * scale, p)
                drawCircle(typeColor[n.type] ?: Dim, if (n == sel) 15f * scale else 10f * scale, p)
                drawIntoCanvas { it.nativeCanvas.drawText(n.label, p.x, p.y + 42f * scale, paint.apply { textSize = 24f * scale.coerceAtLeast(.7f) }) }
            }
            drawCircle(Accent, 22f * scale, c)
            drawIntoCanvas { it.nativeCanvas.drawText("You", c.x, c.y + 8f, paint.apply { textSize = 22f; color = android.graphics.Color.BLACK }) }
            paint.color = android.graphics.Color.WHITE
        }
        Column(Modifier.background(Card).padding(12.dp)) {
            sel?.let { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${n.label}  ·  ${n.type}", color = Color.White, modifier = Modifier.weight(1f))
                    TextButton({ mem.remove(n); sel = null; changed() }) { Text("Delete", color = Warm) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newLabel, { newLabel = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("নতুন মেমরি / new memory") })
                var ti by remember { mutableIntStateOf(0) }
                TextButton({ ti = (ti + 1) % types.size }) { Text(types[ti]) }
                IconButton({ if (mem.add(newLabel, types[ti])) { newLabel = ""; changed() } }) { Icon(Icons.Default.Add, "add", tint = Accent) }
            }
        }
    }
}

@Composable
fun SettingsTab(prefs: Prefs) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(prefs.apiKey) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Settings", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Gemini API Key (ফ্রি: aistudio.google.com/apikey)", color = Dim)
        OutlinedTextField(key, { key = it; prefs.apiKey = it }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button({ ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth()) {
            Text("Phone Control চালু করো (Accessibility → Maya Control)")
        }
        Text("Accessibility চালু থাকলে Maya যেকোনো অ্যাপে ট্যাপ, স্ক্রল, টাইপ আর স্ক্রিন পড়তে পারে। Key শুধু এই ফোনেই থাকে।", color = Dim, fontSize = 13.sp)
    }
}
```

### `.github/workflows/build-apk.yml`
```yaml
name: Build APK
on:
  push:
    branches: [main]
  workflow_dispatch:
permissions:
  contents: write
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 17 }
      - uses: gradle/actions/setup-gradle@v4
        with: { gradle-version: "8.8" }
      - run: gradle assembleDebug
      - uses: actions/upload-artifact@v4
        with: { name: Maya-debug-apk, path: app/build/outputs/apk/debug/app-debug.apk }
      - name: Publish release
        env: { GH_TOKEN: "${{ secrets.GITHUB_TOKEN }}" }
        run: |
          cp app/build/outputs/apk/debug/app-debug.apk Maya.apk
          gh release delete latest -y --cleanup-tag || true
          gh release create latest Maya.apk --title "Maya APK (latest)" --notes "Download Maya.apk, install on Android."
```
