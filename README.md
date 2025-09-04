# PTZ App Viewer

A comprehensive Android video streaming application that supports multiple streaming protocols and PTZ camera controls.

## Features

### 🎥 Video Streaming Support
- **RTSP** (Real-Time Streaming Protocol)
- **UDP** multicast and unicast
- **RTP** streams
- **HTTP/HTTPS** streams
- **RTMP** streams
- **TCP** streams

### 🎵 Audio Support
- Multiple audio codecs supported through VLC
- Volume control and mute functionality
- Audio synchronization

### 📊 Stream Information
- Real-time codec detection (H.264, MPEG-2, MPEG-4, etc.)
- Resolution display (width x height)
- Frame rate information
- Audio codec and sample rate details

### 🎮 PTZ Camera Controls
- Directional controls (Up, Down, Left, Right)
- Home position reset
- Zoom in/out controls
- Automatic detection of PTZ-capable cameras
- Support for common camera brands (Hikvision, Dahua, Axis, etc.)

### 📱 User Interface
- Clean, dark-themed interface
- Responsive controls that adapt to stream capabilities
- Real-time status updates
- Professional button styling

### 💾 Stream History
- Automatic saving of successful streams
- Quick access to recently viewed streams
- History management (clear all history)

### 🔧 Advanced Features
- Hardware acceleration support
- Network buffering optimization
- Automatic protocol detection
- Error handling and recovery
- Background playback management

## Supported Video Codecs
- H.264/AVC
- H.265/HEVC
- MPEG-2
- MPEG-4
- VP8/VP9
- And many more through VLC's extensive codec support

## Supported Audio Codecs
- AAC
- MP3
- AC3
- PCM
- And many more

## Usage

1. **Enter Stream URL**: Type or paste your video stream URL in the input field
2. **Play**: Tap the "Play" button to start streaming
3. **Controls**:
   - **Pause/Resume**: Control playback
   - **Stop**: Stop the stream completely
   - **Mute**: Toggle audio on/off
   - **Info**: Display stream codec information
   - **History**: Access recently played streams

4. **PTZ Controls** (when available):
   - Use directional buttons to pan and tilt
   - Use zoom buttons for optical/digital zoom
   - Home button returns to default position

## URL Examples

```
RTSP: rtsp://192.168.1.100:554/stream
UDP:  udp://@239.255.1.1:1234
HTTP: http://example.com/stream.m3u8
RTP:  rtp://192.168.1.100:5004
```

## Requirements

- Android API 24+ (Android 7.0)
- Network connectivity for streaming
- Camera permissions for PTZ control (if applicable)

## Technical Details

- Built with Kotlin
- Uses VLC Android SDK for robust video playback
- Supports hardware acceleration
- Optimized for low-latency streaming
- Background service management for battery optimization

## Permissions

The app requires the following permissions:
- `INTERNET`: For network streaming
- `ACCESS_NETWORK_STATE`: For network connectivity checks
- `ACCESS_WIFI_STATE`: For WiFi network information
- `WAKE_LOCK`: To prevent device sleep during streaming

## Architecture

The app is built with a modular architecture:
- **MainActivity**: Main UI and control logic
- **VLC Integration**: Video playback engine
- **PTZ Controller**: Camera control system
- **Stream Manager**: URL validation and history management
- **UI Manager**: Dynamic interface updates

## Contributing

This app provides a solid foundation for video streaming applications. Feel free to extend it with additional features like:
- ONVIF protocol support
- Multi-camera view
- Recording capabilities
- Cloud storage integration
- Advanced PTZ presets

## Troubleshooting

### Common Issues:
1. **Stream won't play**: Check URL format and network connectivity
2. **PTZ controls not visible**: Camera may not support PTZ or URL pattern not recognized
3. **Buffering issues**: Check network speed and adjust buffering settings
4. **Audio sync issues**: Some streams may have synchronization problems (VLC handles most cases automatically)

### Tips:
- Use RTSP over UDP for lower latency
- Ensure camera firmware is up to date for PTZ functionality
- Test streams in VLC desktop first to verify compatibility
