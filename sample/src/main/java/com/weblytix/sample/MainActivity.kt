package com.weblytix.sample

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import com.weblytix.analytics.Weblytix

/** Plays a short shopping session on its own, then opens the checkout screen. Launch with --ez crash true to test crash capture. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "Weblytix sample: sending events…"; textSize = 20f; setPadding(40, 80, 40, 40) })
        if (intent.getBooleanExtra("crash", false)) Handler(Looper.getMainLooper()).postDelayed({ throw IllegalStateException("sample crash for testing") }, 1500)
        if (intent.getBooleanExtra("crash", false)) return
        Weblytix.track("promotion_viewed", mapOf("promo_id" to "diwali", "promo_name" to "Diwali 20% off"))
        Weblytix.track("promotion_clicked", mapOf("promo_id" to "diwali", "promo_name" to "Diwali 20% off"))
        Weblytix.identify("u_sample_1", mapOf("plan" to "gold", "email" to "should-be-dropped@example.com"))
        Weblytix.track("product_viewed", mapOf("product_id" to "SKU1", "name" to "Red Shoes", "price" to 1499))
        Weblytix.track("product_added", mapOf("product_id" to "SKU1", "name" to "Red Shoes", "price" to 1499, "quantity" to 2), value = 2998.0)
        Weblytix.track("Bad Name!")                          // cleaned to bad_name_
        Weblytix.track("123", mapOf("x" to 1))               // ignored: must start with a letter
        Handler(Looper.getMainLooper()).postDelayed({ startActivity(Intent(this, CheckoutActivity::class.java)) }, 1000)
    }
}
