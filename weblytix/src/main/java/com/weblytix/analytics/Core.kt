package com.weblytix.analytics

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * The engine. Everything runs on one background thread (`worker`), in order, so state needs no locks.
 * Events wait in a small file queue (survives app restarts and offline periods) and go out in batches.
 */
internal class Core(private val app: Application, private val key: String, val options: WeblytixOptions) {
    private val worker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "weblytix").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val prefs: SharedPreferences = app.getSharedPreferences("weblytix_sdk", Context.MODE_PRIVATE)
    private val queue = Queue(File(app.filesDir, "weblytix/queue.jsonl"))
    private val random = SecureRandom()

    private var installId = ""
    private var userId: String? = null
    private var sessionId = ""
    private var lastActive = 0L
    private var started = 0
    private var sending = false
    private var failures = 0
    private val device: JSONObject by lazy { deviceInfo() }

    fun start() {
        worker.execute(guard {
            installId = prefs.getString("install", null) ?: newId("i").also { prefs.edit().putString("install", it).apply() }
            userId = prefs.getString("user", null)
            val version = appVersion()
            val prev = prefs.getString("version", null)
            if (prev != null && prev != version) enqueue("app_update", JSONObject().put("from", prev))
            prefs.edit().putString("version", version).apply()
            if (!prefs.getBoolean("first_open_done", false)) firstOpen()
        })
        app.registerActivityLifecycleCallbacks(Lifecycle())
        if (options.crashes) installCrashHandler()
        worker.scheduleWithFixedDelay(guard { flushNow() }, 15, 15, TimeUnit.SECONDS)
    }

    // ------------------------------------------------------------ public calls (from any thread)
    fun identify(id: String, traits: Map<String, Any?>) = worker.execute(guard {
        val clean = id.trim().take(64)
        if (clean.isEmpty()) return@guard
        userId = clean
        prefs.edit().putString("user", clean).apply()
        enqueue("identify", toJson(traits))
    })

    fun track(name: String, props: Map<String, Any?>, value: Double?) = worker.execute(guard { enqueue(cleanName(name) ?: return@guard, toJson(props), value) })

    fun screen(name: String) = worker.execute(guard { enqueue("screen_view", null, null, name.take(120)) })

    fun reset() = worker.execute(guard {
        flushNow()
        userId = null
        installId = newId("i")
        sessionId = ""
        prefs.edit().remove("user").putString("install", installId).apply()
    })

    fun setOptOut(out: Boolean) = worker.execute(guard {
        prefs.edit().putBoolean("opt_out", out).apply()
        if (out) queue.clear()
    })

    fun flush() = worker.execute(guard { flushNow() })

    // ------------------------------------------------------------ events
    private var lastScreen = ""

    private fun enqueue(name: String, props: JSONObject? = null, value: Double? = null, screen: String? = null) {
        if (prefs.getBoolean("opt_out", false) || paused()) return
        if (sessionId.isEmpty()) newSession()
        lastActive = System.currentTimeMillis()
        if (screen != null) lastScreen = screen
        val e = JSONObject().put("n", name).put("t", System.currentTimeMillis()).put("s", sessionId)
        if (lastScreen.isNotEmpty()) e.put("sc", lastScreen)
        userId?.let { e.put("u", it) }
        if (props != null && props.length() > 0) e.put("p", props)
        if (value != null && !value.isNaN() && !value.isInfinite()) e.put("v", value)
        if (options.debug) Log.d(Weblytix.TAG, "queued $e")
        queue.add(e.toString(), installId)
        if (queue.size() >= 20) flushNow()
    }

    private fun newSession() {
        sessionId = newId("s")
        enqueue("session_start")
    }

    private fun firstOpen() {
        // Ask Google Play where the install came from, then record first_open (once).
        var done = false
        fun record(referrer: String?) {
            if (done) return
            done = true
            enqueue("first_open", referrer?.let { JSONObject().put("referrer", it.take(500)) })
            prefs.edit().putBoolean("first_open_done", true).apply()
        }
        try {
            val client = InstallReferrerClient.newBuilder(app).build()
            client.startConnection(object : InstallReferrerStateListener {
                override fun onInstallReferrerSetupFinished(code: Int) {
                    worker.execute(guard {
                        val ref = if (code == InstallReferrerClient.InstallReferrerResponse.OK) try { client.installReferrer.installReferrer } catch (_: Exception) { null } else null
                        try { client.endConnection() } catch (_: Exception) { }
                        record(ref)
                    })
                }
                override fun onInstallReferrerServiceDisconnected() { worker.execute(guard { record(null) }) }
            })
            worker.schedule(guard { record(null) }, 5, TimeUnit.SECONDS)
        } catch (_: Throwable) {
            record(null) // no Play Store on this device, or the library was stripped
        }
    }

    // ------------------------------------------------------------ lifecycle: sessions and screens
    private inner class Lifecycle : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(a: Activity) {
            worker.execute(guard {
                started++
                if (started == 1) {
                    val now = System.currentTimeMillis()
                    if (sessionId.isEmpty() || now - lastActive > SESSION_GAP_MS) newSession()
                    enqueue("app_open")
                }
            })
        }
        override fun onActivityResumed(a: Activity) {
            if (!options.autoScreens) return
            val name = a.javaClass.simpleName.removeSuffix("Activity").ifEmpty { a.javaClass.simpleName }
            worker.execute(guard { enqueue("screen_view", null, null, name) })
        }
        override fun onActivityStopped(a: Activity) {
            worker.execute(guard {
                started = (started - 1).coerceAtLeast(0)
                lastActive = System.currentTimeMillis()
                if (started == 0) { enqueue("app_background"); flushNow(force = true) } // Android may freeze the app soon after this
            })
        }
        override fun onActivityCreated(a: Activity, b: Bundle?) {}
        override fun onActivityPaused(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        override fun onActivityDestroyed(a: Activity) {}
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                // Written straight to the queue file on the crashing thread: the process is about to die.
                val e = JSONObject().put("n", "app_crash").put("t", System.currentTimeMillis()).put("s", sessionId.ifEmpty { newId("s") })
                    .put("p", JSONObject().put("error", "${error.javaClass.name}: ${error.message ?: ""}".take(180)))
                if (lastScreen.isNotEmpty()) e.put("sc", lastScreen)
                userId?.let { e.put("u", it) }
                if (!prefs.getBoolean("opt_out", false)) queue.add(e.toString(), installId)
            } catch (_: Throwable) { }
            previous?.uncaughtException(thread, error)
        }
    }

    // ------------------------------------------------------------ sending
    private fun paused() = System.currentTimeMillis() < prefs.getLong("paused_until", 0)

    /** force: try now even while backing off (the app is going to the background and may be frozen). */
    private fun flushNow(force: Boolean = false) {
        if (sending || paused()) return
        if (force) lastFailAt = 0
        val batch = queue.peek(50, 56_000)
        if (batch.lines.isEmpty()) return
        sending = true
        try {
            val body = JSONObject()
                .put("k", key).put("b", app.packageName).put("i", batch.install.ifEmpty { installId })
                .put("sdk", "android/${BuildConfig.SDK_VERSION}").put("d", device)
                .put("e", JSONArray(batch.lines.map { JSONObject(it) }))
            val (status, reply) = post(body.toString())
            if (options.debug) Log.d(Weblytix.TAG, "sent ${batch.lines.size} events (first ${batch.lines.first().take(60)}) -> $status, queue ${queue.size()}")
            when {
                status == 200 -> {
                    queue.drop(batch.lines.size); failures = 0
                    val off = reply?.optBoolean("off") == true
                    if (off) { prefs.edit().putLong("paused_until", System.currentTimeMillis() + reply!!.optLong("retryAfter", 86_400) * 1000).apply(); queue.clear() }
                }
                status in 400..499 && status != 429 -> {
                    queue.drop(batch.lines.size) // a bad batch is never retried
                    if (options.debug) Log.w(Weblytix.TAG, "Weblytix rejected a batch: $status ${reply ?: ""}")
                }
                status == SKIPPED -> {}
                else -> failures++
            }
        } finally { sending = false }
        // Keep going while more is queued, but back off after failures (offline, server busy).
        if (failures == 0 && queue.size() > 0) worker.execute(guard { flushNow() })
    }

    private fun post(json: String): Pair<Int, JSONObject?> {
        if (failures > 0 && System.currentTimeMillis() - lastFailAt < (1L shl failures.coerceAtMost(6)) * 15_000) return SKIPPED to null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(options.endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 30_000; doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }
            if (code >= 500 || code == 429) lastFailAt = System.currentTimeMillis()
            code to (try { text?.let { JSONObject(it) } } catch (_: Exception) { null })
        } catch (_: Exception) {
            lastFailAt = System.currentTimeMillis(); 0 to null
        } finally { conn?.disconnect() }
    }
    private var lastFailAt = 0L

    // ------------------------------------------------------------ helpers
    private fun guard(block: () -> Unit): Runnable = Runnable { Weblytix.safe(block) }

    private fun newId(prefix: String): String {
        val b = ByteArray(12); random.nextBytes(b)
        return prefix + "_" + b.joinToString("") { "%02x".format(it) }
    }

    private fun appVersion(): String = try {
        @Suppress("DEPRECATION")
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "(unknown)"
    } catch (_: Exception) { "(unknown)" }

    private fun deviceInfo(): JSONObject = JSONObject()
        .put("os", "Android").put("osv", Build.VERSION.RELEASE).put("model", "${Build.MANUFACTURER} ${Build.MODEL}".take(60))
        .put("app", appVersion()).put("lang", Locale.getDefault().toLanguageTag())
        .put("tablet", app.resources.configuration.smallestScreenWidthDp >= 600)

    private fun cleanName(name: String): String? {
        val n = name.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]"), "_").take(40)
        return if (n.isNotEmpty() && n[0].isLetter()) n else { if (options.debug) Log.w(Weblytix.TAG, "Weblytix: event name \"$name\" ignored (use letters, digits, _)"); null }
    }

    private fun toJson(map: Map<String, Any?>): JSONObject {
        val o = JSONObject()
        for ((k, v) in map.entries.take(15)) {
            when (v) {
                null -> {}
                is Number, is Boolean, is String -> o.put(k, v)
                is Collection<*> -> o.put(k, JSONArray(v.take(20).map { if (it is Map<*, *>) JSONObject(it.entries.associate { (a, b) -> a.toString() to b }) else it.toString() }))
                else -> o.put(k, v.toString())
            }
        }
        return o
    }

    companion object {
        private const val SESSION_GAP_MS = 30 * 60_000L
        /** post() did not try: still backing off after a failure. */
        private const val SKIPPED = -1
    }
}

