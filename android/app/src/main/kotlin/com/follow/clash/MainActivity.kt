package com.follow.clash

import com.follow.clash.plugins.AppPlugin
import com.follow.clash.plugins.BatteryPlugin
import com.follow.clash.plugins.LinkPlugin
import com.follow.clash.plugins.ServicePlugin
import com.follow.clash.plugins.TilePlugin
import com.follow.clash.plugins.WifiSsidPlugin
import com.follow.clash.service.island.IslandStub
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        flutterEngine.plugins.add(AppPlugin())
        flutterEngine.plugins.add(BatteryPlugin())
        flutterEngine.plugins.add(LinkPlugin())
        flutterEngine.plugins.add(ServicePlugin())
        flutterEngine.plugins.add(TilePlugin())
        flutterEngine.plugins.add(WifiSsidPlugin())
        ServiceState.attachFlutterEngine(flutterEngine)
    }

    /**
     * Re-arm the disconnected Super Island on every resume: HyperOS cancels focus
     * notifications when the app goes to background / the process is recreated, and
     * [FlClashApplication.onCreate] only publishes once at cold start. force=true bypasses
     * isShowing() so a stale active notification with the island id cannot suppress it.
     */
    override fun onResume() {
        super.onResume()
        if (ServiceState.runState.value == RunState.STOPPED) {
            IslandStub.publish(applicationContext, force = true)
        }
    }

    override fun onDestroy() {
        flutterEngine?.let(ServiceState::detachFlutterEngine)
        super.onDestroy()
    }
}
