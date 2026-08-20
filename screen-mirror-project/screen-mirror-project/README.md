# Screen Mirror

Installs on your Android phone as a real app, captures your screen
continuously in a foreground service, and streams it live to a browser
window on your laptop over your local Wi-Fi network.

## How it works

```
[Phone: ScreenCaptureService]  --JPEG frames over WebSocket-->  [Laptop: server.js]  -->  [Browser: viewer.html]
```

- **Android app** (`android-app/`) — Kotlin app. `MainActivity` asks for
  screen-capture permission; `ScreenCaptureService` is a foreground
  service that keeps running and pushes a JPEG frame to your laptop
  several times a second via WebSocket.
- **Laptop server** (`laptop-server/`) — a small Node.js server that
  receives frames from the phone and relays them to any browser tab
  that has `viewer.html` open.

Both your phone and laptop need to be on the **same Wi-Fi network**.

## 1. Run the laptop server

```bash
cd laptop-server
npm install
npm start
```

It will print something like:

```
Server running at http://localhost:8080
Point the Android app at: ws://<this-laptop-LAN-IP>:8080
```

Find your laptop's LAN IP (e.g. `192.168.1.50`):
- Windows: `ipconfig` → IPv4 Address
- Mac/Linux: `ifconfig` or `ip addr` → look for your Wi-Fi interface

Open `http://localhost:8080` in a browser on the laptop — this is the
viewer page. It'll say "Connected — waiting for frames" until the phone
starts streaming.

## 2. Build and install the Android app

1. Open the `android-app/` folder in Android Studio (File → Open).
2. Let it sync Gradle (first sync downloads dependencies, needs internet).
3. Plug in your Android phone via USB with USB debugging enabled
   (Settings → About phone → tap "Build number" 7 times → Developer
   options → USB debugging), or use a Wi-Fi ADB connection.
4. Click Run ▶ to install and launch the app on your phone.

## 3. Connect them

1. On the phone, enter `ws://<your-laptop-LAN-IP>:8080` in the text
   field (use the IP the server printed, e.g. `ws://192.168.1.50:8080`).
2. Tap **Start Mirroring**. Android will show a system dialog asking to
   confirm screen capture — allow it.
3. A persistent notification appears ("Screen Mirror — Streaming your
   screen") confirming the foreground service is running.
4. Switch to the browser tab on your laptop — your phone screen should
   appear and update live.

The app keeps streaming in the background as long as the foreground
service notification is showing, even if you switch to other apps on
the phone.

## Notes / things to know for your writeup

- Frames are sent as JPEG over a raw WebSocket connection rather than
  WebRTC — much simpler to implement and debug, at the cost of higher
  latency than a proper video codec. Good tradeoff for a project like
  this; mention it as a known limitation if your assignment asks about
  design tradeoffs.
- Capture resolution is scaled to half the device's real resolution to
  keep bandwidth and CPU load reasonable — adjust the `/ 2` in
  `ScreenCaptureService.kt` if you want higher fidelity.
- Screen capture requires Android's `MediaProjection` API, which is why
  this has to be a real installed app — a website cannot capture the
  full device screen, only its own browser tab.
- Tested: the laptop relay server was run and verified locally (a
  simulated client sent bytes through the server and a viewer socket
  received them correctly). The Android side needs the Android SDK to
  compile, so build and test that half in Android Studio.
