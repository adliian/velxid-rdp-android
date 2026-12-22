#include <jni.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <sys/stat.h>
#include <thread>
#include <type_traits>
#include <vector>

#include <freerdp/addin.h>
#include <freerdp/freerdp.h>
#include <freerdp/client.h>
#include <freerdp/client/channels.h>
#include <freerdp/client/disp.h>
#include <freerdp/client/rdpgfx.h>
#include <freerdp/channels/channels.h>
#include <freerdp/channels/disp.h>
#include <freerdp/channels/rdpgfx.h>
#include <freerdp/error.h>
#include <freerdp/gdi/gdi.h>
#include <freerdp/gdi/gfx.h>
#include <freerdp/graphics.h>
#include <freerdp/input.h>
#include <freerdp/settings.h>
#include <winpr/crt.h>
#include <winpr/synch.h>
#include <winpr/wlog.h>

#define LOG_TAG "VelxRdpNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

JavaVM* g_jvm = nullptr;
std::mutex g_wlogMutex;
std::string g_lastWlogError;
std::once_flag g_wlogInitOnce;

static BOOL velxWlogMessageCallback(const wLogMessage* msg) {
    if (!msg || !msg->TextString) return TRUE;
    const char* fn = msg->FunctionName ? msg->FunctionName : "";
    if (msg->Level >= WLOG_ERROR) {
        LOGE("[FreeRDP][%s] %s", fn, msg->TextString);
        std::lock_guard<std::mutex> lock(g_wlogMutex);
        g_lastWlogError = std::string(fn) + ": " + msg->TextString;
    } else if (msg->Level == WLOG_WARN) {
        LOGW("[FreeRDP][%s] %s", fn, msg->TextString);
    } else {
        LOGI("[FreeRDP][%s] %s", fn, msg->TextString);
    }
    return TRUE;
}

static void initFreeRdpLoggingOnce() {
    std::call_once(g_wlogInitOnce, []() {
        static wLogCallbacks callbacks{};
        callbacks.message = velxWlogMessageCallback;

        wLog* root = WLog_GetRoot();
        if (root) {
            WLog_SetLogAppenderType(root, WLOG_APPENDER_CALLBACK);
            wLogAppender* appender = WLog_GetLogAppender(root);
            if (appender) {
                WLog_ConfigureAppender(appender, "callbacks", &callbacks);
            }
            WLog_SetLogLevel(root, WLOG_WARN);
        }
    });
}

static void clearLastWlogError() {
    std::lock_guard<std::mutex> lock(g_wlogMutex);
    g_lastWlogError.clear();
}

static std::string getLastWlogError() {
    std::lock_guard<std::mutex> lock(g_wlogMutex);
    return g_lastWlogError;
}

class ScopedJniEnv {
public:
    ScopedJniEnv() : env_(nullptr), attached_(false) {
        if (!g_jvm) return;
        jint status = g_jvm->GetEnv(reinterpret_cast<void**>(&env_), JNI_VERSION_1_6);
        if (status == JNI_EDETACHED) {
            if (g_jvm->AttachCurrentThread(&env_, nullptr) == JNI_OK) {
                attached_ = true;
            }
        }
    }

    ~ScopedJniEnv() {
        if (attached_ && g_jvm) {
            g_jvm->DetachCurrentThread();
        }
    }

    JNIEnv* get() const { return env_; }

private:
    JNIEnv* env_;
    bool attached_;
};

struct VelxSession;

struct VelxRdpContext {
    rdpClientContext common; // MUST be first member for freerdp_client_context_new
    VelxSession* session;
};

struct VelxSession {
    jobject listenerGlobalRef = nullptr;
    jmethodID onConnectingMethod = nullptr;
    jmethodID onConnectedMethod = nullptr;
    jmethodID onDisconnectedMethod = nullptr;
    jmethodID onErrorMethod = nullptr;
    jmethodID onDesktopResizedMethod = nullptr;
    jmethodID onTextCursorChangedMethod = nullptr;

    rdpContext* context = nullptr;
    DispClientContext* dispContext = nullptr;

    std::mutex windowMutex;
    ANativeWindow* window = nullptr;
    int32_t desktopWidth = 1280;
    int32_t desktopHeight = 720;

    // Frame coalescing flag (eliminates top-to-bottom strip-by-strip curtain painting)
    std::atomic<bool> gdiFrameDirty{false};
    std::atomic<bool> lastTextCursor{false};

    // Uncapped native render loop synchronization
    std::mutex frameMutex;
    std::condition_variable frameCv;
    std::vector<uint8_t> stagingBuffer;
    int32_t stagingWidth = 0;
    int32_t stagingHeight = 0;
    int32_t stagingStride = 0;
    bool frameDirty = false;

    std::atomic<bool> running{false};
    std::atomic<bool> stopRequested{false};
    std::atomic<bool> connected{false};

    std::thread sessionThread;
    std::thread renderThread;

    // Environment paths (required by WinPR/FreeRDP 3.x on Android)
    std::string homeDir;
    std::string cacheDir;

    // Connection parameters
    std::string host;
    int32_t port = 3389;
    std::string username;
    std::string password;
    std::string domain;
    int32_t initialWidth = 1280;
    int32_t initialHeight = 720;
    int32_t perfMode = 0; // 0 = Standar, 1 = Game / Cepat

    void notifyConnecting() {
        ScopedJniEnv env;
        if (env.get() && listenerGlobalRef && onConnectingMethod) {
            env.get()->CallVoidMethod(listenerGlobalRef, onConnectingMethod);
            env.get()->ExceptionClear();
        }
    }

