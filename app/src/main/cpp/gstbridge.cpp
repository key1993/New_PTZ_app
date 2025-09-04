#include <jni.h>
#include <android/log.h>
#include <string>
#include <mutex>
#include <gst/gst.h>
#include <gst/video/videooverlay.h>
#include <android/native_window_jni.h>

#define LOG_TAG "GSTBRIDGE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

// No static plugin declarations; dynamic plugins or linked features will be used

static std::string g_gst_root;
static std::mutex g_mutex;
static GstElement* g_pipeline = nullptr;
static ANativeWindow* g_window = nullptr;

// Helper function declaration
std::string extractMulticastGroup(const std::string& url);

extern "C" JNIEXPORT void JNICALL
Java_com_key1993_new_1ptz_1app_1viewr_GstNative_init(JNIEnv* env, jclass /*clazz*/, jstring j_path, jstring j_lib_path) {
    const char* cpath = env->GetStringUTFChars(j_path, nullptr);
    const char* clibpath = env->GetStringUTFChars(j_lib_path, nullptr);
    g_gst_root = cpath ? cpath : "";
    std::string lib_path = clibpath ? clibpath : "";
    env->ReleaseStringUTFChars(j_path, cpath);
    env->ReleaseStringUTFChars(j_lib_path, clibpath);

    LOGI("GST root set: %s", g_gst_root.c_str());
    LOGI("GST lib path set: %s", lib_path.c_str());

    // Setup env vars so plugins are found in APK's native library directory
    setenv("GST_PLUGIN_PATH", lib_path.c_str(), 1);
    setenv("GST_PLUGIN_SYSTEM_PATH", lib_path.c_str(), 1);

    LOGI("GST_PLUGIN_PATH set to: %s", getenv("GST_PLUGIN_PATH"));

    // Initialize GStreamer
    int argc = 0; char** argv = nullptr;
    LOGI("Initializing GStreamer...");
    gst_init(&argc, &argv);

    // Check GStreamer version
    const gchar* gst_version = gst_version_string();
    LOGI("GStreamer initialized: %s", gst_version);

    // Enable debug logging
    gst_debug_set_active(TRUE);
    gst_debug_set_default_threshold(GST_LEVEL_INFO);

    // Using default registry; no explicit static plugin registration

    // List all available plugins for debugging
    LOGI("Available GStreamer plugins:");
    GstRegistry* registry_for_list = gst_registry_get();
    GList* plugins = gst_registry_get_plugin_list(registry_for_list);
    int plugin_count = 0;
    for (GList* iter = plugins; iter != NULL; iter = iter->next) {
        GstPlugin* plugin = GST_PLUGIN(iter->data);
        LOGI("  Plugin: %s", gst_plugin_get_name(plugin));
        plugin_count++;
    }
    g_list_free(plugins);
    LOGI("Total plugins found: %d", plugin_count);

    // Try to manually load the UDP plugin
    LOGI("Attempting to manually load UDP plugin...");
    GstPlugin* udp_plugin = gst_plugin_load_by_name("udp");
    if (udp_plugin) {
        LOGI("UDP plugin loaded successfully: %s", gst_plugin_get_name(udp_plugin));
        gst_object_unref(udp_plugin);
    } else {
        LOGE("Failed to load UDP plugin");
    }

    // Plugins are now statically linked, so no need to check for .so files
    LOGI("Plugins are statically linked into the gstbridge library");

    LOGI("GStreamer initialization complete");
}

