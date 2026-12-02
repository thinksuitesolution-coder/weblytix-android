package com.weblytix.sample

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import com.weblytix.analytics.Weblytix

class CheckoutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "Checkout"; textSize = 24f; setPadding(40, 80, 40, 40) })
        Weblytix.track("checkout_started", value = 2998.0)
        Weblytix.track("order_completed", mapOf("order_id" to "ORD-S1", "coupon" to "WELCOME10",
            "items" to listOf(mapOf("product_id" to "SKU1", "name" to "Red Shoes", "price" to 1499, "quantity" to 2))), value = 2998.0)
        Weblytix.flush()
    }
}