    void notifyConnected(int32_t width, int32_t height) {
        ScopedJniEnv env;
        if (env.get() && listenerGlobalRef && onConnectedMethod) {
            env.get()->CallVoidMethod(listenerGlobalRef, onConnectedMethod, width, height);
            env.get()->ExceptionClear();
        }
    }

    void notifyDisconnected(const std::string& reason) {
        ScopedJniEnv env;
        if (env.get() && listenerGlobalRef && onDisconnectedMethod) {
            jstring jReason = env.get()->NewStringUTF(reason.c_str());
            env.get()->CallVoidMethod(listenerGlobalRef, onDisconnectedMethod, jReason);
            env.get()->DeleteLocalRef(jReason);
            env.get()->ExceptionClear();
        }
    }

    void notifyError(const std::string& message) {
        ScopedJniEnv env;
        if (env.get() && listenerGlobalRef && onErrorMethod) {
            jstring jMsg = env.get()->NewStringUTF(message.c_str());
            env.get()->CallVoidMethod(listenerGlobalRef, onErrorMethod, jMsg);
            env.get()->DeleteLocalRef(jMsg);
            env.get()->ExceptionClear();
        }
    }

    void notifyDesktopResized(int32_t width, int32_t height) {
        ScopedJniEnv env;
        if (env.get() && listenerGlobalRef && onDesktopResizedMethod) {
            env.get()->CallVoidMethod(listenerGlobalRef, onDesktopResizedMethod, width, height);
            env.get()->ExceptionClear();
        }
    }

    void notifyTextCursorChanged(bool isText) {
        bool prev = lastTextCursor.exchange(isText, std::memory_order_acq_rel);
        if (prev == isText) return;
        ScopedJniEnv env;
        if (env.get() && listenerGlobalRef && onTextCursorChangedMethod) {
            env.get()->CallVoidMethod(listenerGlobalRef, onTextCursorChangedMethod, isText ? JNI_TRUE : JNI_FALSE);
            env.get()->ExceptionClear();
        }
    }

    void setSurface(ANativeWindow* newWindow) {
        std::lock_guard<std::mutex> lock(windowMutex);
        if (window) {
            ANativeWindow_release(window);
            window = nullptr;
        }
        window = newWindow;
        if (window) {
            ANativeWindow_acquire(window);
            if (desktopWidth > 0 && desktopHeight > 0) {
                ANativeWindow_setBuffersGeometry(
                    window, desktopWidth, desktopHeight, WINDOW_FORMAT_RGBX_8888);
            }
            // Trigger immediate repaint onto the newly attached Surface
            {
                std::lock_guard<std::mutex> fLock(frameMutex);
                if (!stagingBuffer.empty()) {
                    frameDirty = true;
                }
            }
            frameCv.notify_one();
        }
    }

    void presentLoop() {
        // Dedicated uncapped-FPS presentation thread:
        // Presents immediately whenever FreeRDP finishes decoding/painting a frame.
        // Zero artificial sleep or frame-rate limiter; display SurfaceFlinger/vsync handles 60/90/120/144Hz.
        std::vector<uint8_t> localFrame;
        int32_t w = 0;
        int32_t h = 0;
        int32_t stride = 0;

        while (running.load(std::memory_order_acquire)) {
            {
                std::unique_lock<std::mutex> lock(frameMutex);
                frameCv.wait(lock, [this]() {
                    return frameDirty || !running.load(std::memory_order_acquire);
                });
                if (!running.load(std::memory_order_acquire)) {
                    break;
                }
                if (stagingBuffer.empty() || stagingWidth <= 0 || stagingHeight <= 0) {
                    frameDirty = false;
                    continue;
                }
                w = stagingWidth;
                h = stagingHeight;
                stride = stagingStride;
                localFrame.swap(stagingBuffer);
                if (stagingBuffer.size() != localFrame.size()) {
                    stagingBuffer.resize(localFrame.size());
                }
                frameDirty = false;
            }

            std::lock_guard<std::mutex> wLock(windowMutex);
            if (!window) continue;

            if (ANativeWindow_getWidth(window) != w || ANativeWindow_getHeight(window) != h) {
                ANativeWindow_setBuffersGeometry(window, w, h, WINDOW_FORMAT_RGBX_8888);
            }

            ANativeWindow_Buffer buffer;
            if (ANativeWindow_lock(window, &buffer, nullptr) == 0) {
                auto* dst = static_cast<uint8_t*>(buffer.bits);
                const int32_t dstStrideBytes = buffer.stride * 4;
                const int32_t copyBytes = std::min(stride, dstStrideBytes);
                const int32_t copyRows = std::min(h, buffer.height);

                if (copyBytes == stride && copyBytes == dstStrideBytes) {
                    std::memcpy(dst, localFrame.data(), static_cast<size_t>(copyBytes) * copyRows);
                } else {
                    const uint8_t* src = localFrame.data();
                    for (int32_t y = 0; y < copyRows; ++y) {
                        std::memcpy(dst + static_cast<size_t>(y) * dstStrideBytes,
                                    src + static_cast<size_t>(y) * stride,
                                    static_cast<size_t>(copyBytes));
                    }
                }
                ANativeWindow_unlockAndPost(window);
            }
        }
    }

    void pushFrameFromGdi(rdpGdi* gdi) {
        if (!gdi || !gdi->primary_buffer || gdi->width <= 0 || gdi->height <= 0) {
            return;
        }
        const int32_t w = gdi->width;
        const int32_t h = gdi->height;
        const int32_t stride = gdi->stride;
        const size_t totalBytes = static_cast<size_t>(stride) * static_cast<size_t>(h);

        {
            std::lock_guard<std::mutex> lock(frameMutex);
            if (stagingBuffer.size() != totalBytes) {
                stagingBuffer.resize(totalBytes);
            }
            std::memcpy(stagingBuffer.data(), gdi->primary_buffer, totalBytes);
            stagingWidth = w;
            stagingHeight = h;
            stagingStride = stride;
            frameDirty = true;
        }
        frameCv.notify_one();
    }
};

