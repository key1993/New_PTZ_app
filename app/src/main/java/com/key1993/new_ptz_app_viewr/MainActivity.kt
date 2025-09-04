package com.key1993.new_ptz_app_viewr

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper

import android.util.Log
import android.view.View
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

class MainActivity : AppCompatActivity(), Player.Listener {

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var urlEditText: EditText
    private lateinit var playButton: Button
    private lateinit var pauseButton: Button
    private lateinit var stopButton: Button
    private lateinit var muteButton: Button
    private lateinit var infoButton: Button
    private lateinit var historyButton: Button
    private lateinit var statusTextView: TextView
    private lateinit var gstSurfaceView: SurfaceView
    private var gstPlayer: GstPlayer? = null
    private var vlcPlayer: LibVlcPlayer? = null
    private lateinit var ptzControlsLayout: LinearLayout
    private var gstSurfaceReady = false
    private var pendingStreamUrl: String? = null
    private lateinit var ptzUpButton: Button
    private lateinit var ptzDownButton: Button
    private lateinit var ptzLeftButton: Button
    private lateinit var ptzRightButton: Button
    private lateinit var ptzHomeButton: Button
    private lateinit var ptzZoomInButton: Button
    private lateinit var ptzZoomOutButton: Button

    private lateinit var sharedPreferences: SharedPreferences
    private val PREFS_NAME = "StreamHistory"
    private val HISTORY_KEY = "recent_streams"
    private val MAX_HISTORY_ITEMS = 10

    private var isPlaying = false
    private var isPaused = false
    private var isMuted = false
    private var currentUrl = ""
    private var triedAlternativeUdp = false
    private var multicastLock: WifiManager.MulticastLock? = null

    private fun acquireMulticastLock() {
        try {
            val wifiManager = getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifiManager.createMulticastLock("PTZ_App_Multicast_Lock")
            multicastLock?.setReferenceCounted(true)
            multicastLock?.acquire()
            Log.d("MainActivity", "Multicast lock acquired")
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to acquire multicast lock", e)
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.release()
            multicastLock = null
            Log.d("MainActivity", "Multicast lock released")
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to release multicast lock", e)
        }
    }

    private fun ensureSurfaceViewReady() {
        try {
            // Ensure SurfaceView has proper layout parameters
            val layoutParams = gstSurfaceView.layoutParams
            if (layoutParams != null) {
                layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT
                layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
                gstSurfaceView.layoutParams = layoutParams
            }

            // Check SurfaceView visibility and dimensions
            android.util.Log.d("MainActivity", "SurfaceView visibility: ${gstSurfaceView.visibility}")
            android.util.Log.d("MainActivity", "SurfaceView width: ${gstSurfaceView.width}, height: ${gstSurfaceView.height}")
            android.util.Log.d("MainActivity", "SurfaceView measured width: ${gstSurfaceView.measuredWidth}, measured height: ${gstSurfaceView.measuredHeight}")

            // Force surface recreation if needed
            if (gstSurfaceView.holder.surface == null) {
                android.util.Log.d("MainActivity", "Surface is null, requesting new surface")
                gstSurfaceView.holder.setType(android.view.SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS)
                gstSurfaceView.holder.setFormat(android.graphics.PixelFormat.RGB_565)
            }

            // Make sure SurfaceView is visible for LibVLC streams
            gstSurfaceView.visibility = View.VISIBLE

            android.util.Log.d("MainActivity", "SurfaceView configured for video playback")
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Error configuring SurfaceView", e)
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    // Supported protocols
    private val supportedProtocols = arrayOf("rtsp://", "udp://", "rtp://", "audp://", "http://", "https://", "rtmp://", "tcp://")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        initializeViews()
        // Initialize native bridge (optional until pipeline is implemented)
        try {
            android.util.Log.i("MainActivity", "Initializing GStreamer...")
            val libPath = applicationInfo.nativeLibraryDir
            android.util.Log.d("MainActivity", "Native library path: $libPath")
            GstNative.init("C:/gstreamer/Android/1.24.13/universal", libPath)
            android.util.Log.i("MainActivity", "GStreamer initialization completed")
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "Failed to initialize GStreamer: ${e.message}")
        }
        initializeExoPlayer()
        setupListeners()
    }

