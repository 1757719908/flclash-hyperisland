package com.follow.clash

import android.app.Application
import android.content.Context
import com.follow.clash.common.GlobalState
import com.follow.clash.service.island.IslandStub

class FlClashApplication : Application() {
    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        GlobalState.init(this)
    }

    override fun onCreate() {
        super.onCreate()
        // Opening FlClash while the VPN is down should leave the island showing 未连接
        // instead of nothing at all. When the service is already up its own card is there,
        // and the stub leaves it alone.
        runCatching { IslandStub.publish(this) }
    }
}