static VelxSession* getSession(rdpContext* context) {
    if (!context) return nullptr;
    auto* vctx = reinterpret_cast<VelxRdpContext*>(context);
    return vctx->session;
}

static void onChannelConnected(void* context, const ChannelConnectedEventArgs* e) {
    auto* rdpCtx = static_cast<rdpContext*>(context);
    auto* session = getSession(rdpCtx);
    if (!rdpCtx || !e || !e->name) return;

    if (strcmp(e->name, RDPGFX_DVC_CHANNEL_NAME) == 0) {
        LOGI("RDPGFX channel connected (H.264 / Hardware MediaCodec path ready)");
        if (rdpCtx->gdi) {
            gdi_graphics_pipeline_init(rdpCtx->gdi, static_cast<RdpgfxClientContext*>(e->pInterface));
        }
    } else if (strcmp(e->name, DISP_DVC_CHANNEL_NAME) == 0) {
        LOGI("DISP channel connected (Dynamic resolution enabled)");
        if (session) {
            session->dispContext = static_cast<DispClientContext*>(e->pInterface);
        }
    }
}

static void onChannelDisconnected(void* context, const ChannelDisconnectedEventArgs* e) {
    auto* rdpCtx = static_cast<rdpContext*>(context);
    auto* session = getSession(rdpCtx);
    if (!rdpCtx || !e || !e->name) return;

    if (strcmp(e->name, RDPGFX_DVC_CHANNEL_NAME) == 0) {
        if (rdpCtx->gdi) {
            gdi_graphics_pipeline_uninit(rdpCtx->gdi, static_cast<RdpgfxClientContext*>(e->pInterface));
        }
    } else if (strcmp(e->name, DISP_DVC_CHANNEL_NAME) == 0) {
        if (session) {
            session->dispContext = nullptr;
        }
    }
}

static BOOL velxBeginPaint(rdpContext* context) {
    if (!context || !context->gdi || !context->gdi->primary || !context->gdi->primary->hdc) {
        return TRUE;
    }
    HGDI_WND hwnd = context->gdi->primary->hdc->hwnd;
    if (hwnd && hwnd->invalid) {
        hwnd->invalid->null = TRUE;
        hwnd->ninvalid = 0;
    }
    return TRUE;
}

struct VelxPointer {
    rdpPointer pointer;
    bool isTextBeam;
};