extern "C" JNIEXPORT void JNICALL
Java_com_key1993_new_1ptz_1app_1viewr_GstNative_playUdpTs(JNIEnv* env, jclass /*clazz*/, jstring j_url, jobject surface) {
    const char* curl = env->GetStringUTFChars(j_url, nullptr);
    std::string url = curl ? curl : "";
    env->ReleaseStringUTFChars(j_url, curl);
    LOGI("playUdpTs called: %s", url.c_str());
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_pipeline) {
        gst_element_set_state(g_pipeline, GST_STATE_NULL);
        gst_object_unref(g_pipeline);
        g_pipeline = nullptr;
    }

    g_window = ANativeWindow_fromSurface(env, surface);

    std::string caps = "video/mpegts, systemstream=(boolean)true, packetsize=(int)1316";
    std::string pipeline_desc =
            "udpsrc uri=" + url + " caps=\"" + caps + "\" ! tsdemux ! h264parse ! decodebin ! glimagesink sync=false";

    GError* err = nullptr;
    g_pipeline = gst_parse_launch(pipeline_desc.c_str(), &err);
    if (!g_pipeline || err) {
        LOGE("Failed to create pipeline: %s", err ? err->message : "unknown");
        if (err) g_error_free(err);
        return;
    }

    // Bind surface to video sink
    GstElement* sink = gst_bin_get_by_interface(GST_BIN(g_pipeline), GST_TYPE_VIDEO_OVERLAY);
    if (sink) {
        gst_video_overlay_set_window_handle(GST_VIDEO_OVERLAY(sink), (guintptr)g_window);
        gst_object_unref(sink);
    }

    gst_element_set_state(g_pipeline, GST_STATE_PLAYING);
}

extern "C" JNIEXPORT void JNICALL
Java_com_key1993_new_1ptz_1app_1viewr_GstNative_playUdpTsEnhanced(JNIEnv* env, jclass /*clazz*/, jstring j_url, jobject surface, jint packetSize, jint ttl) {
    const char* curl = env->GetStringUTFChars(j_url, nullptr);
    std::string url = curl ? curl : "";
    env->ReleaseStringUTFChars(j_url, curl);
    LOGI("playUdpTsEnhanced called: %s, packetSize: %d, ttl: %d", url.c_str(), packetSize, ttl);
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_pipeline) {
        LOGD("Stopping existing pipeline");
        gst_element_set_state(g_pipeline, GST_STATE_NULL);
        gst_object_unref(g_pipeline);
        g_pipeline = nullptr;
    }

    g_window = ANativeWindow_fromSurface(env, surface);
    if (!g_window) {
        LOGE("Failed to get native window from surface");
        return;
    }
    LOGD("Got native window successfully");

    // Clean URL by removing query parameters for GStreamer
    std::string cleanUrl = url;
    size_t queryPos = cleanUrl.find('?');
    if (queryPos != std::string::npos) {
        cleanUrl = cleanUrl.substr(0, queryPos);
        LOGD("Removed query parameters: %s", cleanUrl.c_str());
    }

    // Handle the @ symbol in UDP URLs for GStreamer compatibility
    if (cleanUrl.find("@") != std::string::npos) {
        // Convert udp://@multicast:port to udp://multicast:port
        size_t atPos = cleanUrl.find("@");
        cleanUrl = cleanUrl.substr(0, atPos) + cleanUrl.substr(atPos + 1);
        LOGD("Converted @ symbol: %s", cleanUrl.c_str());
    }

    std::string multicastGroup = extractMulticastGroup(cleanUrl);
    LOGD("Extracted multicast group: %s", multicastGroup.c_str());

    // Use simple MJPEG pipeline for UDP multicast streams
    std::string pipeline_desc =
            "udpsrc uri=" + cleanUrl + " multicast-group=" + multicastGroup +
            " auto-multicast=true buffer-size=2097152 timeout=5000000000 ttl=" + std::to_string(ttl) +
            " ! decodebin ! autovideosink sync=false";

    LOGI("Creating pipeline: %s", pipeline_desc.c_str());

    // Check if required elements are available
    LOGD("Checking for required elements...");

    LOGD("Checking for udpsrc element...");
    GstElementFactory* udpsrc_factory = gst_element_factory_find("udpsrc");
    if (!udpsrc_factory) {
        LOGE("udpsrc element not found!");
        LOGE("Available element factories:");
        GstRegistry* local_registry = gst_registry_get();
        GList* factories = gst_registry_get_feature_list(local_registry, GST_TYPE_ELEMENT_FACTORY);
        for (GList* iter = factories; iter != NULL; iter = iter->next) {
            GstPluginFeature* feature = GST_PLUGIN_FEATURE(iter->data);
            LOGE("  Factory: %s", gst_plugin_feature_get_name(feature));
        }
        gst_plugin_feature_list_free(factories);
        return;
    } else {
        LOGD("udpsrc element found successfully");
        gst_object_unref(udpsrc_factory);
    }
    if (!gst_element_factory_find("decodebin")) {
        LOGE("decodebin element not found!");
        return;
    }
    if (!gst_element_factory_find("autovideosink")) {
        LOGE("autovideosink element not found!");
        return;
    }
    LOGD("All required elements found");

    GError* err = nullptr;
    g_pipeline = gst_parse_launch(pipeline_desc.c_str(), &err);
    if (!g_pipeline || err) {
        LOGE("Failed to create enhanced UDP pipeline: %s", err ? err->message : "unknown");
        if (err) g_error_free(err);
        return;
    }
    LOGD("Pipeline created successfully");

    // Configure udpsrc element with additional properties
    GstElement* udpsrc = gst_bin_get_by_name(GST_BIN(g_pipeline), "udpsrc0");
    if (udpsrc) {
        LOGD("Configuring udpsrc with TTL: %d", ttl);
        // Set TTL for multicast packets
        g_object_set(udpsrc, "ttl", ttl, NULL);
        g_object_set(udpsrc, "ttl-mc", ttl, NULL); // Multicast TTL
        gst_object_unref(udpsrc);
    } else {
        LOGW("Could not find udpsrc element for configuration");
    }

    // Bind surface to video sink
    GstElement* sink = gst_bin_get_by_interface(GST_BIN(g_pipeline), GST_TYPE_VIDEO_OVERLAY);
    if (sink) {
        LOGD("Binding video sink to surface");
        gst_video_overlay_set_window_handle(GST_VIDEO_OVERLAY(sink), (guintptr)g_window);
        gst_object_unref(sink);
    } else {
        LOGW("Could not find video sink for surface binding");
    }

    LOGI("Starting pipeline...");
    GstStateChangeReturn ret = gst_element_set_state(g_pipeline, GST_STATE_PLAYING);
    if (ret == GST_STATE_CHANGE_FAILURE) {
        LOGE("Failed to start pipeline");
    } else {
        LOGI("Enhanced UDP pipeline started successfully (state change: %d)", ret);
    }
}