    private fun initializeViews() {
        playerView = findViewById(R.id.playerView)
        gstSurfaceView = findViewById(R.id.gstSurfaceView)
        urlEditText = findViewById(R.id.urlEditText)
        playButton = findViewById(R.id.playButton)
        pauseButton = findViewById(R.id.pauseButton)
        stopButton = findViewById(R.id.stopButton)
        muteButton = findViewById(R.id.muteButton)
        infoButton = findViewById(R.id.infoButton)
        historyButton = findViewById(R.id.historyButton)
        statusTextView = findViewById(R.id.statusTextView)

        // PTZ Controls
        ptzControlsLayout = findViewById(R.id.ptzControlsLayout)
        ptzUpButton = findViewById(R.id.ptzUpButton)
        ptzDownButton = findViewById(R.id.ptzDownButton)
        ptzLeftButton = findViewById(R.id.ptzLeftButton)
        ptzRightButton = findViewById(R.id.ptzRightButton)
        ptzHomeButton = findViewById(R.id.ptzHomeButton)
        ptzZoomInButton = findViewById(R.id.ptzZoomInButton)
        ptzZoomOutButton = findViewById(R.id.ptzZoomOutButton)

        sharedPreferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Players
        gstPlayer = GstPlayer(this, gstSurfaceView) { msg -> updateStatus(msg) }

        // Initialize LibVLC player with error handling
        try {
            vlcPlayer = LibVlcPlayer(this, gstSurfaceView) { msg -> updateStatus(msg) }
            android.util.Log.i("MainActivity", "LibVlcPlayer initialized successfully")
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Failed to initialize LibVlcPlayer", e)
            vlcPlayer = null
            Toast.makeText(this, "LibVLC initialization failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
        }



        // Prepare GST surface holder with proper lifecycle management
        gstSurfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                android.util.Log.i("MainActivity", "GST Surface created - surface: ${holder.surface}")
                gstSurfaceReady = true

                // Configure surface for video playback
                holder.setType(android.view.SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS)
                holder.setFormat(android.graphics.PixelFormat.RGB_565)

                // If there's a pending stream, start it now
                pendingStreamUrl?.let { url ->
                    android.util.Log.i("MainActivity", "Starting pending stream: $url")
                    startPendingGstStream(url)
                    pendingStreamUrl = null
                }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                android.util.Log.d("MainActivity", "GST Surface changed - format: $format, width: $width, height: $height, surface: ${holder.surface}")
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                android.util.Log.i("MainActivity", "GST Surface destroyed")
                gstSurfaceReady = false
                gstPlayer?.stop()
                vlcPlayer?.stop() // Also stop VLC player on surface destroy
            }
        })
    }

    private fun initializeExoPlayer() {
        exoPlayer = ExoPlayer.Builder(this)
            .setUseLazyPreparation(true)
            .build()

        // Set up PlayerView
        playerView.player = exoPlayer
        exoPlayer.addListener(this)

        // Configure player for streaming
        exoPlayer.setHandleAudioBecomingNoisy(true)
        exoPlayer.setWakeMode(androidx.media3.common.C.WAKE_MODE_NETWORK)
    }

    // Duplicate multicast lock methods removed - using the properly implemented ones above

    private fun startPendingGstStream(url: String) {
        android.util.Log.d("MainActivity", "Starting GST stream: $url")
        gstPlayer?.playUdp(url)
        updateStatus("Starting UDP stream...")
    }

    private fun parseAudpUrl(url: String): Pair<String, Int>? {
        // Parse AUDP URL format: audp://multicast-group:port
        if (!url.startsWith("audp://", ignoreCase = true)) return null

        val uri = Uri.parse(url)
        val host = uri.host ?: return null
        val port = uri.port

        // Validate multicast group address (224.0.0.0 - 239.255.255.255)
        val parts = host.split(".")
        if (parts.size != 4) return null

        try {
            val firstOctet = parts[0].toInt()
            if (firstOctet < 224 || firstOctet > 239) return null
            if (port == -1) return Pair(host, 5004) // Default AUDP port
            return Pair(host, port)
        } catch (e: NumberFormatException) {
            return null
        }
    }

    private fun createMediaItemForUrl(url: String): MediaItem {
        val uri = Uri.parse(url)

        return when {
            url.startsWith("udp://", ignoreCase = true) -> {
                // Try different approaches for UDP multicast streams
                // First try MPEG-TS (Transport Stream)
                MediaItem.Builder()
                    .setUri(uri)
                    .setMimeType("video/mp2t")
                    .build()
            }
            url.startsWith("rtsp://", ignoreCase = true) -> {
                // RTSP streams work with default configuration
                MediaItem.fromUri(uri)
            }
            url.startsWith("rtp://", ignoreCase = true) -> {
                // RTP streams
                MediaItem.Builder()
                    .setUri(uri)
                    .setMimeType("video/mp2t")
                    .build()
            }
            else -> {
                // Default configuration for other protocols
                MediaItem.fromUri(uri)
            }
        }
    }

    // Removed Exo UDP media source; UDP is handled by GStreamer path

    private fun tryAlternativeUdpPlayback(url: String) {
        if (triedAlternativeUdp) {
            // Already tried alternative method, give up
            updateStatus("UDP stream format not supported")
            Toast.makeText(this, "UDP stream format not supported. Try RTSP instead.", Toast.LENGTH_LONG).show()
            stopStream()
            return
        }

        triedAlternativeUdp = true
        updateStatus("Trying alternative UDP configuration...")

        try {
            // Stop current playback first
            exoPlayer.stop()
            exoPlayer.clearMediaItems()

            // Small delay to ensure clean state
            handler.postDelayed({
                try {
                    // Try without explicit MIME type (let ExoPlayer auto-detect)
                    // Switch to GST path as final fallback
                    acquireMulticastLock()
                    playerView.visibility = View.GONE
                    gstSurfaceView.visibility = View.VISIBLE
                    gstPlayer?.playUdp(url)
                    updateStatus("Alternative UDP via GStreamer started")
                } catch (e: Exception) {
                    updateStatus("Alternative UDP method failed: ${e.message}")
                    Toast.makeText(this, "UDP stream format not supported. Try RTSP instead.", Toast.LENGTH_LONG).show()
                    stopStream()
                }
            }, 500)
        } catch (e: Exception) {
            updateStatus("Failed to reset player for alternative method: ${e.message}")
            stopStream()
        }
    }



    private fun setupListeners() {
        playButton.setOnClickListener {
            if (isPlaying && !isPaused) {
                pauseStream()
            } else {
                playStream()
            }
        }

        pauseButton.setOnClickListener {
            if (isPlaying) {
                pauseStream()
            }
        }

        stopButton.setOnClickListener {
            stopStream()
        }

        muteButton.setOnClickListener {
            toggleMute()
        }

        infoButton.setOnClickListener {
            displayCodecInfo()
        }

        historyButton.setOnClickListener {
            showStreamHistory()
        }

        // PTZ Control listeners
        ptzUpButton.setOnClickListener { sendPTZCommand("up") }
        ptzDownButton.setOnClickListener { sendPTZCommand("down") }
        ptzLeftButton.setOnClickListener { sendPTZCommand("left") }
        ptzRightButton.setOnClickListener { sendPTZCommand("right") }
        ptzHomeButton.setOnClickListener { sendPTZCommand("home") }
        ptzZoomInButton.setOnClickListener { sendPTZCommand("zoomin") }
        ptzZoomOutButton.setOnClickListener { sendPTZCommand("zoomout") }
    }

    private fun validateUrl(url: String): Boolean {
        if (url.isEmpty()) return false

        // Check if URL starts with supported protocol
        for (protocol in supportedProtocols) {
            if (url.startsWith(protocol, ignoreCase = true)) {
                return true
            }
        }

        // If no protocol specified, assume HTTP
        if (!url.contains("://")) {
            return true
        }

        return false
    }

    private fun getProtocolFromUrl(url: String): String {
        for (protocol in supportedProtocols) {
            if (url.startsWith(protocol, ignoreCase = true)) {
                return when (protocol) {
                    "audp://" -> "AUDP"
                    else -> protocol.removeSuffix("://").uppercase()
                }
            }
        }
        return "HTTP"
    }

    private fun playStream() {
        val url = urlEditText.text.toString().trim()
        if (url.isEmpty()) {
            Toast.makeText(this, "Please enter a stream URL", Toast.LENGTH_SHORT).show()
            return
        }

        if (!validateUrl(url)) {
            Toast.makeText(this, "Invalid URL format. Supported protocols: RTSP, UDP, RTP, AUDP, HTTP, HTTPS, RTMP", Toast.LENGTH_LONG).show()
            return
        }

        try {
            // Ensure SurfaceView is properly configured for video playback
            ensureSurfaceViewReady()

            // Add protocol if missing
            var finalUrl = url
            if (!url.contains("://")) {
                finalUrl = "http://$url"
            }

            currentUrl = finalUrl
            triedAlternativeUdp = false  // Reset UDP alternative flag for new stream
            val protocol = getProtocolFromUrl(finalUrl)

            updateStatus("Connecting to $protocol stream...")
            updateControlButtons(true)

            // Check for PTZ capability
            val hasPTZ = detectPTZCapability(finalUrl)
            enablePTZControls(hasPTZ)

            // Select source per protocol
            when {
                finalUrl.startsWith("audp://", ignoreCase = true) -> {
                    android.util.Log.i("MainActivity", "Detected AUDP protocol: $finalUrl")
                    // Handle AUDP multicast streams
                    val audpInfo = parseAudpUrl(finalUrl)
                    if (audpInfo != null) {
                        android.util.Log.d("MainActivity", "Parsed AUDP info - group: ${audpInfo.first}, port: ${audpInfo.second}")
                        acquireMulticastLock()
                        playerView.visibility = View.GONE
                        gstSurfaceView.visibility = View.VISIBLE
                        gstPlayer?.playAudpMulticast(finalUrl, audpInfo.first, audpInfo.second)
                        updateStatus("Connecting to AUDP multicast stream...")
                    } else {
                        android.util.Log.e("MainActivity", "Failed to parse AUDP URL: $finalUrl")
                        updateStatus("Invalid AUDP URL format")
                        Toast.makeText(this, "Invalid AUDP URL format. Expected: audp://multicast-group:port", Toast.LENGTH_LONG).show()
                        return
                    }
                }
                finalUrl.startsWith("udp://", ignoreCase = true) -> {
                    android.util.Log.i("MainActivity", "Detected UDP protocol: $finalUrl (LibVLC - GStreamer missing UDP plugin)")
                    try {
                        acquireMulticastLock()
                        
                        // Use LibVLC for UDP streams (GStreamer missing UDP plugin)
                        android.util.Log.d("MainActivity", "Using LibVLC for UDP stream")
                        playerView.visibility = View.GONE
                        gstSurfaceView.visibility = View.VISIBLE
                        gstSurfaceView.bringToFront()
                        gstSurfaceView.requestLayout()
                        
                        // LibVLC with auto-detect for UDP streams
                        vlcPlayer?.init(listOf("--network-caching=0", "--live-caching=0"))
                        vlcPlayer?.play(finalUrl)
                        
                        android.util.Log.d("MainActivity", "LibVLC UDP playback initiated")
                    } catch (e: Exception) {
                        android.util.Log.e("MainActivity", "LibVLC UDP playback failed", e)
                        updateStatus("LibVLC error: ${e.message ?: "Unknown error"}")
                        Toast.makeText(this, "LibVLC playback failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                        stopStream()
                    }
                }
                finalUrl.startsWith("rtp://", ignoreCase = true) -> {
                    android.util.Log.i("MainActivity", "Detected RTP protocol: $finalUrl (LibVLC)")
                    try {
                        acquireMulticastLock()
                        
                        // Ensure proper view switching for LibVLC
                        android.util.Log.d("MainActivity", "Switching to SurfaceView for LibVLC playback")
                        playerView.visibility = View.GONE
                        gstSurfaceView.visibility = View.VISIBLE
                        gstSurfaceView.bringToFront()
                        gstSurfaceView.requestLayout()
                        
                        // LibVLC plays directly on SurfaceView
                        vlcPlayer?.init(listOf("--network-caching=800"))
                        // Don't call stop here - let LibVLC handle media changes internally
                        vlcPlayer?.play(finalUrl)
                        
                        android.util.Log.d("MainActivity", "LibVLC RTP playback initiated")
                    } catch (e: Exception) {
                        android.util.Log.e("MainActivity", "LibVLC RTP playback failed", e)
                        updateStatus("LibVLC error: ${e.message ?: "Unknown error"}")
                        Toast.makeText(this, "LibVLC playback failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                        stopStream()
                    }
                }
                finalUrl.startsWith("rtsp://", ignoreCase = true) -> {
                    android.util.Log.i("MainActivity", "Routing RTSP to LibVLC: $finalUrl")
                    try {
                        // Ensure proper view switching for LibVLC
                        android.util.Log.d("MainActivity", "Switching to SurfaceView for LibVLC RTSP playback")
                        playerView.visibility = View.GONE
                        gstSurfaceView.visibility = View.VISIBLE
                        gstSurfaceView.bringToFront()
                        gstSurfaceView.requestLayout()
                        
                        vlcPlayer?.init(listOf("--network-caching=800"))
                        vlcPlayer?.play(finalUrl)
                        
                        android.util.Log.d("MainActivity", "LibVLC RTSP playback initiated")
                    } catch (e: Exception) {
                        android.util.Log.e("MainActivity", "LibVLC RTSP playback failed", e)
                        updateStatus("LibVLC RTSP error: ${e.message ?: "Unknown error"}")
                        Toast.makeText(this, "LibVLC RTSP playback failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                        stopStream()
                    }
                }
                else -> {
                    android.util.Log.i("MainActivity", "Using ExoPlayer for URL: $finalUrl")
                    // Create MediaItem for ExoPlayer with protocol-specific configuration
                    val mediaItem = createMediaItemForUrl(finalUrl)
                    // Set media item and prepare
                    exoPlayer.setMediaItem(mediaItem)
                    exoPlayer.prepare()
                    // Start playback
                    exoPlayer.play()
                    playerView.visibility = View.VISIBLE
                    gstSurfaceView.visibility = View.GONE
                }
            }
            isPlaying = true
            isPaused = false
            playButton.text = "Pause"
            updateStatus("Starting playback...")

        } catch (e: Exception) {
            updateStatus("Error: ${e.message}")
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun pauseStream() {
        if (isPlaying) {
            if (isPaused) {
                exoPlayer.play()
                isPaused = false
                playButton.text = "Pause"
                updateStatus("Playing")
            } else {
                exoPlayer.pause()
                isPaused = true
                playButton.text = "Resume"
                updateStatus("Paused")
            }
        }
    }

    private fun stopStream() {
        try {
            android.util.Log.d("MainActivity", "Stopping all streams")
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            releaseMulticastLock()
            gstPlayer?.stop()
            vlcPlayer?.stop()
            playerView.visibility = View.VISIBLE
            gstSurfaceView.visibility = View.GONE

            // Clear any pending streams
            pendingStreamUrl = null
            android.util.Log.d("MainActivity", "Cleared pending streams on stop")
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Error stopping streams", e)
        }

        isPlaying = false
        isPaused = false
        currentUrl = ""
        playButton.text = "Play"
        updateControlButtons(false)
        enablePTZControls(false)
        updateStatus("Stream stopped")
    }

    private fun toggleMute() {
        isMuted = !isMuted
        exoPlayer.volume = if (isMuted) 0f else 1f
        muteButton.text = if (isMuted) "Unmute" else "Mute"
        updateStatus(if (isMuted) "Muted" else "Unmuted")
    }

    private fun updateControlButtons(enabled: Boolean) {
        pauseButton.isEnabled = enabled
        stopButton.isEnabled = enabled
        muteButton.isEnabled = enabled
        infoButton.isEnabled = enabled
    }

    private fun updateStatus(status: String) {
        handler.post {
            statusTextView.text = status
        }
    }

    private fun getStreamInfo(): String {
        return try {
            val duration = exoPlayer.duration
            val currentPosition = exoPlayer.currentPosition
            val isPlaying = exoPlayer.isPlaying

            val info = StringBuilder()
            info.append("Duration: ${if (duration > 0) "${duration / 1000}s" else "Unknown"}")
            info.append(" | Position: ${currentPosition / 1000}s")
            info.append(" | Playing: $isPlaying")
            info.append(" | Protocol: ${getProtocolFromUrl(currentUrl)}")

            info.toString()
        } catch (e: Exception) {
            "Error getting stream info: ${e.message}"
        }
    }

    private fun displayCodecInfo() {
        val info = getStreamInfo()
        updateStatus(info)
        Toast.makeText(this, info, Toast.LENGTH_LONG).show()
    }

    private fun saveStreamToHistory(url: String) {
        val historySet = getStreamHistory().toMutableSet()
        historySet.add(url) // Add new URL

        // Keep only the most recent items
        val recentHistory = historySet.toList().takeLast(MAX_HISTORY_ITEMS)

        sharedPreferences.edit()
            .putStringSet(HISTORY_KEY, recentHistory.toSet())
            .apply()
    }

    private fun getStreamHistory(): List<String> {
        return sharedPreferences.getStringSet(HISTORY_KEY, emptySet())?.toList() ?: emptyList()
    }

    private fun showStreamHistory() {
        val history = getStreamHistory()
        if (history.isEmpty()) {
            Toast.makeText(this, "No stream history available", Toast.LENGTH_SHORT).show()
            return
        }

        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, history.reversed())

        AlertDialog.Builder(this)
            .setTitle("Stream History")
            .setAdapter(adapter) { _, which ->
                val selectedUrl = history.reversed()[which]
                urlEditText.setText(selectedUrl)
                Toast.makeText(this, "URL loaded: $selectedUrl", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear History") { _, _ ->
                clearStreamHistory()
            }
            .show()
    }

    private fun clearStreamHistory() {
        sharedPreferences.edit().remove(HISTORY_KEY).apply()
        Toast.makeText(this, "Stream history cleared", Toast.LENGTH_SHORT).show()
    }

    private fun sendPTZCommand(command: String) {
        if (!isPTZEnabled()) {
            Toast.makeText(this, "PTZ controls not available for this stream", Toast.LENGTH_SHORT).show()
            return
        }

        val ptzUrl = generatePTZUrl(command)
        if (ptzUrl.isNotEmpty()) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    sendHttpRequest(ptzUrl)
                    handler.post {
                        Toast.makeText(this@MainActivity, "PTZ $command command sent", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    handler.post {
                        Toast.makeText(this@MainActivity, "PTZ command failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun isPTZEnabled(): Boolean {
        return ptzControlsLayout.visibility == View.VISIBLE && currentUrl.isNotEmpty()
    }

    private fun generatePTZUrl(command: String): String {
        if (currentUrl.isEmpty()) return ""

        // Extract base URL from stream URL
        val uri = Uri.parse(currentUrl)
        val baseUrl = "${uri.scheme}://${uri.host}:${uri.port}"

        // Different camera brands use different control URLs
        // This is a simplified implementation - in a real app, you'd detect the camera type
        return when (command) {
            "up" -> "$baseUrl/cgi-bin/ptzctrl.cgi?ptzcmd&ptz_move_up"
            "down" -> "$baseUrl/cgi-bin/ptzctrl.cgi?ptzcmd&ptz_move_down"
            "left" -> "$baseUrl/cgi-bin/ptzctrl.cgi?ptzcmd&ptz_move_left"
            "right" -> "$baseUrl/cgi-bin/ptzctrl.cgi?ptzcmd&ptz_move_right"
            "home" -> "$baseUrl/cgi-bin/ptzctrl.cgi?ptzcmd&ptz_goto_home"
            "zoomin" -> "$baseUrl/cgi-bin/ptzctrl.cgi?ptzcmd&ptz_zoom_in"
            "zoomout" -> "$baseUrl/cgi-bin/ptzctrl.cgi?ptzcmd&ptz_zoom_out"
            else -> ""
        }
    }

    private fun sendHttpRequest(url: String) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 5000
        connection.readTimeout = 5000

        val responseCode = connection.responseCode
        connection.disconnect()

        if (responseCode != HttpURLConnection.HTTP_OK) {
            throw Exception("HTTP $responseCode")
        }
    }

    private fun enablePTZControls(enable: Boolean) {
        ptzControlsLayout.visibility = if (enable) View.VISIBLE else View.GONE
    }

    private fun detectPTZCapability(url: String): Boolean {
        // Simple detection based on common PTZ camera URL patterns
        // In a real implementation, you might try to query the camera's ONVIF capabilities
        val ptzPatterns = listOf(
            "rtsp://.*hikvision.*",
            "rtsp://.*dahua.*",
            "rtsp://.*axis.*",
            "rtsp://.*ptz.*",
            "http://.*cgi-bin.*"
        )

        return ptzPatterns.any { Pattern.matches(it, url) }
    }



    override fun onDestroy() {
        super.onDestroy()
        exoPlayer.release()
        releaseMulticastLock()
        vlcPlayer?.release()
    }

    override fun onStop() {
        super.onStop()
        if (isPlaying) {
            exoPlayer.pause()
        }
        vlcPlayer?.stop()
    }

    override fun onResume() {
        super.onResume()
        if (isPlaying && !isPaused) {
            exoPlayer.play()
        }
    }

    // ExoPlayer Listener implementation
    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_READY -> {
                updateStatus("Playing - ${getProtocolFromUrl(currentUrl)} stream")
                // Save to history when stream starts successfully
                saveStreamToHistory(currentUrl)
                // Display stream info after a short delay
                handler.postDelayed({
                    val info = getStreamInfo()
                    updateStatus("Playing - ${getProtocolFromUrl(currentUrl)} | $info")
                }, 2000)
            }
            Player.STATE_BUFFERING -> {
                updateStatus("Buffering...")
            }
            Player.STATE_ENDED -> {
                updateStatus("Stream ended")
                stopStream()
            }
            Player.STATE_IDLE -> {
                updateStatus("Idle")
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        val errorMessage = error.message ?: "Unknown error"

        // Check if this is a UDP stream format error
        if (currentUrl.startsWith("udp://", ignoreCase = true) &&
            error.cause is androidx.media3.exoplayer.source.UnrecognizedInputFormatException) {

            updateStatus("UDP format not recognized, trying alternative method...")
            Toast.makeText(this, "Trying alternative UDP configuration...", Toast.LENGTH_SHORT).show()

            // Try alternative UDP playback
            tryAlternativeUdpPlayback(currentUrl)
        } else {
            updateStatus("Connection error - check URL and network: $errorMessage")
            Toast.makeText(this, "Stream connection failed: $errorMessage", Toast.LENGTH_LONG).show()
            stopStream()
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        this.isPlaying = isPlaying
        if (isPlaying) {
            updateControlButtons(true)
        }
    }
}