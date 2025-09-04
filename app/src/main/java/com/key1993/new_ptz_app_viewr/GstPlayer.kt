package com.key1993.new_ptz_app_viewr

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView

class GstPlayer(
    private val context: Context,
    private val surfaceView: SurfaceView,
    private val onStatus: (String) -> Unit
) : SurfaceHolder.Callback {

    companion object {
        // Flip this to true after native GStreamer is wired.
        var isAvailable: Boolean = false
    }
    
    private var pendingUdpUrl: String? = null

    init {
        surfaceView.holder.addCallback(this)
    }

    fun playUdp(url: String) {
        android.util.Log.i("GstPlayer", "playUdp called with URL: $url")
        if (!isAvailable) {
            android.util.Log.w("GstPlayer", "GStreamer not available")
            onStatus("GStreamer not initialized. Install SDK and enable native bridge.")
            return
        }
        val surface = surfaceView.holder.surface ?: run {
            android.util.Log.w("GstPlayer", "Surface not available - surface holder may not be ready yet")
            onStatus("Video surface not ready. Please wait...")
            // Store the URL to play when surface becomes ready
            pendingUdpUrl = url
            return
        }
        android.util.Log.d("GstPlayer", "Got surface successfully")

        // Parse UDP URL parameters for enhanced configuration
        val udpConfig = parseUdpParameters(url)
        android.util.Log.d("GstPlayer", "Parsed UDP config - packetSize: ${udpConfig.packetSize}, ttl: ${udpConfig.ttl}")

        if (url.startsWith("rtp://", ignoreCase = true)) {
            android.util.Log.i("GstPlayer", "Using RTP H.264 pipeline")
            GstNative.playRtpH264(url, surface)
        } else {
            android.util.Log.i("GstPlayer", "Using enhanced UDP TS pipeline")
            // Pass parsed parameters to native implementation
            GstNative.playUdpTsEnhanced(url, surface, udpConfig.packetSize, udpConfig.ttl)
        }
    }

    private data class UdpConfig(val packetSize: Int, val ttl: Int)

    private fun parseUdpParameters(url: String): UdpConfig {
        var packetSize = 1316 // Default MPEG-TS packet size
        var ttl = 1 // Default TTL

        android.util.Log.d("GstPlayer", "Parsing UDP parameters from URL: $url")

        try {
            val uri = android.net.Uri.parse(url)
            val query = uri.query
            android.util.Log.d("GstPlayer", "Query string: $query")

            if (query != null) {
                // Parse pkt_size parameter
                val pktSizeParam = query.split("&").find { it.startsWith("pkt_size=") }
                pktSizeParam?.let {
                    val size = it.substringAfter("=").toIntOrNull()
                    android.util.Log.d("GstPlayer", "Found pkt_size parameter: $size")
                    if (size != null && size > 0) {
                        packetSize = size
                        android.util.Log.d("GstPlayer", "Set packet size to: $packetSize")
                    }
                }

                // Parse ttl parameter
                val ttlParam = query.split("&").find { it.startsWith("ttl=") }
                ttlParam?.let {
                    val ttlValue = it.substringAfter("=").toIntOrNull()
                    android.util.Log.d("GstPlayer", "Found ttl parameter: $ttlValue")
                    if (ttlValue != null && ttlValue in 1..255) {
                        ttl = ttlValue
                        android.util.Log.d("GstPlayer", "Set TTL to: $ttl")
                    }
                }
            } else {
                android.util.Log.d("GstPlayer", "No query parameters found, using defaults")
            }
        } catch (e: Exception) {
            android.util.Log.w("GstPlayer", "Error parsing UDP parameters: ${e.message}")
            // Use defaults if parsing fails
        }

        android.util.Log.d("GstPlayer", "Final UDP config - packetSize: $packetSize, ttl: $ttl")
        return UdpConfig(packetSize, ttl)
    }

    fun playAudpMulticast(url: String, multicastGroup: String, port: Int) {
        if (!isAvailable) {
            onStatus("GStreamer not initialized. Install SDK and enable native bridge.")
            return
        }
        val surface = surfaceView.holder.surface ?: return
        GstNative.playAudpMulticast(url, multicastGroup, port, surface)
        onStatus("Playing AUDP multicast stream: $multicastGroup:$port")
    }

    fun stop() {
        if (!isAvailable) return
        GstNative.stop()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        android.util.Log.d("GstPlayer", "Surface created - checking for pending UDP stream")
        pendingUdpUrl?.let { url ->
            android.util.Log.i("GstPlayer", "Starting pending UDP stream: $url")
            pendingUdpUrl = null
            playUdp(url)
        }
    }
    
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        android.util.Log.d("GstPlayer", "Surface changed - format: $format, width: $width, height: $height")
    }
    
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        android.util.Log.d("GstPlayer", "Surface destroyed")
        pendingUdpUrl = null
    }
}


