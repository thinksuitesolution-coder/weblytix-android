# Weblytix Android SDK

Mobile analytics for [Weblytix](https://weblytix.in): users, screens, sales, offers and each logged-in user's activity.

```kotlin
// settings.gradle(.kts)
dependencyResolutionManagement { repositories { google(); mavenCentral(); maven { url = uri("https://jitpack.io") } } }

// app/build.gradle(.kts)
implementation("com.github.thinksuitesolution-coder:weblytix-android:1.0.0")
```

```kotlin
import com.weblytix.analytics.Weblytix

class App : Application() {
    override fun onCreate() { super.onCreate(); Weblytix.init(this, "wxa_…") }   // key: Weblytix → Mobile App → Apps & install
}

Weblytix.identify(user.id, mapOf("plan" to "gold"))   // after login: your internal id, never email or phone
Weblytix.track("order_completed", mapOf("order_id" to "A1"), value = 1499.0)
Weblytix.screen("Checkout")                            // Jetpack Compose screens (Activities are automatic)
Weblytix.reset()                                       // on logout
Weblytix.optOut(true)                                  // if the user turns analytics off
```

Automatic: installs, app opens, sessions, screens (Activities), app updates, crashes, install source (Google Play referrer).

Safety: no method throws or blocks the main thread; all work runs on one background thread. Events wait in a small
offline queue (max 1,000) and go in batches. No advertising ID, contacts or location are read. minSdk 21.

`sample/` is a tiny test app: `./gradlew :sample:installDebug -PwxKey=wxa_… -PwxEndpoint=http://10.0.2.2:3000/api/app/collect`.
