package online.mayaclone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class MemNode(val label: String, val type: String)
data class BrainResult(val reply: String, val toolLogs: List<String> = emptyList())

/** Persistent memory (the "Yastra Memory Network"). */
class MemoryStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("yastra_mem", Context.MODE_PRIVATE)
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
    private val sp = ctx.getSharedPreferences("yastra_prefs", Context.MODE_PRIVATE)
    var apiKey: String
        get() = sp.getString("key", "") ?: ""
        set(v) = sp.edit().putString("key", v.trim()).apply()
    var lang: String
        get() = sp.getString("lang", "bn") ?: "bn"
        set(v) = sp.edit().putString("lang", v).apply()
    var model: String
        get() = sp.getString("model", DEFAULT_MODEL)?.ifBlank { DEFAULT_MODEL } ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("model", v.trim().ifBlank { DEFAULT_MODEL }).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.1-flash-lite"
        val PRESET_MODELS = listOf(
            "Gemini 3.1 Flash" to "gemini-3.1-flash-lite",
            "Gemini 3.1 Pro" to "gemini-3.1-pro-preview",
            "Gemini 3.5 Flash-Lite" to "gemini-3.5-flash-lite",
            "Gemini 2.5 Flash" to "gemini-2.5-flash"
        )
    }
}

object Brain {
    private val aliases = mapOf(
        "হোয়াটসঅ্যাপ" to "whatsapp", "ইউটিউব" to "youtube", "ফেসবুক" to "facebook",
        "ক্যামেরা" to "camera", "গ্যালারি" to "gallery", "ক্রোম" to "chrome", "সেটিংস" to "settings",
        "মেসেঞ্জার" to "messenger", "টেলিগ্রাম" to "telegram", "ইনস্টাগ্রাম" to "instagram", "গুগল ম্যাপ" to "maps",
        "ক্যালকুলেটর" to "calculator", "ঘড়ি" to "clock", "জিমেইল" to "gmail", "টিকটক" to "tiktok"
    )
    private val openWords = listOf("open", "launch", "start", "kholo", "khulo", "khol", "koro", "করো", "খোলো", "খুলো", "খোল", "ওপেন", "চালু", "please", "plz", "the", "app", "ta", "টা")

