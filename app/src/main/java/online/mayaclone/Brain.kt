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