static bool detectIBeamPointer(const rdpPointer* p) {
    if (!p || p->width == 0 || p->height == 0 || p->width > 128 || p->height > 128) {
        return false;
    }
    const int w = static_cast<int>(p->width);
    const int h = static_cast<int>(p->height);

    // Arrow and hand pointers typically have their hotspot near the very top edge (yPos <= 3).
    // Standard I-Beam text cursors have their hotspot near the vertical middle.
    if (static_cast<int>(p->yPos) < 4) {
        return false;
    }

    int minX = w, maxX = -1, minY = h, maxY = -1;
    int visiblePixels = 0;

    if (p->xorBpp == 32 && p->xorMaskData && p->lengthXorMask >= static_cast<UINT32>(w * h * 4)) {
        for (int y = 0; y < h; ++y) {
            for (int x = 0; x < w; ++x) {
                const uint8_t* px = p->xorMaskData + (y * w + x) * 4;
                if (px[3] > 64) {
                    visiblePixels++;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
    } else if (p->andMaskData && p->lengthAndMask > 0) {
        const int andStride = ((w + 15) / 16) * 2;
        if (p->lengthAndMask >= static_cast<UINT32>(andStride * h)) {
            for (int y = 0; y < h; ++y) {
                for (int x = 0; x < w; ++x) {
                    const uint8_t andBit = (p->andMaskData[y * andStride + (x / 8)] >> (7 - (x % 8))) & 1u;
                    bool xorSet = false;
                    if (p->xorMaskData && p->xorBpp == 1 && p->lengthXorMask >= static_cast<UINT32>(andStride * h)) {
                        xorSet = ((p->xorMaskData[y * andStride + (x / 8)] >> (7 - (x % 8))) & 1u) != 0;
                    }
                    if (andBit == 0 || xorSet) {
                        visiblePixels++;
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                    }
                }
            }
        }
    }

    if (visiblePixels < 10 || maxX < minX || maxY < minY) {
        return false;
    }

    const int bboxW = maxX - minX + 1;
    const int bboxH = maxY - minY + 1;
    // Narrow, tall I-Beam profile (e.g. 7x16, 9x20, 11x24)
    return (bboxH >= 12 && bboxW >= 3 && bboxW <= 15 && bboxH * 10 >= bboxW * 13);
}

static BOOL velxPointerNew(rdpContext* context, rdpPointer* pointer) {
    (void)context;
    if (!pointer) return FALSE;
    auto* vp = reinterpret_cast<VelxPointer*>(pointer);
    vp->isTextBeam = detectIBeamPointer(pointer);
    return TRUE;
}

static BOOL velxPointerSet(rdpContext* context, const rdpPointer* pointer) {
    auto* session = getSession(context);
    if (session && pointer) {
        const auto* vp = reinterpret_cast<const VelxPointer*>(pointer);
        session->notifyTextCursorChanged(vp->isTextBeam);
    }
    return TRUE;
}

static BOOL velxPointerSetNull(rdpContext* context) {
    auto* session = getSession(context);
    if (session) {
        session->notifyTextCursorChanged(false);
    }
    return TRUE;
}

static BOOL velxPointerSetDefault(rdpContext* context) {
    auto* session = getSession(context);
    if (session) {
        session->notifyTextCursorChanged(false);
    }
    return TRUE;
}

static BOOL velxEndPaint(rdpContext* context) {
    if (!context || !context->gdi) return TRUE;
    auto* session = getSession(context);
    if (!session) return TRUE;

    HGDI_WND hwnd = context->gdi->primary ? context->gdi->primary->hdc->hwnd : nullptr;
    if (hwnd && hwnd->invalid && hwnd->invalid->null) {
        return TRUE;
    }
    // Defer actual blit until current socket burst finishes so full frames appear atomically
    session->gdiFrameDirty.store(true, std::memory_order_release);
    return TRUE;
}

static BOOL velxDesktopResize(rdpContext* context) {
    if (!context || !context->settings || !context->gdi) return FALSE;
    auto* session = getSession(context);
    const UINT32 newW = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopWidth);
    const UINT32 newH = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopHeight);

    LOGI("Desktop resized by server: %ux%u", newW, newH);
    if (!gdi_resize(context->gdi, newW, newH)) {
        LOGE("gdi_resize failed");
        return FALSE;
    }

    if (session) {
        {
            std::lock_guard<std::mutex> lock(session->windowMutex);
            session->desktopWidth = static_cast<int32_t>(newW);
            session->desktopHeight = static_cast<int32_t>(newH);
            if (session->window) {
                ANativeWindow_setBuffersGeometry(
                    session->window, session->desktopWidth, session->desktopHeight,
                    WINDOW_FORMAT_RGBX_8888);
            }
        }
        session->notifyDesktopResized(static_cast<int32_t>(newW), static_cast<int32_t>(newH));
        session->pushFrameFromGdi(context->gdi);
    }
    return TRUE;
}

static DWORD velxVerifyCertificateEx(freerdp* instance, const char* host, UINT16 port,
                                     const char* common_name, const char* subject,
                                     const char* issuer, const char* fingerprint, DWORD flags) {
    // Auto-accept self-signed certificates for cloud/tunnel RDP hosts
    LOGI("Auto-accepting server certificate for %s:%u", host ? host : "", port);
    return 2; // Accept temporarily for session
}

static DWORD velxVerifyChangedCertificateEx(freerdp* instance, const char* host, UINT16 port,
                                            const char* common_name, const char* subject,
                                            const char* issuer, const char* new_fingerprint,
                                            const char* old_subject, const char* old_issuer,
                                            const char* old_fingerprint, DWORD flags) {
    LOGI("Auto-accepting changed server certificate for %s:%u", host ? host : "", port);
    return 2; // Accept temporarily for session
}

static BOOL velxLoadChannels(freerdp* instance) {
    if (!instance || !instance->context || !instance->context->settings) return FALSE;
    freerdp_register_addin_provider(freerdp_channels_load_static_addin_entry, 0);
    if (!freerdp_client_load_addins(instance->context->channels, instance->context->settings)) {
        LOGW("freerdp_client_load_addins returned FALSE; continuing with base RDP");
    }
    return TRUE;
}

static BOOL velxPreConnect(freerdp* instance) {
    if (!instance || !instance->context || !instance->context->settings) return FALSE;
    rdpContext* context = instance->context;
    rdpSettings* settings = context->settings;

    PubSub_SubscribeChannelConnected(context->pubSub, onChannelConnected);
    PubSub_SubscribeChannelDisconnected(context->pubSub, onChannelDisconnected);

    freerdp_settings_set_bool(settings, FreeRDP_SoftwareGdi, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_SupportDynamicChannels, TRUE);

    return TRUE;
}

static BOOL velxPostConnect(freerdp* instance) {
    if (!instance || !instance->context) return FALSE;
    rdpContext* context = instance->context;
    auto* session = getSession(context);

    // PIXEL_FORMAT_RGBX32 directly matches Android WINDOW_FORMAT_RGBX_8888 (zero color conversion)
    if (!gdi_init(instance, PIXEL_FORMAT_RGBX32)) {
        LOGE("gdi_init failed");
        return FALSE;
    }

    rdpUpdate* update = context->update;
    update->BeginPaint = velxBeginPaint;
    update->EndPaint = velxEndPaint;
    update->DesktopResize = velxDesktopResize;

    // Register custom pointer observer for optional Auto-Keyboard (I-Beam cursor detection)
    if (context->graphics) {
        rdpPointer pointer{};
        pointer.size = sizeof(VelxPointer);
        pointer.New = velxPointerNew;
        pointer.Set = velxPointerSet;
        pointer.SetNull = velxPointerSetNull;
        pointer.SetDefault = velxPointerSetDefault;
        graphics_register_pointer(context->graphics, &pointer);
    }

    if (session) {
        const int32_t w = static_cast<int32_t>(
            freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopWidth));
        const int32_t h = static_cast<int32_t>(
            freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopHeight));
        {
            std::lock_guard<std::mutex> lock(session->windowMutex);
            session->desktopWidth = w;
            session->desktopHeight = h;
            if (session->window) {
                ANativeWindow_setBuffersGeometry(
                    session->window, w, h, WINDOW_FORMAT_RGBX_8888);
            }
        }
        session->connected.store(true, std::memory_order_release);
        session->notifyConnected(w, h);
    }

    return TRUE;
}