    private fun resolvePhoneNumber(ctx: Context, raw: String): String {
        val bnNormalized = raw.map { if (it in '০'..'৯') ('0' + (it - '০')) else it }.joinToString("")
        val digits = bnNormalized.filter { it.isDigit() || it == '+' }
        if (digits.length >= 6) return digits
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return ""
        val q = raw.trim()
        if (q.isEmpty()) return ""
        return runCatching {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$q%"),
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(1)?.filter { it.isDigit() || it == '+' } ?: "" else ""
            } ?: ""
        }.getOrDefault("")
    }

    private fun openApp(ctx: Context, rawName: String): String {
        var name = rawName.trim().lowercase()
        aliases.forEach { (k, v) -> name = name.replace(k, v) }
        if (name.isEmpty()) return "App name is empty."
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == name }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(name) }
        return if (hit != null) {
            pm.getLaunchIntentForPackage(hit.activityInfo.packageName)?.let {
                ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Opened ${hit.loadLabel(pm)}."
            } ?: "Could not launch ${hit.loadLabel(pm)}."
        } else "App '$rawName' not found on this phone."
    }

    private fun callPhone(ctx: Context, target: String): String {
        val num = resolvePhoneNumber(ctx, target)
        if (num.isEmpty()) return "Could not find phone number for '$target'. Make sure Contacts permission is granted or provide the number."
        val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        ctx.startActivity(Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$num")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return if (granted) "Calling $target ($num)." else "Opened dialer for $target ($num)."
    }

    private fun sendWhatsApp(ctx: Context, target: String, message: String): String {
        val num = resolvePhoneNumber(ctx, target)
        if (num.isEmpty()) return "Could not find phone number for '$target'."
        val url = "https://wa.me/${num.removePrefix("+")}?text=" + URLEncoder.encode(message, "UTF-8")
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Opened WhatsApp chat for $target with message."
    }

    private fun sendSms(ctx: Context, target: String, message: String): String {
        val num = resolvePhoneNumber(ctx, target)
        if (num.isEmpty()) return "Could not find phone number for '$target'."
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$num"))
            .putExtra("sms_body", message)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return "Opened SMS composer for $target."
    }

    private fun setFlashlight(ctx: Context, enabled: Boolean): String = try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cm.setTorchMode(cm.cameraIdList[0], enabled)
        if (enabled) "Flashlight turned ON." else "Flashlight turned OFF."
    } catch (e: Exception) { "Failed to toggle flashlight: ${e.message}" }

    private fun controlVolume(ctx: Context, action: String): String = try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        when (val a = action.trim().lowercase()) {
            "up" -> { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); "Volume increased." }
            "down" -> { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); "Volume decreased." }
            "mute" -> { am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI); "Media volume muted." }
            "max" -> { am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI); "Media volume set to maximum." }
            else -> {
                val pct = a.filter { it.isDigit() }.toIntOrNull()?.coerceIn(0, 100)
                if (pct != null) {
                    val v = (max * pct) / 100
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, v, AudioManager.FLAG_SHOW_UI)
                    "Media volume set to $pct%."
                } else "Unknown volume action '$action'."
            }
        }
    } catch (e: Exception) { "Failed to change volume: ${e.message}" }

    private fun setAlarm(ctx: Context, hour: Int, minute: Int, label: String): String = try {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            .putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            .putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Yastra Alarm" })
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        "Set alarm for %02d:%02d (%s).".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59), label.ifBlank { "Yastra Alarm" })
    } catch (e: Exception) { "Could not set alarm: ${e.message}" }

    private fun webSearch(ctx: Context, query: String): String {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Opened Google search for '$query'."
    }

    /** Executes a Gemini tool call on the Android device. */
    private fun executeTool(ctx: Context, mem: MemoryStore, name: String, args: JSONObject): String {
        val svc = MayaAccessibilityService.instance
        val needSvc = "Accessibility service is disabled. Ask user to enable Settings -> Accessibility -> Yastra Control."
        return when (name) {
            "open_app" -> openApp(ctx, args.optString("app_name"))
            "call_phone" -> callPhone(ctx, args.optString("target"))
            "send_whatsapp" -> sendWhatsApp(ctx, args.optString("target"), args.optString("message"))
            "send_sms" -> sendSms(ctx, args.optString("target"), args.optString("message"))
            "set_flashlight" -> setFlashlight(ctx, args.optBoolean("enabled", true))
            "control_volume" -> controlVolume(ctx, args.optString("action"))
            "set_alarm" -> setAlarm(ctx, args.optInt("hour", 7), args.optInt("minute", 0), args.optString("label"))
            "web_search" -> webSearch(ctx, args.optString("query"))
            "read_screen" -> svc?.screenText()?.ifBlank { "Screen has no readable text." } ?: needSvc
            "click_on_screen" -> svc?.let { if (it.clickText(args.optString("text"))) "Clicked '${args.optString("text")}'." else "Could not find '${args.optString("text")}' on screen." } ?: needSvc
            "type_on_screen" -> svc?.let { if (it.typeText(args.optString("text"))) "Typed text into focused field." else "No text input field is currently focused." } ?: needSvc
            "scroll_screen" -> svc?.let { val down = args.optString("direction", "down").lowercase() != "up"; it.swipe(down); if (down) "Scrolled down." else "Scrolled up." } ?: needSvc
            "press_system_button" -> svc?.let {
                when (args.optString("button").lowercase()) {
                    "back" -> { it.back(); "Pressed Back." }
                    "home" -> { it.home(); "Pressed Home." }
                    "recents" -> { it.recents(); "Opened Recents." }
                    "notifications" -> { it.notifications(); "Opened Notifications shade." }
                    else -> "Unknown system button."
                }
            } ?: needSvc
            "save_memory" -> {
                val added = mem.add(args.optString("label"), args.optString("category", "preference"))
                if (added) "Saved memory '${args.optString("label")}'." else "Memory already exists or was empty."
            }
            else -> "Unknown tool: $name"
        }
    }

    private fun toolDeclarations(): JSONArray {
        fun prop(type: String, desc: String) = JSONObject().put("type", type).put("description", desc)
        fun decl(name: String, desc: String, props: Map<String, JSONObject> = emptyMap(), req: List<String> = emptyList()): JSONObject {
            val o = JSONObject().put("name", name).put("description", desc)
            if (props.isNotEmpty()) {
                val p = JSONObject()
                props.forEach { (k, v) -> p.put(k, v) }
                val params = JSONObject().put("type", "OBJECT").put("properties", p)
                if (req.isNotEmpty()) params.put("required", JSONArray(req))
                o.put("parameters", params)
            }
            return o
        }
        return JSONArray().put(
            JSONObject().put("function_declarations", JSONArray().apply {
                put(decl("open_app", "Open an installed Android app by name (e.g., WhatsApp, YouTube, Camera, Settings, Chrome).",
                    mapOf("app_name" to prop("STRING", "Name of the app to open")), listOf("app_name")))
                put(decl("call_phone", "Place a phone call to a contact name or phone number.",
                    mapOf("target" to prop("STRING", "Contact name or phone number")), listOf("target")))
                put(decl("send_whatsapp", "Open WhatsApp with a pre-filled message for a contact name or phone number.",
                    mapOf("target" to prop("STRING", "Contact name or phone number"), "message" to prop("STRING", "Message text")), listOf("target", "message")))
                put(decl("send_sms", "Open SMS app with a pre-filled text message.",
                    mapOf("target" to prop("STRING", "Contact name or phone number"), "message" to prop("STRING", "SMS message text")), listOf("target", "message")))
                put(decl("set_flashlight", "Turn the phone flashlight/torch on or off.",
                    mapOf("enabled" to prop("BOOLEAN", "true to turn on, false to turn off")), listOf("enabled")))
                put(decl("control_volume", "Adjust media volume on the phone.",
                    mapOf("action" to prop("STRING", "One of: up, down, mute, max, or a percentage 0-100")), listOf("action")))
                put(decl("set_alarm", "Set an alarm on the phone.",
                    mapOf("hour" to prop("INTEGER", "Hour in 24-hour format (0-23)"), "minute" to prop("INTEGER", "Minute (0-59)"), "label" to prop("STRING", "Optional alarm label")), listOf("hour", "minute")))
                put(decl("web_search", "Search Google in the browser.",
                    mapOf("query" to prop("STRING", "Search query")), listOf("query")))
                put(decl("read_screen", "Read visible text and buttons on the current phone screen using Accessibility."))
                put(decl("click_on_screen", "Click/tap a visible button or text element on the current screen.",
                    mapOf("text" to prop("STRING", "Visible text on the button/item to tap")), listOf("text")))
                put(decl("type_on_screen", "Type text into the currently focused input box on screen.",
                    mapOf("text" to prop("STRING", "Text to type")), listOf("text")))
                put(decl("scroll_screen", "Scroll the current screen up or down.",
                    mapOf("direction" to prop("STRING", "down or up")), listOf("direction")))
                put(decl("press_system_button", "Press an Android system navigation button.",
                    mapOf("button" to prop("STRING", "One of: back, home, recents, notifications")), listOf("button")))
                put(decl("save_memory", "Save a durable personal fact about the user into Yastra Memory.",
                    mapOf("label" to prop("STRING", "Short fact label"), "category" to prop("STRING", "One of: person, preference, plan, project, device")), listOf("label", "category")))
            })
        )
    }

    /** Offline fallback when user has not set an API key yet. */
    fun local(ctx: Context, raw: String): String? {
        val q = raw.trim().lowercase()
        val svc = MayaAccessibilityService.instance
        fun needSvc(): String = "Yastra Control চালু করো — Settings -> Accessibility -> Yastra Control অন করো।"

        if (Regex("(torch|flash ?light|ফ্ল্যাশ|টর্চ)").containsMatchIn(q)) {
            return setFlashlight(ctx, !Regex("(off|bondho|বন্ধ)").containsMatchIn(q))
        }
        if (Regex("(read (the )?screen|screen (e|a) ki|স্ক্রিনে কি|স্ক্রিন পড়)").containsMatchIn(q)) {
            return svc?.screenText()?.ifBlank { "স্ক্রিনে কিছু পাইনি।" } ?: needSvc()
        }
        if (Regex("^(go )?back$|^(পিছনে|ফিরে যাও|back koro)").containsMatchIn(q)) return svc?.let { it.back(); "Back." } ?: needSvc()
        if (Regex("^(go )?home$|হোম|home e jao").containsMatchIn(q)) return svc?.let { it.home(); "Home." } ?: needSvc()
        if (Regex("scroll down|নিচে|niche").containsMatchIn(q)) return svc?.let { it.swipe(true); "Scroll down." } ?: needSvc()
        if (Regex("scroll up|উপরে|upore").containsMatchIn(q)) return svc?.let { it.swipe(false); "Scroll up." } ?: needSvc()
        Regex("^(click|tap|press|ক্লিক করো|চাপ)\\s+(.+)").find(q)?.let { m ->
            return svc?.let { if (it.clickText(m.groupValues[2])) "Clicked ${m.groupValues[2]}." else "'${m.groupValues[2]}' পাইনি।" } ?: needSvc()
        }
        Regex("^(type|write|লিখো|লেখো)\\s+(.+)").find(raw.trim(), 0)?.let { m ->
            return svc?.let { if (it.typeText(m.groupValues[2])) "লিখেছি।" else "কোনো টেক্সট বক্স ফোকাসে নেই।" } ?: needSvc()
        }
        if (openWords.any { q.contains(it) } && q.split(" ").size <= 6) {
            var name = q
            aliases.forEach { (k, v) -> name = name.replace(k, v) }
            openWords.forEach { name = name.replace(Regex("(^|\\s)${Regex.escape(it)}(\\s|$)"), " ") }
            name = name.trim()
            if (name.isNotEmpty()) {
                val res = openApp(ctx, name)
                if (res.startsWith("Opened ")) return res
            }
        }
        return null
    }

    /** Agentic Gemini call with native Function/Tool Calling and customizable model. */
    fun ai(ctx: Context, prefs: Prefs, mem: MemoryStore, text: String, image: Bitmap?, history: List<Pair<String, String>>): BrainResult {
        if (prefs.apiKey.isBlank()) {
            val offline = if (image == null) runCatching { local(ctx, text) }.getOrNull() else null
            return BrainResult(offline ?: "AI আর Tool Calling চালাতে Settings এ Gemini API Key দাও (aistudio.google.com/apikey)।")
        }
        val sys = "You are Yastra, a warm, fast, voice-first autonomous AI assistant on the user's Android phone. " +
            "Reply in the SAME language the user used (Bangla in Bengali script, or English; if Banglish, answer in Bangla). " +
            "Keep replies short, natural, and spoken-friendly with no markdown. " +
            "You have real phone control tools — ALWAYS call the appropriate tool(s) when the user asks to open apps, call, WhatsApp, SMS, set alarm, control volume/flashlight, search, read/click/type/scroll screen, or remember something. " +
            "Known memories: " + mem.nodes.joinToString("; ") { "${it.label} (${it.type})" } + "."

        val contents = JSONArray()
        history.takeLast(8).forEach { (role, t) ->
            contents.put(JSONObject().put("role", if (role == "user") "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", t))))
        }
        val userParts = JSONArray().put(JSONObject().put("text", text))
        if (image != null) {
            val bos = ByteArrayOutputStream(); image.compress(Bitmap.CompressFormat.JPEG, 80, bos)
            userParts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))))
        }
        contents.put(JSONObject().put("role", "user").put("parts", userParts))

        val tools = toolDeclarations()
        val toolLogs = ArrayList<String>()
        val modelId = prefs.model

        repeat(5) {
            val body = JSONObject()
                .put("contents", contents)
                .put("tools", tools)
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            val resp = try {
                val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 60000
                c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("x-goog-api-key", prefs.apiKey)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val raw = (if (c.responseCode in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
                if (c.responseCode !in 200..299) {
                    val err = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }.getOrDefault(raw.take(180))
                    return BrainResult("API error (${c.responseCode}) on $modelId: $err", toolLogs)
                }
                JSONObject(raw)
            } catch (e: Exception) {
                return BrainResult("নেটওয়ার্ক সমস্যা: ${e.message}", toolLogs)
            }

            val cand = resp.optJSONArray("candidates")?.optJSONObject(0) ?: return BrainResult("কোনো উত্তর পাওয়া যায়নি।", toolLogs)
            val modelContent = cand.optJSONObject("content") ?: return BrainResult("কোনো উত্তর পাওয়া যায়নি।", toolLogs)
            val parts = modelContent.optJSONArray("parts") ?: JSONArray()

            val functionCalls = ArrayList<JSONObject>()
            val textOut = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("functionCall")) functionCalls.add(p.getJSONObject("functionCall"))
                if (p.has("text")) textOut.append(p.getString("text"))
            }

            if (functionCalls.isEmpty()) {
                return BrainResult(textOut.toString().trim().ifEmpty { "কাজ শেষ।" }, toolLogs)
            }

            // Preserve exact model turn (including any thoughtSignature for Gemini 3.x)
            contents.put(modelContent)

            val responseParts = JSONArray()
            for (fc in functionCalls) {
                val fnName = fc.getString("name")
                val fnArgs = fc.optJSONObject("args") ?: JSONObject()
                val result = runCatching { executeTool(ctx, mem, fnName, fnArgs) }.getOrElse { "Tool error: ${it.message}" }
                toolLogs.add("$fnName → ${result.take(60)}")
                responseParts.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject().put("name", fnName).put("response", JSONObject().put("result", result))
                    )
                )
            }
            contents.put(JSONObject().put("role", "user").put("parts", responseParts))
        }
        return BrainResult("কাজগুলো সম্পন্ন হয়েছে।", toolLogs)
    }
}
