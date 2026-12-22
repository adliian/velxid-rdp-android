# VELXID RDP

Klien Android Native Remote Desktop (RDP) berbasis Kotlin, Jetpack Compose, dan FreeRDP 3.x (C/C++ JNI + Android MediaCodec H.264).

## Build APK lewat GitHub Actions

1. Push repositori ini ke GitHub (`main` atau `master`), atau buka tab **Actions** lalu jalankan workflow **Build VELXID RDP APK** secara manual (`workflow_dispatch`).
2. Workflow akan otomatis:
   - Menginstal Android SDK 35, NDK `27.2.12479018`, dan CMake `3.22.1`.
   - Mengompilasi OpenSSL `3.3.2` dan FreeRDP `3.14.1` (`WITH_MEDIACODEC=ON`, `RDPGFX`, `DISP`) untuk `arm64-v8a` dan `armeabi-v7a` (di-cache untuk build berikutnya).
   - Menjalankan unit test `HostParserTest`.
   - Mem-build `assembleDebug` dan `assembleRelease`.
3. Unduh file `.apk` dari bagian **Artifacts** (`velxid-rdp-apk`) di halaman run workflow.

### Signing Release APK (Opsional)
Tambahkan GitHub Repository Secrets berikut jika ingin APK release otomatis ditandatangani:
- `VELX_KEYSTORE_BASE64` — file `.jks` dalam format Base64
- `VELX_KEYSTORE_PASSWORD`
- `VELX_KEY_ALIAS`
- `VELX_KEY_PASSWORD`

Jika secrets tidak diisi, workflow tetap menghasilkan `velxid-rdp-debug.apk` dan `velxid-rdp-release-unsigned.apk`.

## Struktur File Inti

```text
.
├── .github/workflows/build-apk.yml                      # CI/CD build FreeRDP + APK
├── scripts/build-freerdp-android.sh                     # Cross-compile OpenSSL + FreeRDP (arm64-v8a, armeabi-v7a)
├── app/build.gradle.kts                                 # Konfigurasi Android, Compose & CMake NDK
└── app/src/
    ├── main/
    │   ├── AndroidManifest.xml                          # MainActivity & RdpSessionActivity (fullscreen)
    │   ├── cpp/
    │   │   ├── CMakeLists.txt                           # Build libvelxrdp.so + link static FreeRDP/MediaNDK
    │   │   └── velx_rdp_jni.cpp                         # Engine FreeRDP 3.x + uncapped ANativeWindow render loop
    │   └── java/id/velx/rdp/
    │       ├── MainActivity.kt                          # Layar 1 Host Activity
    │       ├── RdpSessionActivity.kt                    # Layar 2 Fullscreen + high refresh rate (60-144Hz)
    │       ├── model/RdpModels.kt                       # Model profil, mode input/performa, resolusi
    │       ├── util/HostParser.kt                       # Parser IPv4, IPv6, ngrok, Playit, FRP, Tailscale
    │       ├── data/ProfileRepository.kt                # Penyimpanan profil lokal (SharedPreferences JSON)
    │       ├── nativebridge/VelxRdpEngine.kt            # Bridge JNI Kotlin <-> libvelxrdp.so
    │       ├── input/RdpKeyMap.kt                       # Mapping KeyEvent -> scancode RDP + tombol ekstra
    │       └── ui/
    │           ├── theme/VelxTheme.kt                   # Tema Utilitarian Dark (#09090B / #111114 / #27272A)
    │           ├── home/HomeScreen.kt                   # Form Koneksi Cepat & Daftar Profil Tersimpan
    │           └── session/
    │               ├── RdpSurfaceHost.kt                # SurfaceView uncapped FPS, Direct Touch & Trackpad Mouse
    │               └── SessionScreen.kt                 # Floating Action Bar draggable & Extra Keys Bar
    └── test/java/id/velx/rdp/util/HostParserTest.kt     # Unit test parser Host/Konektor
```