static void velxPostDisconnect(freerdp* instance) {
    if (!instance || !instance->context) return;
    rdpContext* context = instance->context;
    auto* session = getSession(context);

    PubSub_UnsubscribeChannelConnected(context->pubSub, onChannelConnected);
    PubSub_UnsubscribeChannelDisconnected(context->pubSub, onChannelDisconnected);

    if (session) {
        session->dispContext = nullptr;
        session->connected.store(false, std::memory_order_release);
    }

    if (context->gdi) {
        gdi_free(instance);
    }
}

template <typename Ret>
static Ret velxGlobalInitImpl() {
    freerdp_register_addin_provider(freerdp_channels_load_static_addin_entry, 0);
    if constexpr (!std::is_void_v<Ret>) {
        return TRUE;
    }
}

static void velxGlobalUninit() {
}

static BOOL velxClientNew(freerdp* instance, rdpContext* context) {
    if (!instance || !context) return FALSE;
    instance->PreConnect = velxPreConnect;
    instance->LoadChannels = velxLoadChannels;
    instance->PostConnect = velxPostConnect;
    instance->PostDisconnect = velxPostDisconnect;
    instance->VerifyCertificateEx = velxVerifyCertificateEx;
    instance->VerifyChangedCertificateEx = velxVerifyChangedCertificateEx;
    return TRUE;
}

static void velxClientFree(freerdp* instance, rdpContext* context) {
    (void)instance;
    (void)context;
}

static int velxClientStart(rdpContext* context) {
    (void)context;
    return 0;
}

static int velxClientStop(rdpContext* context) {
    (void)context;
    return 0;
}

static std::string describeFreeRdpError(UINT32 err) {
    if (err == FREERDP_ERROR_NONE) {
        return "Sesi berakhir";
    }
    const char* name = freerdp_get_last_error_name(err);
    const char* desc = freerdp_get_last_error_string(err);
    switch (err) {
#ifdef FREERDP_ERROR_AUTHENTICATION_FAILED
        case FREERDP_ERROR_AUTHENTICATION_FAILED:
#endif
#ifdef FREERDP_ERROR_SECURITY_NEGO_CONNECT_FAILED
        case FREERDP_ERROR_SECURITY_NEGO_CONNECT_FAILED:
#endif
            return "Autentikasi gagal. Periksa username & password.";
#ifdef FREERDP_ERROR_DNS_NAME_NOT_FOUND
        case FREERDP_ERROR_DNS_NAME_NOT_FOUND:
            return "Host tidak ditemukan (DNS gagal).";
#endif
#ifdef FREERDP_ERROR_CONNECT_FAILED
        case FREERDP_ERROR_CONNECT_FAILED:
#endif
#ifdef FREERDP_ERROR_CONNECT_TRANSPORT_FAILED
        case FREERDP_ERROR_CONNECT_TRANSPORT_FAILED:
#endif
            return "Gagal terhubung ke host/port.";
#ifdef FREERDP_ERROR_CONNECT_NO_OR_MISSING_CREDENTIALS
        case FREERDP_ERROR_CONNECT_NO_OR_MISSING_CREDENTIALS:
            return "Kredensial dibutuhkan oleh server.";
#endif
#ifdef FREERDP_ERROR_CONNECT_CANCELLED
        case FREERDP_ERROR_CONNECT_CANCELLED:
            return "Koneksi dibatalkan.";
#endif
        default:
            break;
    }
    if (desc && desc[0] != '\0') {
        return std::string(desc);
    }
    if (name && name[0] != '\0') {
        return std::string(name);
    }
    return "Koneksi terputus (kode " + std::to_string(err) + ")";
}

