package com.weblytix.analytics

import android.app.Application
import android.content.Context
import android.util.Log

/**
 * Weblytix mobile analytics.
 *
 * ```
 * Weblytix.init(this, "wxa_…")                       // Application.onCreate
 * Weblytix.identify(user.id, mapOf("plan" to "gold")) // after login (your internal id, never email / phone)
 * Weblytix.track("order_completed", mapOf("order_id" to "A1"), value = 1499.0)
 * Weblytix.screen("Checkout")                          // Jetpack Compose screens (Activities are automatic)
 * Weblytix.reset()                                     // on logout
 * ```
 *
 * Safety promise: no method here ever throws, blocks the main thread or does network / disk work on it. Any internal
 * error is swallowed (and logged only with `debug = true`). The server can pause the SDK (kill switch).
 */
object Weblytix {
    internal const val TAG = "Weblytix"
    @Volatile internal var core: Core? = null

    /** Starts the SDK once, from Application.onCreate. Calling it again does nothing. */
    @JvmStatic @JvmOverloads
    fun init(context: Context, key: String, options: WeblytixOptions = WeblytixOptions()) = safe {
        if (core != null) return@safe
        val app = context.applicationContext as? Application ?: return@safe
        if (!key.startsWith("wxa_")) { Log.w(TAG, "Weblytix: the key must start with wxa_ (copy it from Weblytix → Mobile App → Apps & install)"); return@safe }
        core = Core(app, key, options).also { it.start() }
    }

    /** The logged-in user. Use your own internal id; ids that look like an email or phone number are dropped by the server. */
    @JvmStatic @JvmOverloads
    fun identify(userId: String, traits: Map<String, Any?> = emptyMap()) = safe { core?.identify(userId, traits) }

    /** One action. Use the Weblytix standard names (order_completed, product_added, lead …) where they fit. */
    @JvmStatic @JvmOverloads
    fun track(name: String, props: Map<String, Any?> = emptyMap(), value: Double? = null) = safe { core?.track(name, props, value) }

    /** A screen shown (for Jetpack Compose and other single-Activity apps). */
    @JvmStatic
    fun screen(name: String) = safe { core?.screen(name) }

    /** On logout: forgets the user and starts a new device id, so the next person on this phone is counted apart. */
    @JvmStatic
    fun reset() = safe { core?.reset() }

    /** Stops (true) or resumes (false) all collection on this device, and remembers it. */
    @JvmStatic
    fun optOut(out: Boolean) = safe { core?.setOptOut(out) }

    /** Sends what is queued now (it is also sent every few seconds and when the app goes to the background). */
    @JvmStatic
    fun flush() = safe { core?.flush() }

    internal inline fun safe(block: () -> Unit) {
        try { block() } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            if (core?.options?.debug == true) Log.w(TAG, "Weblytix internal error (ignored)", t)
        }
    }
}

/** Settings. The defaults are right for almost every app. */
data class WeblytixOptions @JvmOverloads constructor(
    /** Track every Activity as a screen (its class name without "Activity"). */
    val autoScreens: Boolean = true,
    /** Record app crashes (the exception type and message only), then let the app crash as usual. */
    val crashes: Boolean = true,
    /** Log what the SDK sends to Logcat. Keep false in release builds. */
    val debug: Boolean = false,
    /** Collector URL. Change only for testing. */
    val endpoint: String = "https://weblytix.in/api/app/collect",
)