std::string extractMulticastGroup(const std::string& url) {
    // Extract multicast group from URL like udp://239.26.55.1:9722
    size_t protocolEnd = url.find("://");
    if (protocolEnd == std::string::npos) return "";

    size_t portStart = url.find(":", protocolEnd + 3);
    if (portStart == std::string::npos) return "";

    return url.substr(protocolEnd + 3, portStart - (protocolEnd + 3));
}

extern "C" JNIEXPORT void JNICALL
Java_com_key1993_new_1ptz_1app_1viewr_GstNative_playRtpH264(JNIEnv* env, jclass /*clazz*/, jstring j_url, jobject surface) {
    const char* curl = env->GetStringUTFChars(j_url, nullptr);
    std::string url = curl ? curl : "";
    env->ReleaseStringUTFChars(j_url, curl);
    LOGI("playRtpH264 called: %s", url.c_str());
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_pipeline) {
        gst_element_set_state(g_pipeline, GST_STATE_NULL);
        gst_object_unref(g_pipeline);
        g_pipeline = nullptr;
    }

    g_window = ANativeWindow_fromSurface(env, surface);

    std::string caps = "application/x-rtp, media=(string)video, encoding-name=(string)H264, payload=(int)96";
    std::string pipeline_desc =
            "udpsrc uri=" + url + " caps=\"" + caps + "\" ! rtpjitterbuffer ! rtph264depay ! h264parse ! decodebin ! glimagesink sync=false";

    GError* err = nullptr;
    g_pipeline = gst_parse_launch(pipeline_desc.c_str(), &err);
    if (!g_pipeline || err) {
        LOGE("Failed to create RTP pipeline: %s", err ? err->message : "unknown");
        if (err) g_error_free(err);
        return;
    }

    GstElement* sink = gst_bin_get_by_interface(GST_BIN(g_pipeline), GST_TYPE_VIDEO_OVERLAY);
    if (sink) {
        gst_video_overlay_set_window_handle(GST_VIDEO_OVERLAY(sink), (guintptr)g_window);
        gst_object_unref(sink);
    }

    gst_element_set_state(g_pipeline, GST_STATE_PLAYING);
}