static void configureSettings(VelxSession* session, rdpSettings* settings) {
    // Endpoint & credentials
    freerdp_settings_set_string(settings, FreeRDP_ServerHostname, session->host.c_str());
    freerdp_settings_set_uint32(settings, FreeRDP_ServerPort, static_cast<UINT32>(session->port));

    if (!session->username.empty()) {
        freerdp_settings_set_string(settings, FreeRDP_Username, session->username.c_str());
    }
    if (!session->password.empty()) {
        freerdp_settings_set_string(settings, FreeRDP_Password, session->password.c_str());
    }
    if (!session->domain.empty()) {
        freerdp_settings_set_string(settings, FreeRDP_Domain, session->domain.c_str());
    }

    // Align width/height to multiple of 4 (required by H.264/AVC encoders & xRDP)
    UINT32 w = static_cast<UINT32>(std::max(640, session->initialWidth)) & ~3u;
    UINT32 h = static_cast<UINT32>(std::max(480, session->initialHeight)) & ~3u;
    freerdp_settings_set_uint32(settings, FreeRDP_DesktopWidth, w);
    freerdp_settings_set_uint32(settings, FreeRDP_DesktopHeight, h);
    freerdp_settings_set_uint32(settings, FreeRDP_ColorDepth, 32);
    freerdp_settings_set_bool(settings, FreeRDP_SoftwareGdi, TRUE);
    freerdp_settings_set_uint32(settings, FreeRDP_OsMajorType, OSMAJORTYPE_UNIX);
    freerdp_settings_set_uint32(settings, FreeRDP_OsMinorType, OSMINORTYPE_NATIVE_XSERVER);

    // Auto-accept self-signed certs
    freerdp_settings_set_bool(settings, FreeRDP_IgnoreCertificate, TRUE);

    // Compatible with both Windows RDP (NLA/TLS) and xRDP Linux (TLS/RDP)
    // Disable NLA automatically when username is empty so login-screen/xRDP works cleanly
    freerdp_settings_set_bool(settings, FreeRDP_NlaSecurity, session->username.empty() ? FALSE : TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_TlsSecurity, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_RdpSecurity, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_NegotiateSecurityLayer, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_UseRdpSecurityLayer, FALSE);

    // Prioritize UDP Multitransport with seamless fallback to TCP (ngrok/FRP/Playit)
    freerdp_settings_set_bool(settings, FreeRDP_SupportMultitransport, TRUE);
    freerdp_settings_set_uint32(
        settings,
        FreeRDP_MultitransportFlags,
        TRANSPORT_TYPE_UDP_FECR | TRANSPORT_TYPE_UDP_FECL | TRANSPORT_TYPE_UDP_PREFERRED);

    // Dynamic Display Control (resize on rotate / preset switch)
    freerdp_settings_set_bool(settings, FreeRDP_SupportDynamicChannels, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_SupportDisplayControl, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_DynamicResolutionUpdate, TRUE);

    // RDPGFX + H.264 Hardware MediaCodec + RemoteFX/NSCodec fallback for fast full-frame updates
    freerdp_settings_set_bool(settings, FreeRDP_SupportGraphicsPipeline, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_GfxH264, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_RemoteFxCodec, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_NSCodec, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_FastPathOutput, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_FastPathInput, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_FrameMarkerCommandEnabled, TRUE);
    freerdp_settings_set_bool(settings, FreeRDP_SurfaceFrameMarkerEnabled, TRUE);

    // Disable unused heavy redirections to stay ultra-lightweight
    freerdp_settings_set_bool(settings, FreeRDP_AudioPlayback, FALSE);
    freerdp_settings_set_bool(settings, FreeRDP_AudioCapture, FALSE);
    freerdp_settings_set_bool(settings, FreeRDP_DeviceRedirection, FALSE);
    freerdp_settings_set_bool(settings, FreeRDP_RedirectClipboard, FALSE);

    if (session->perfMode == 1) {
        // MODE: GAME / CEPAT — Force AVC420 H.264, strip Windows eye-candy, minimal latency
        freerdp_settings_set_bool(settings, FreeRDP_NetworkAutoDetect, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_GfxAVC444, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_GfxAVC444v2, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_GfxSmallCache, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_GfxThinClient, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableWallpaper, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableThemes, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableFullWindowDrag, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableMenuAnims, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_AllowFontSmoothing, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_AllowDesktopComposition, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_CompressionEnabled, FALSE);
    } else {
        // MODE: STANDAR — Sharp text (AVC444), balanced compression for work/coding
        freerdp_settings_set_bool(settings, FreeRDP_NetworkAutoDetect, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_GfxAVC444, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_GfxAVC444v2, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableWallpaper, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableThemes, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableFullWindowDrag, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_DisableMenuAnims, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_AllowFontSmoothing, TRUE);
        freerdp_settings_set_bool(settings, FreeRDP_AllowDesktopComposition, FALSE);
        freerdp_settings_set_bool(settings, FreeRDP_CompressionEnabled, TRUE);
        freerdp_settings_set_uint32(settings, FreeRDP_CompressionLevel, PACKET_COMPR_TYPE_RDP61);
    }
}

static void ensureAndroidEnvironment(const VelxSession* session) {
    if (!session) return;
    if (!session->homeDir.empty()) {
        mkdir(session->homeDir.c_str(), 0700);
        std::string configDir = session->homeDir + "/.config";
        std::string freerdpConfigDir = configDir + "/freerdp";
        mkdir(configDir.c_str(), 0700);
        mkdir(freerdpConfigDir.c_str(), 0700);

        setenv("HOME", session->homeDir.c_str(), 1);
        setenv("XDG_CONFIG_HOME", configDir.c_str(), 1);
        setenv("XDG_DATA_HOME", session->homeDir.c_str(), 1);
    }
    if (!session->cacheDir.empty()) {
        mkdir(session->cacheDir.c_str(), 0700);
        setenv("XDG_CACHE_HOME", session->cacheDir.c_str(), 1);
        setenv("TMPDIR", session->cacheDir.c_str(), 1);
    }
}

