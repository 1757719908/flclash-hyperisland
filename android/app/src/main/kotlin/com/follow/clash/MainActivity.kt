package com.follow.clash

import com.follow.clash.plugins.AppPlugin
import com.follow.clash.plugins.BatteryPlugin
import com.follow.clash.plugins.LinkPlugin
import com.follow.clash.plugins.ServicePlugin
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
        flutterEngine.plugins.add(WifiSsidPlugin())
        ServiceState.attachFlutterEngine(flutterEngine)
    }

    override fun onDestroy() {
        flutterEngine?.let(ServiceState::detachFlutterEngine)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        IslandStub.setUiVisible(true)
        // Re-post the disconnected card after the app returns to the foreground.
        // IslandStub checks the live frame first so a connected card is never replaced.
        runCatching { IslandStub.publish(applicationContext, force = true) }
    }

    override fun onStop() {
        IslandStub.setUiVisible(false)
        // Leaving the foreground with no VPN service behind removes the card; a live
        // connected frame is left alone by IslandStub.dismiss.
        runCatching { IslandStub.dismiss(applicationContext) }
        super.onStop()
    }
}
