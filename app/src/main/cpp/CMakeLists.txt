cmake_minimum_required(VERSION 3.22.1)
project(gstbridge)

# Enable verbose output for debugging
set(CMAKE_VERBOSE_MAKEFILE ON)

# Set C++ standard
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(gstbridge SHARED gstbridge.cpp)

find_library(log-lib log)
find_library(android-lib android)

# GStreamer SDK root (user-provided path)
set(GST_ROOT "C:/gstreamer/Android/1.24.13/universal")

include_directories(
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0
        ${GST_ROOT}/${ANDROID_ABI}/include/glib-2.0
        ${GST_ROOT}/${ANDROID_ABI}/lib/glib-2.0/include
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0/gst/rtp
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0/gst/audio
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0/gst/pbutils
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0/gst/tag
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0/gst/net
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0/gst/rtsp
        ${GST_ROOT}/${ANDROID_ABI}/include/gstreamer-1.0/gst/sdp
        ${GST_ROOT}/${ANDROID_ABI}/include/openssl
        ${GST_ROOT}/${ANDROID_ABI}/include/libxml2
        ${GST_ROOT}/${ANDROID_ABI}/include/expat
        ${GST_ROOT}/${ANDROID_ABI}/include
)

# Link essential GStreamer libraries and plugins statically
target_link_libraries(gstbridge
        ${log-lib}
        ${android-lib}
        # Core GStreamer libraries
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgstreamer-1.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgstbase-1.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgstnet-1.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgstvideo-1.0.a
        # Essential plugins (linked statically since SDK only provides .a files)
        ${GST_ROOT}/${ANDROID_ABI}/lib/gstreamer-1.0/libgstcoreelements.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/gstreamer-1.0/libgstudp.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/gstreamer-1.0/libgstmpegtsdemux.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/gstreamer-1.0/libgstvideoparsersbad.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/gstreamer-1.0/libgstplayback.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/gstreamer-1.0/libgstopengl.a
        # Core system libraries
        ${GST_ROOT}/${ANDROID_ABI}/lib/libglib-2.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgobject-2.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgio-2.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgmodule-2.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libgthread-2.0.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libintl.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libffi.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libz.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/liborc-0.4.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libiconv.a
        ${GST_ROOT}/${ANDROID_ABI}/lib/libpcre2-8.a
        -latomic
        -lm)