static void runSessionLoop(VelxSession* session) {
    session->notifyConnecting();
    initFreeRdpLoggingOnce();
    clearLastWlogError();
    ensureAndroidEnvironment(session);

    RDP_CLIENT_ENTRY_POINTS entryPoints{};
    entryPoints.Version = RDP_CLIENT_INTERFACE_VERSION;
    entryPoints.Size = sizeof(RDP_CLIENT_ENTRY_POINTS);
    entryPoints.ContextSize = sizeof(VelxRdpContext);
    entryPoints.GlobalInit = &velxGlobalInitImpl<decltype(entryPoints.GlobalInit())>;
    entryPoints.GlobalUninit = velxGlobalUninit;
    entryPoints.ClientNew = velxClientNew;
    entryPoints.ClientFree = velxClientFree;
    entryPoints.ClientStart = velxClientStart;
    entryPoints.ClientStop = velxClientStop;

    rdpContext* context = freerdp_client_context_new(&entryPoints);
    if (!context) {
        const char* homeEnv = std::getenv("HOME");
        std::string diag = std::string("Gagal inisialisasi engine FreeRDP (HOME=") +
                           (homeEnv ? homeEnv : "null") + ").";
        LOGE("%s", diag.c_str());
        session->notifyError(diag);
        session->running.store(false, std::memory_order_release);
        session->frameCv.notify_all();
        return;
    }

    auto* vctx = reinterpret_cast<VelxRdpContext*>(context);
    vctx->session = session;
    session->context = context;

    freerdp* instance = context->instance;
    configureSettings(session, context->settings);

    LOGI("Connecting to %s:%d (perfMode=%d, %dx%d)",
         session->host.c_str(), session->port, session->perfMode,
         session->initialWidth, session->initialHeight);

    if (!freerdp_connect(instance)) {
        UINT32 err = freerdp_get_last_error(context);
        std::string errMsg = describeFreeRdpError(err);
        std::string wlogDetail = getLastWlogError();
        if (!wlogDetail.empty()) {
            errMsg += "\n(" + wlogDetail + ")";
        }
        LOGE("freerdp_connect failed: 0x%08X (%s)", err, errMsg.c_str());

        if (!session->stopRequested.load(std::memory_order_acquire)) {
            session->notifyError(errMsg);
        } else {
            session->notifyDisconnected("Ditutup");
        }
        session->context = nullptr;
        freerdp_client_context_free(context);
        session->running.store(false, std::memory_order_release);
        session->frameCv.notify_all();
        return;
    }

    HANDLE handles[MAXIMUM_WAIT_OBJECTS];
    while (!session->stopRequested.load(std::memory_order_acquire) &&
           !freerdp_shall_disconnect_context(context)) {
        DWORD count = freerdp_get_event_handles(context, handles, MAXIMUM_WAIT_OBJECTS);
        if (count == 0) {
            LOGE("freerdp_get_event_handles returned 0");
            break;
        }

        // Low-timeout wait keeps stop/disconnect responsive while burning 0% idle CPU
        DWORD waitStatus = WaitForMultipleObjects(count, handles, FALSE, 50);
        if (waitStatus == WAIT_FAILED) {
            LOGE("WaitForMultipleObjects failed");
            break;
        }

        if (!freerdp_check_event_handles(context)) {
            UINT32 err = freerdp_get_last_error(context);
            if (err != FREERDP_ERROR_NONE) {
                LOGW("Event loop ended with error 0x%08X", err);
            }
            break;
        }

        // Coalesce burst bitmap strips arriving back-to-back (up to 6ms / 24 packets max)
        // so screen updates present cleanly in one atomic full frame instead of top-to-bottom scanlines.
        if (session->gdiFrameDirty.load(std::memory_order_acquire)) {
            auto burstStart = std::chrono::steady_clock::now();
            int drained = 0;
            while (drained < 24 &&
                   !session->stopRequested.load(std::memory_order_acquire) &&
                   !freerdp_shall_disconnect_context(context)) {
                auto elapsedUs = std::chrono::duration_cast<std::chrono::microseconds>(
                                     std::chrono::steady_clock::now() - burstStart)
                                     .count();
                if (elapsedUs >= 6000) break;

                DWORD c = freerdp_get_event_handles(context, handles, MAXIMUM_WAIT_OBJECTS);
                if (c == 0) break;
                DWORD ready = WaitForMultipleObjects(c, handles, FALSE, 1);
                if (ready == WAIT_TIMEOUT || ready == WAIT_FAILED) break;
                if (!freerdp_check_event_handles(context)) break;
                drained++;
            }

            if (session->gdiFrameDirty.exchange(false, std::memory_order_acq_rel) && context->gdi) {
                session->pushFrameFromGdi(context->gdi);
            }
        }
    }

    UINT32 lastErr = freerdp_get_last_error(context);
    freerdp_disconnect(instance);

    session->context = nullptr;
    freerdp_client_context_free(context);

    session->running.store(false, std::memory_order_release);
    session->frameCv.notify_all();

    if (session->stopRequested.load(std::memory_order_acquire)) {
        session->notifyDisconnected("Koneksi diputus");
    } else if (lastErr != FREERDP_ERROR_NONE) {
        session->notifyError(describeFreeRdpError(lastErr));
    } else {
        session->notifyDisconnected("Sesi berakhir oleh server");
    }
}

static std::string jstringToStdString(JNIEnv* env, jstring jstr) {
    if (!jstr) return {};
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return result;
}

static void splitDomainAndUser(const std::string& rawUser, std::string& outDomain, std::string& outUser) {
    auto backslash = rawUser.find('\\');
    if (backslash != std::string::npos && backslash > 0 && backslash + 1 < rawUser.size()) {
        outDomain = rawUser.substr(0, backslash);
        outUser = rawUser.substr(backslash + 1);
    } else {
        outDomain.clear();
        outUser = rawUser;
    }
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeCreateSession(
    JNIEnv* env, jobject /* thiz */, jobject listener, jstring jHomeDir, jstring jCacheDir) {
    if (!g_jvm) {
        env->GetJavaVM(&g_jvm);
    }
    auto* session = new VelxSession();
    session->homeDir = jstringToStdString(env, jHomeDir);
    session->cacheDir = jstringToStdString(env, jCacheDir);
    ensureAndroidEnvironment(session);

    if (listener) {
        session->listenerGlobalRef = env->NewGlobalRef(listener);
        jclass cls = env->GetObjectClass(listener);
        session->onConnectingMethod = env->GetMethodID(cls, "onConnecting", "()V");
        session->onConnectedMethod = env->GetMethodID(cls, "onConnected", "(II)V");
        session->onDisconnectedMethod = env->GetMethodID(cls, "onDisconnected", "(Ljava/lang/String;)V");
        session->onErrorMethod = env->GetMethodID(cls, "onError", "(Ljava/lang/String;)V");
        session->onDesktopResizedMethod = env->GetMethodID(cls, "onDesktopResized", "(II)V");
        session->onTextCursorChangedMethod = env->GetMethodID(cls, "onTextCursorChanged", "(Z)V");
        env->DeleteLocalRef(cls);
    }
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT void JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeSetSurface(
    JNIEnv* env, jobject /* thiz */, jlong handle, jobject surface) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session) return;

    ANativeWindow* window = surface ? ANativeWindow_fromSurface(env, surface) : nullptr;
    session->setSurface(window);
    if (window) {
        // setSurface acquires its own reference, release local reference from fromSurface
        ANativeWindow_release(window);
    }
}

