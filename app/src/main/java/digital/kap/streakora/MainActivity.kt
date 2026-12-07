package digital.kap.streakora

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private var hc: HealthConnectClient? = null
    private val perms = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    private lateinit var permLauncher: ActivityResultLauncher<Set<String>>

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        web = WebView(this)
        web.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        @Suppress("DEPRECATION")
        s.databaseEnabled = true
        s.cacheMode = WebSettings.LOAD_DEFAULT
        web.addJavascriptInterface(Bridge(), "Android")
        web.loadUrl("file:///android_asset/streakora.html")
        setContentView(web)

        if (HealthConnectClient.getSdkStatus(this) == HealthConnectClient.SDK_AVAILABLE) {
            try { hc = HealthConnectClient.getOrCreate(this) } catch (_: Exception) {}
        }

        permLauncher = registerForActivityResult(
            PermissionController.createRequestPermissionResultContract()
        ) { granted ->
            if (granted.containsAll(perms)) readSteps()
        }
    }

    override fun onResume() {
        super.onResume()
        val client = hc ?: return
        lifecycleScope.launch {
            try {
                if (client.permissionController.getGrantedPermissions().containsAll(perms)) readSteps()
            } catch (_: Exception) {}
        }
    }

    private fun ensureAndRead() {
        val client = hc ?: return
        lifecycleScope.launch {
            try {
                val granted = client.permissionController.getGrantedPermissions()
                if (granted.containsAll(perms)) readSteps() else permLauncher.launch(perms)
            } catch (_: Exception) {}
        }
    }

    private fun readSteps() {
        val client = hc ?: return
        lifecycleScope.launch {
            try {
                val zone = ZoneId.systemDefault()
                val start = LocalDate.now().atStartOfDay(zone).toInstant()
                val end = Instant.now()
                val resp = client.aggregate(
                    AggregateRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(start, end)
                    )
                )
                val steps = resp[StepsRecord.COUNT_TOTAL] ?: 0L
                runOnUiThread {
                    web.evaluateJavascript("window.setSteps($steps)", null)
                }
            } catch (_: Exception) {}
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun available(): Boolean = hc != null

        @JavascriptInterface
        fun syncSteps() { runOnUiThread { ensureAndRead() } }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
