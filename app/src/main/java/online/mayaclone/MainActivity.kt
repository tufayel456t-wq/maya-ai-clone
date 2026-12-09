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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

data class Msg(val fromUser: Boolean, val text: String, val tools: List<String> = emptyList())

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) {}
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Card)) {
                YastraApp { text, lang ->
                    tts?.let {
                        it.language = if (lang == "bn") Locale("bn", "BD") else Locale.US
                        it.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "y")
                    }
                }
            }
        }
    }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}

@Composable
fun YastraApp(speak: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val mem = remember { MemoryStore(ctx) }
    var memVer by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var lang by remember { mutableStateOf(prefs.lang) }
    var activeModel by remember { mutableStateOf(prefs.model) }
    val msgs = remember { mutableStateListOf(Msg(false, "আমি Yastra. মাইক চাপো আর বলো — যেমন \"YouTube খোলো\", \"টর্চ জ্বালাও\", বা \"সকাল ৭টায় এলার্ম দাও\".")) }
    var busy by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun run(text: String, img: Bitmap? = null) {
        if (text.isBlank() && img == null) return
        msgs.add(Msg(true, if (img != null) "📷 $text" else text)); busy = true
        val hist = msgs.dropLast(1).map { (if (it.fromUser) "user" else "model") to it.text }
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                Brain.ai(ctx, prefs, mem, text.ifBlank { "এই ছবিতে কি আছে? What is in this picture?" }, img, hist)
            }
            memVer++
            msgs.add(Msg(false, res.reply, res.toolLogs)); busy = false
            speak(res.reply, if (res.reply.any { it in '\u0980'..'\u09FF' }) "bn" else "en")
            listState.animateScrollToItem(msgs.size - 1)
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { run(it) }
    }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp -> if (bmp != null) run(input.also { input = "" }, bmp) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS))
    }

    fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == "bn") "bn-BD" else "en-US")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (lang == "bn") "বলো…" else "Speak…")
        runCatching { micLauncher.launch(i) }.onFailure { msgs.add(Msg(false, "এই ফোনে Voice input নেই।")) }
    }

    Scaffold(containerColor = Bg, bottomBar = {
        NavigationBar(containerColor = Card) {
            listOf(Icons.Default.Mic to "Yastra", Icons.Default.Hub to "Memory", Icons.Default.Settings to "Settings").forEachIndexed { i, (ic, l) ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(ic, l) }, label = { Text(l) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("yastra", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text(" · voice", fontSize = 20.sp, color = Dim)
                            }
                            Text(activeModel, fontSize = 11.sp, color = Accent, modifier = Modifier.clickable { tab = 2 })
                        }
                        FilterChip(lang == "bn", { lang = "bn"; prefs.lang = "bn" }, { Text("বাংলা") })
                        Spacer(Modifier.width(6.dp))
                        FilterChip(lang == "en", { lang = "en"; prefs.lang = "en" }, { Text("EN") })
                    }
                    LazyColumn(Modifier.weight(1f).padding(vertical = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(msgs) { m ->
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.fromUser) Alignment.End else Alignment.Start) {
                                if (m.tools.isNotEmpty()) {
                                    Text(
                                        m.tools.joinToString(" · ") { "⚡ $it" },
                                        color = Accent, fontSize = 11.sp,
                                        modifier = Modifier.padding(bottom = 3.dp, start = 4.dp)
                                    )
                                }
                                Text(
                                    m.text, color = Color.White,
                                    modifier = Modifier.widthIn(max = 310.dp).clip(RoundedCornerShape(16.dp))
                                        .background(if (m.fromUser) Color(0xFF134E4A) else Card).padding(12.dp)
                                )
                            }
                        }
                        if (busy) item { Text("Yastra ভাবছে…", color = Dim) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Open YouTube", "টর্চ জ্বালাও", "ভলিউম বাড়াও", "Read screen", "সকাল ৭টায় এলার্ম দাও").forEach {
                            AssistChip(onClick = { run(it) }, label = { Text(it, fontSize = 12.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            input, { input = it }, Modifier.weight(1f),
                            placeholder = { Text(if (lang == "bn") "লেখো বা বলো…" else "Type or speak…") },
                            singleLine = true, shape = RoundedCornerShape(24.dp)
                        )
                        IconButton({ camLauncher.launch(null) }) { Icon(Icons.Default.CameraAlt, "camera", tint = Dim) }
                        IconButton({ run(input.also { input = "" }) }) { Icon(Icons.Default.Send, "send", tint = Accent) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Orb(busy) { listen() }
                }
                1 -> MemoryGraph(mem, memVer) { memVer++ }
                else -> SettingsTab(prefs) { activeModel = it }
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
        Text("Yastra Memory · ${mem.nodes.size} nodes", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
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
fun SettingsTab(prefs: Prefs, onModelChanged: (String) -> Unit) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(prefs.apiKey) }
    var model by remember { mutableStateOf(prefs.model) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Yastra Settings", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Gemini API Key (ফ্রি: aistudio.google.com/apikey)", color = Dim, fontSize = 13.sp)
        OutlinedTextField(key, { key = it; prefs.apiKey = it }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), placeholder = { Text("AIza...") })

        Text("AI Model (যেকোনো সময় বদলাতে পারবে)", color = Color.White, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Prefs.PRESET_MODELS.forEach { (label, id) ->
                FilterChip(
                    selected = model == id,
                    onClick = { model = id; prefs.model = id; onModelChanged(id) },
                    label = { Text(label) }
                )
            }
        }
        OutlinedTextField(
            value = model,
            onValueChange = { model = it; prefs.model = it; onModelChanged(prefs.model) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Custom Model ID") },
            placeholder = { Text("gemini-3.1-flash-lite") }
        )

        Button({ ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth()) {
            Text("Phone Control চালু করো (Accessibility → Yastra Control)")
        }
        Text("Yastra Control চালু থাকলে ভয়েস কমান্ড দিয়ে যেকোনো অ্যাপ খোলা, কল/WhatsApp/SMS, এলার্ম, ভলিউম, টর্চ, আর স্ক্রিনে ট্যাপ/টাইপ/স্ক্রল সব করা যাবে।", color = Dim, fontSize = 13.sp)
    }
}
