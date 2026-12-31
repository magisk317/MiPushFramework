package com.xiaomi.xmsf.services

import android.app.Service
import android.os.IBinder
import com.xiaomi.xmsf.stock.StockSurfaceSupport
import io.github.magisk317.mipush.runtime.service.KeepAliveRuntimeAdapter

class ServiceBoxService : Service() {
    private val binder = object : ISubProcBridge.Stub() {
        override fun notifyOnlineConfigChanged() {
            StockSurfaceSupport.recordStatEvent(this@ServiceBoxService, "service_box:online_config_changed")
            refreshOnlineConfig()
        }
    }

    override fun onCreate() {
        super.onCreate()
        refreshOnlineConfig()
    }

    override fun onDestroy() {
        KeepAliveRuntimeAdapter.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: android.content.Intent?): IBinder = binder

    private fun refreshOnlineConfig() {
        // Stock 7.5.29 no longer binds MainProcBridgeService. Read the same OnlineConfig keys
        // locally in the service process and keep the product-owned KeepAlive state synchronized.
        KeepAliveRuntimeAdapter.refreshOnlineConfig(this)
    }
}
