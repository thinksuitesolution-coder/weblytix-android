package com.weblytix.sample

import android.app.Application
import com.weblytix.analytics.Weblytix
import com.weblytix.analytics.WeblytixOptions

class SampleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Weblytix.init(this, BuildConfig.WX_KEY, WeblytixOptions(debug = true, endpoint = BuildConfig.WX_ENDPOINT))
    }
}
