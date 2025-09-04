package com.key1993.new_ptz_app_viewr

object GstNative {
    init {
        try {
            android.util.Log.i("GstNative", "Loading gstbridge library...")
            System.loadLibrary("gstbridge")
            GstPlayer.isAvailable = true
            android.util.Log.i("GstNative", "gstbridge library loaded successfully")
        } catch (e: Throwable) {
            android.util.Log.e("GstNative", "Failed to load gstbridge library: ${e.message}")
            GstPlayer.isAvailable = false
        }
    }

    external fun init(gstRoot: String, libPath: String)
    external fun playUdpTs(url: String, surface: android.view.Surface)
    external fun playUdpTsEnhanced(url: String, surface: android.view.Surface, packetSize: Int, ttl: Int)
    external fun playRtpH264(url: String, surface: android.view.Surface)
    external fun playAudpMulticast(url: String, multicastGroup: String, port: Int, surface: android.view.Surface)
    external fun stop()
}