/** Append-only JSON-lines file, capped at 1,000 events (oldest dropped). Each line remembers the install id it was made under. */
internal class Queue(private val file: File) {
    private var lines: MutableList<String>? = null

    private fun load(): MutableList<String> {
        lines?.let { return it }
        val l = try { if (file.exists()) file.readLines().filter { it.isNotBlank() }.toMutableList() else mutableListOf() } catch (_: Exception) { mutableListOf() }
        lines = l; return l
    }
    private fun save() {
        try { file.parentFile?.mkdirs(); val tmp = File(file.path + ".tmp"); tmp.writeText(load().joinToString("\n")); tmp.renameTo(file) || run { file.writeText(load().joinToString("\n")); true } } catch (_: Exception) { }
    }

    @Synchronized fun add(event: String, install: String) {
        val l = load()
        l.add("$install\t$event")
        while (l.size > 1000) l.removeAt(0)
        save()
    }
    @Synchronized fun size() = load().size
    @Synchronized fun clear() { load().clear(); save() }
    @Synchronized fun drop(n: Int) { val l = load(); repeat(minOf(n, l.size)) { l.removeAt(0) }; save() }

    /** The oldest events that belong to one install id, up to n events / maxBytes. */
    @Synchronized fun peek(n: Int, maxBytes: Int): Batch {
        val l = load()
        if (l.isEmpty()) return Batch("", emptyList())
        val install = l[0].substringBefore('\t')
        val out = ArrayList<String>()
        var bytes = 0
        for (line in l) {
            if (line.substringBefore('\t') != install || out.size >= n) break
            val ev = line.substringAfter('\t')
            if (bytes + ev.length > maxBytes && out.isNotEmpty()) break
            out.add(ev); bytes += ev.length
        }
        return Batch(install, out)
    }
    class Batch(val install: String, val lines: List<String>)
}