extern "C" JNIEXPORT void JNICALL
Java_com_key1993_new_1ptz_1app_1viewr_GstNative_playAudpMulticast(JNIEnv* env, jclass /*clazz*/, jstring j_url, jstring j_multicast_group, jint port, jobject surface) {
    const char* curl = env->GetStringUTFChars(j_url, nullptr);
    const char* cmulticast = env->GetStringUTFChars(j_multicast_group, nullptr);
    std::string url = curl ? curl : "";
    std::string multicast_group = cmulticast ? cmulticast : "";
    env->ReleaseStringUTFChars(j_url, curl);
    env->ReleaseStringUTFChars(j_multicast_group, cmulticast);

    LOGI("playAudpMulticast called: %s, multicast: %s, port: %d", url.c_str(), multicast_group.c_str(), port);
    std::lock_guard<std::mutex> lock(g_mutex);

    if (g_pipeline) {
        gst_element_set_state(g_pipeline, GST_STATE_NULL);
        gst_object_unref(g_pipeline);
        g_pipeline = nullptr;
    }

    g_window = ANativeWindow_fromSurface(env, surface);

    // AUDP multicast pipeline configuration
    // Supports both audio and video streams with automatic detection
    std::string caps = "application/x-rtp, media=(string)video, encoding-name=(string)H264, payload=(int)96";
    std::string audio_caps = "application/x-rtp, media=(string)audio, encoding-name=(string)PCMA, payload=(int)8";

    // Create pipeline for AUDP multicast with both audio and video
    std::string pipeline_desc =
        "udpsrc uri=\"udp://" + multicast_group + ":" + std::to_string(port) + "\" multicast-group=\"" + multicast_group + "\" auto-multicast=true buffer-size=2097152 timeout=5000000000 ! "
        "rtpbin name=rtpbin "
        "rtpbin. ! " + caps + " ! rtph264depay ! h264parse ! decodebin ! glimagesink sync=false "
        "rtpbin. ! " + audio_caps + " ! rtppcmadepay ! decodebin ! audioconvert ! audioresample ! autoaudiosink sync=false";

    GError* err = nullptr;
    g_pipeline = gst_parse_launch(pipeline_desc.c_str(), &err);
    if (!g_pipeline || err) {
        LOGE("Failed to create AUDP multicast pipeline: %s", err ? err->message : "unknown");
        if (err) g_error_free(err);
        return;
    }

    // Configure UDP source for multicast
    GstElement* udpsrc = gst_bin_get_by_name(GST_BIN(g_pipeline), "udpsrc0");
    if (udpsrc) {
        // Set multicast properties
        g_object_set(udpsrc, "multicast-group", multicast_group.c_str(), NULL);
        g_object_set(udpsrc, "auto-multicast", TRUE, NULL);
        g_object_set(udpsrc, "buffer-size", 2097152, NULL); // 2MB buffer
        g_object_set(udpsrc, "timeout", 5000000000LL, NULL); // 5 second timeout
        gst_object_unref(udpsrc);
    }

    // Bind video surface to video sink
    GstElement* video_sink = gst_bin_get_by_interface(GST_BIN(g_pipeline), GST_TYPE_VIDEO_OVERLAY);
    if (video_sink) {
        gst_video_overlay_set_window_handle(GST_VIDEO_OVERLAY(video_sink), (guintptr)g_window);
        gst_object_unref(video_sink);
    }

    gst_element_set_state(g_pipeline, GST_STATE_PLAYING);
    LOGI("AUDP multicast pipeline started successfully");
}

extern "C" JNIEXPORT void JNICALL
Java_com_key1993_new_1ptz_1app_1viewr_GstNative_stop(JNIEnv* /*env*/, jclass /*clazz*/) {
    LOGI("stop called");
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_pipeline) {
        gst_element_set_state(g_pipeline, GST_STATE_NULL);
        gst_object_unref(g_pipeline);
        g_pipeline = nullptr;
    }
    if (g_window) {
        ANativeWindow_release(g_window);
        g_window = nullptr;
    }
}


