package com.key1993.new_ptz_app_viewr

import android.content.Context
import android.util.Log
import android.view.SurfaceView
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCUtil

class LibVlcPlayer(
    private val context: Context,
    private val surfaceView: SurfaceView,
    private val onStatus: (String) -> Unit
) {
    private var libVlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private val TAG = "LibVlcPlayer"
    private var isVlcVoutAttached = false

    fun init(args: List<String> = listOf("--network-caching=800")) {
        try {
            Log.d(TAG, "Initializing LibVLC with args: $args")
            if (libVlc != null) {
                Log.d(TAG, "LibVLC already initialized")
                return
            }

            // Check if VLC is available
            if (!VLCUtil.hasCompatibleCPU(context)) {
                throw RuntimeException("Device CPU not compatible with LibVLC")
            }

            Log.d(TAG, "LibVLC CPU compatibility check passed")

            // Enhanced args for better compatibility and debugging
            val enhancedArgs = ArrayList<String>()
            enhancedArgs.addAll(args)
            enhancedArgs.add("--verbose=2")  // More verbose logging
            enhancedArgs.add("--codec=avcodec,all")  // Force avcodec for better compatibility
            enhancedArgs.add("--avcodec-hw=none")  // Disable hardware acceleration for compatibility
            enhancedArgs.add("--deinterlace=0")  // Disable deinterlacing
            enhancedArgs.add("--vout=android-display")  // Force Android display output
            enhancedArgs.add("--network-caching=0")  // No network caching for live streams
            enhancedArgs.add("--live-caching=0")  // No live caching
            enhancedArgs.add("--clock-synchro=0")  // Disable clock synchronization for live streams
            enhancedArgs.add("--avcodec-threads=1")  // Single thread for stability
            enhancedArgs.add("--no-audio")  // Disable audio for now to focus on video
            enhancedArgs.add("--start-time=0")  // Start immediately
            enhancedArgs.add("--no-skip-frames")  // Don't skip frames
            enhancedArgs.add("--avcodec-skip-frame=0")  // Don't skip frames in avcodec

            Log.d(TAG, "Enhanced args: $enhancedArgs")

            libVlc = LibVLC(context, enhancedArgs)
            mediaPlayer = MediaPlayer(libVlc)

            Log.d(TAG, "LibVLC initialized successfully")

            // Ensure SurfaceView is ready before attaching
            if (surfaceView.holder.surface == null) {
                Log.w(TAG, "SurfaceView surface is null, waiting...")
                // Try to force surface creation
                surfaceView.holder.setType(android.view.SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS)
                if (surfaceView.holder.surface == null) {
                    Log.w(TAG, "SurfaceView surface still null after forcing")
                }
            }

            // Attach SurfaceView via VLCVout
            val vout = mediaPlayer!!.vlcVout
            Log.d(TAG, "VLCVout before attachment: $vout")

            // Check SurfaceView surface validity
            val surface = surfaceView.holder.surface
            Log.d(TAG, "SurfaceView surface: $surface, isValid: ${surface?.isValid()}")

            // Ensure SurfaceView is properly configured for video
            surfaceView.holder.setFormat(android.graphics.PixelFormat.RGB_565)
            surfaceView.setZOrderOnTop(false)
            surfaceView.setZOrderMediaOverlay(true)

            // Only attach if surface is valid
            if (surface != null && surface.isValid()) {
                try {
                    attachVlcVout(vout)
                    Log.d(TAG, "SurfaceView attached to LibVLC successfully")
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to attach VLCVout initially", e)
                    Log.w(TAG, "Will retry attachment when surface becomes valid: ${e.message}")
                }
            } else {
                Log.w(TAG, "SurfaceView surface is not valid, setting up surface callback")
                setupSurfaceCallback(vout)
            }
            onStatus("LibVLC initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize LibVLC", e)
            release()
            onStatus("LibVLC init failed: ${e.message ?: "Unknown error"}")
            throw e
        }
    }

    fun play(url: String, extraOptions: List<String> = emptyList()) {
        try {
            Log.d(TAG, "Playing URL: $url")
            if (libVlc == null || mediaPlayer == null) {
                Log.d(TAG, "LibVLC not initialized, initializing...")
                init()
            }

            val m = Media(libVlc, android.net.Uri.parse(url))

            // Protocol-specific media configuration
            if (url.startsWith("udp://", ignoreCase = true)) {
                Log.d(TAG, "Configuring Media for UDP multicast stream")
                // Remove demux=mjpeg, let VLC auto-detect
                m.addOption(":network-caching=300")
                m.addOption(":live-caching=300")
                m.addOption(":udp-caching=300")
                m.addOption(":udp-timeout=3000000")
                m.addOption(":udp-mtu=1500")
                m.addOption(":vout=android-display")
                // Optionally, log the codec info after playback starts
            } else {
                // Common stability options for other protocols
                m.addOption("network-caching=800")
                m.addOption("drop-late-frames")
                m.addOption("skip-frames")

                // For RTSP over TCP stability if needed
                if (url.startsWith("rtsp://", ignoreCase = true)) {
                    m.addOption("rtsp-tcp")
                }
            }
            // Allow caller-specific options (e.g., ttl)
            extraOptions.forEach { opt ->
                Log.d(TAG, "Adding option: $opt")
                m.addOption(opt)
            }

            mediaPlayer?.media = m
            m.release()

            // Ensure VLCVout is properly configured before playing
            val vout = mediaPlayer?.vlcVout
            if (vout != null) {
                Log.d(TAG, "VLCVout state before play: $vout")

                try {
                    val surface = surfaceView.holder.surface
                    if (surface != null && surface.isValid()) {
                        if (isVlcVoutAttached) {
                            try {
                                vout.detachViews()
                                isVlcVoutAttached = false
                                Thread.sleep(50)
                            } catch (e: Exception) {
                                Log.e(TAG, "Error detaching VLCVout before play: ${e.message}", e)
                            }
                        }
                        attachVlcVout(vout)
                        Log.d(TAG, "Re-attached VLCVout before play")
                    } else {
                        Log.w(TAG, "Surface not valid before play, will retry during Playing event")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to re-attach VLCVout before play: ${e.message}", e)
                }
            } else {
                Log.e(TAG, "mediaPlayer?.vlcVout is null before play")
            }

            mediaPlayer?.play()
            Log.d(TAG, "Play called successfully")

            mediaPlayer?.setEventListener { event ->
                try {
                    when (event.type) {
                        org.videolan.libvlc.MediaPlayer.Event.Playing -> {
                            Log.d(TAG, "LibVLC: Playing event received - video should be visible now")
                            // Log codec info for debugging
                            try {
                                val tracks = mediaPlayer?.media?.tracks
                                tracks?.forEach { track ->
                                    Log.d(TAG, "Track: type=${track.type}, codec=${track.codecName}")
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Could not log codec info: ${e.message}")
                            }

                            // Log basic playback information
                            val position = mediaPlayer?.position ?: 0f
                            val length = mediaPlayer?.length ?: 0L
                            Log.d(TAG, "Playback position: ${position * 100}%, length: $length ms")

                            // Check video tracks to see if VLC found video content
                            try {
                                val media = mediaPlayer?.media
                                if (media != null) {
                                    Log.d(TAG, "Checking media tracks...")
                                    // This is a simplified check - in practice we'd need to use VLC's track API
                                    Log.d(TAG, "Media is available, VLC should be decoding video")
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Could not check media tracks: ${e.message}")
                            }

                            // Check if video output is working
                            val vout = mediaPlayer?.vlcVout
                            if (vout != null) {
                                Log.d(TAG, "VLCVout exists and should be active")

                                // Check surface validity before re-attaching
                                val surface = surfaceView.holder.surface
                                Log.d(TAG, "Surface validity check - surface: $surface, isValid: ${surface?.isValid()}")

                                if (surface != null && surface.isValid()) {
                                    // Try to ensure video output is properly attached
                                    Log.d(TAG, "Ensuring VLCVout is properly attached")
                                    try {
                                        // First detach if already attached (to handle invalid surface case)
                                        if (isVlcVoutAttached) {
                                            try {
                                                vout.detachViews()
                                                isVlcVoutAttached = false
                                                Log.d(TAG, "Detached VLCVout successfully")
                                            } catch (e: Exception) {
                                                Log.w(TAG, "VLCVout detach failed (might not be attached): ${e.message}")
                                            }

                                            // Small delay to ensure detach completes
                                            try {
                                                Thread.sleep(50)
                                            } catch (e: InterruptedException) {
                                                Thread.currentThread().interrupt()
                                            }
                                        }

                                        // Now re-attach to the valid surface
                                        attachVlcVout(vout)
                                        Log.d(TAG, "Re-attached VLCVout to valid surface - VIDEO SHOULD BE VISIBLE NOW")
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Failed to re-attach VLCVout to valid surface", e)
                                    }
                                } else {
                                    Log.w(TAG, "Surface still not valid, cannot attach VLCVout yet")
                                }
                            } else {
                                Log.w(TAG, "No VLCVout available")
                            }

                            onStatus("Playing via LibVLC: $url - VIDEO SHOULD BE VISIBLE")
                        }
                        org.videolan.libvlc.MediaPlayer.Event.Paused -> {
                            Log.d(TAG, "LibVLC: Paused event received")
                            onStatus("Paused")
                        }
                        org.videolan.libvlc.MediaPlayer.Event.Stopped -> {
                            Log.d(TAG, "LibVLC: Stopped event received")
                            onStatus("Stopped")
                        }
                        org.videolan.libvlc.MediaPlayer.Event.EndReached -> {
                            Log.d(TAG, "LibVLC: End reached event received")
                            onStatus("Stream ended")
                        }
                        org.videolan.libvlc.MediaPlayer.Event.EncounteredError -> {
                            Log.e(TAG, "LibVLC: Error event received - check network/stream")
                            onStatus("LibVLC playback error - check stream URL")
                        }
                        org.videolan.libvlc.MediaPlayer.Event.MediaChanged -> {
                            Log.d(TAG, "LibVLC: Media changed event")
                        }
                        org.videolan.libvlc.MediaPlayer.Event.Opening -> {
                            Log.d(TAG, "LibVLC: Opening event - connecting to stream")
                            onStatus("Connecting to stream...")
                        }
                        org.videolan.libvlc.MediaPlayer.Event.Buffering -> {
                            Log.d(TAG, "LibVLC: Buffering event")
                            onStatus("Buffering...")
                        }
                        else -> {
                            Log.d(TAG, "LibVLC: Event type: ${event.type}")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Exception in event listener: ${e.message}", e)
                }
            }

            onStatus("Starting LibVLC playback: $url")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play media: ${e.message}", e)
            onStatus("Playback failed: ${e.message ?: "Unknown error"}")
            throw e
        }
    }

    fun stop() {
        try {
            Log.d(TAG, "Stopping playback")
            mediaPlayer?.stop()
            Log.d(TAG, "Playback stopped")
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping playback", e)
        }
    }

    private fun attachVlcVout(vout: Any) {
        try {
            // Use reflection to call the methods since we don't have the exact interface
            val setVideoViewMethod = vout.javaClass.getMethod("setVideoView", android.view.SurfaceView::class.java)
            val attachViewsMethod = vout.javaClass.getMethod("attachViews")

            setVideoViewMethod.invoke(vout, surfaceView)
            attachViewsMethod.invoke(vout)

            isVlcVoutAttached = true
            Log.d(TAG, "VLCVout attached successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach VLCVout using reflection: ${e.message}", e)
            throw e
        }
    }

    private fun setupSurfaceCallback(vout: Any) {
        val callback = object : android.view.SurfaceHolder.Callback {
            override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                Log.d(TAG, "Surface callback: surfaceCreated - ${holder.surface}, isValid: ${holder.surface?.isValid()}")

                // Configure SurfaceView for video when surface is created
                holder.setFormat(android.graphics.PixelFormat.RGB_565)
                surfaceView.setZOrderOnTop(false)
                surfaceView.setZOrderMediaOverlay(true)

                if (!isVlcVoutAttached && holder.surface?.isValid() == true) {
                    try {
                        attachVlcVout(vout)
                        Log.d(TAG, "Successfully attached VLCVout via surface callback")
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to attach VLCVout via surface callback", e)
                    }
                }
            }

            override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {
                Log.d(TAG, "Surface callback: surfaceChanged - format: $format, ${width}x$height")

                // Ensure proper configuration on surface change
                holder.setFormat(android.graphics.PixelFormat.RGB_565)
                surfaceView.setZOrderOnTop(false)
                surfaceView.setZOrderMediaOverlay(true)
            }

            override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                Log.d(TAG, "Surface callback: surfaceDestroyed")
                isVlcVoutAttached = false
            }
        }

        // Add the callback to the SurfaceView
        surfaceView.holder.addCallback(callback)
        Log.d(TAG, "Surface callback set up with video configuration")
    }

    fun release() {
        try {
            Log.d(TAG, "Releasing LibVLC resources")
            mediaPlayer?.vlcVout?.detachViews()
            isVlcVoutAttached = false
            Log.d(TAG, "Views detached")
        } catch (e: Exception) {
            Log.e(TAG, "Error detaching views", e)
        }
        try {
            mediaPlayer?.release()
            Log.d(TAG, "MediaPlayer released")
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing MediaPlayer", e)
        }
        try {
            libVlc?.release()
            Log.d(TAG, "LibVLC released")
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing LibVLC", e)
        }
        libVlc = null
        mediaPlayer = null
        Log.d(TAG, "All resources released")
    }
}