JNIEXPORT void JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeConnect(
    JNIEnv* env, jobject /* thiz */, jlong handle,
    jstring jHost, jint port, jstring jUser, jstring jPass,
    jint width, jint height, jint perfMode) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session) return;

    if (session->running.exchange(true)) {
        return;
    }

    // Join any previously ended worker threads before reconnecting
    if (session->sessionThread.joinable()) {
        session->sessionThread.join();
    }
    if (session->renderThread.joinable()) {
        session->renderThread.join();
    }

    session->stopRequested.store(false, std::memory_order_release);
    session->host = jstringToStdString(env, jHost);
    session->port = port;
    std::string rawUser = jstringToStdString(env, jUser);
    splitDomainAndUser(rawUser, session->domain, session->username);
    session->password = jstringToStdString(env, jPass);
    session->initialWidth = width;
    session->initialHeight = height;
    session->desktopWidth = width;
    session->desktopHeight = height;
    session->perfMode = perfMode;

    session->renderThread = std::thread([session]() {
        session->presentLoop();
    });

    session->sessionThread = std::thread([session]() {
        runSessionLoop(session);
    });
}

JNIEXPORT void JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeDisconnect(
    JNIEnv* /* env */, jobject /* thiz */, jlong handle) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session) return;

    session->stopRequested.store(true, std::memory_order_release);
    if (session->context) {
        freerdp_abort_connect_context(session->context);
    }
    session->running.store(false, std::memory_order_release);
    session->frameCv.notify_all();
}

JNIEXPORT void JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeDestroySession(
    JNIEnv* env, jobject /* thiz */, jlong handle) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session) return;

    session->stopRequested.store(true, std::memory_order_release);
    if (session->context) {
        freerdp_abort_connect_context(session->context);
    }
    session->running.store(false, std::memory_order_release);
    session->frameCv.notify_all();

    if (session->sessionThread.joinable()) {
        session->sessionThread.join();
    }
    if (session->renderThread.joinable()) {
        session->renderThread.join();
    }

    session->setSurface(nullptr);

    if (session->listenerGlobalRef) {
        env->DeleteGlobalRef(session->listenerGlobalRef);
        session->listenerGlobalRef = nullptr;
    }

    delete session;
}

JNIEXPORT void JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeSendMouseEvent(
    JNIEnv* /* env */, jobject /* thiz */, jlong handle, jint flags, jint x, jint y) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session || !session->connected.load(std::memory_order_acquire) || !session->context) return;

    rdpInput* input = session->context->input;
    if (!input) return;

    const UINT16 clampedX = static_cast<UINT16>(std::max(0, std::min(x, session->desktopWidth - 1)));
    const UINT16 clampedY = static_cast<UINT16>(std::max(0, std::min(y, session->desktopHeight - 1)));
    freerdp_input_send_mouse_event(input, static_cast<UINT16>(flags), clampedX, clampedY);
}

JNIEXPORT void JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeSendScancode(
    JNIEnv* /* env */, jobject /* thiz */, jlong handle, jint scancode, jboolean extended, jboolean down) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session || !session->connected.load(std::memory_order_acquire) || !session->context) return;

    rdpInput* input = session->context->input;
    if (!input) return;

    UINT32 rdpScan = static_cast<UINT32>(scancode & 0xFF);
    if (extended) {
        rdpScan |= KBDEXT;
    }
    freerdp_input_send_keyboard_event_ex(input, down ? TRUE : FALSE, FALSE, rdpScan);
}

JNIEXPORT void JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeSendUnicode(
    JNIEnv* /* env */, jobject /* thiz */, jlong handle, jint codePoint, jboolean down) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session || !session->connected.load(std::memory_order_acquire) || !session->context) return;

    rdpInput* input = session->context->input;
    if (!input) return;

    UINT16 flags = down ? 0 : KBD_FLAGS_RELEASE;
    freerdp_input_send_unicode_keyboard_event(input, flags, static_cast<UINT16>(codePoint & 0xFFFF));
}

JNIEXPORT jboolean JNICALL
Java_id_velx_rdp_nativebridge_VelxRdpEngine_nativeResizeDesktop(
    JNIEnv* /* env */, jobject /* thiz */, jlong handle, jint width, jint height) {
    auto* session = reinterpret_cast<VelxSession*>(handle);
    if (!session || !session->connected.load(std::memory_order_acquire) || !session->dispContext) {
        return JNI_FALSE;
    }

    UINT32 alignedW = static_cast<UINT32>(std::max(640, width)) & ~3u;
    UINT32 alignedH = static_cast<UINT32>(std::max(480, height)) & ~3u;

    DISPLAY_CONTROL_MONITOR_LAYOUT layout{};
    layout.Flags = DISPLAY_CONTROL_MONITOR_PRIMARY;
    layout.Left = 0;
    layout.Top = 0;
    layout.Width = alignedW;
    layout.Height = alignedH;
    layout.PhysicalWidth = alignedW;
    layout.PhysicalHeight = alignedH;
    layout.Orientation = (alignedW >= alignedH) ? ORIENTATION_LANDSCAPE : ORIENTATION_PORTRAIT;
    layout.DesktopScaleFactor = 100;
    layout.DeviceScaleFactor = 100;

    UINT rc = session->dispContext->SendMonitorLayout(session->dispContext, 1, &layout);
    return (rc == CHANNEL_RC_OK) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
