/**
 * live2d_jni.cpp  –  Reisa Kusuguri Android Native
 * Target : Infinix Hot 9 / Mali-G52 / arm64-v8a / OpenGL ES 2.0
 * SDK    : Live2D Cubism SDK for Native 5-r.5
 *
 * FIX LOG:
 *  - Verbose LOGI at every init step so we can see exactly where it fails
 *  - CubismMotion::Create now uses correct SDK-5 signature (no cast needed)
 *  - Projection matrix now scales model to fill screen properly
 *  - GL state fully reset before every DrawModel call
 *  - stb_image included via CI sed patch (STB_IMAGE_IMPLEMENTATION defined before this file)
 */

#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <GLES2/gl2.h>
#include <EGL/egl.h>

#include <string>
#include <vector>
#include <memory>
#include <cmath>
#include <cstring>
#include <cstdlib>
#include <ctime>

// ── Cubism SDK 5 headers ──────────────────────────────────────────────────────
#include "CubismFramework.hpp"
#include "Model/CubismUserModel.hpp"
#include "Motion/CubismMotionManager.hpp"
#include "Motion/CubismMotion.hpp"
#include "Rendering/OpenGL/CubismRenderer_OpenGLES2.hpp"
#include "CubismModelSettingJson.hpp"
#include "CubismDefaultParameterId.hpp"
#include "Id/CubismIdManager.hpp"
#include "Math/CubismMatrix44.hpp"

#define LOG_TAG "Live2DJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

using namespace Live2D::Cubism::Core;
using namespace Live2D::Cubism::Framework;
using namespace Live2D::Cubism::Framework::Rendering;

// ─────────────────────────────────────────────────────────────────────────────
// Cubism allocator
// ─────────────────────────────────────────────────────────────────────────────
class SimpleAllocator : public Csm::ICubismAllocator {
public:
    void* Allocate(const Csm::csmSizeType size) override         { return malloc(size); }
    void  Deallocate(void* mem)                 override         { free(mem); }
    void* AllocateAligned(const Csm::csmSizeType size,
                          const Csm::csmUint32 align) override   {
        size_t offset = align - 1 + sizeof(void*);
        void* p1 = malloc(size + offset);
        if (!p1) return nullptr;
        void** p2 = reinterpret_cast<void**>(
            (reinterpret_cast<size_t>(p1) + offset) & ~(align - 1));
        p2[-1] = p1;
        return p2;
    }
    void DeallocateAligned(void* mem) override {
        free(*(reinterpret_cast<void**>(mem) - 1));
    }
};

static SimpleAllocator gAllocator;
static AAssetManager*  gAssetMgr = nullptr;

// ─────────────────────────────────────────────────────────────────────────────
// Asset loader
// ─────────────────────────────────────────────────────────────────────────────
static std::vector<uint8_t> LoadAsset(const std::string& path) {
    if (!gAssetMgr) { LOGE("LoadAsset: gAssetMgr is null for %s", path.c_str()); return {}; }
    AAsset* a = AAssetManager_open(gAssetMgr, path.c_str(), AASSET_MODE_BUFFER);
    if (!a) { LOGE("LoadAsset: not found: %s", path.c_str()); return {}; }
    size_t len = static_cast<size_t>(AAsset_getLength(a));
    std::vector<uint8_t> buf(len);
    AAsset_read(a, buf.data(), len);
    AAsset_close(a);
    LOGI("LoadAsset OK: %s (%zu bytes)", path.c_str(), len);
    return buf;
}

// ─────────────────────────────────────────────────────────────────────────────
// GL texture loader  (uses stb_image injected by CI)
// ─────────────────────────────────────────────────────────────────────────────
static GLuint LoadGLTexture(const std::string& assetPath) {
    auto buf = LoadAsset(assetPath);
    if (buf.empty()) return 0;

    GLuint texId = 0;

#ifdef STB_IMAGE_INCLUDED
    int w = 0, h = 0, ch = 0;
    unsigned char* px = stbi_load_from_memory(
        buf.data(), static_cast<int>(buf.size()), &w, &h, &ch, 4);
    if (!px) {
        LOGE("stbi_load failed for: %s  reason: %s", assetPath.c_str(), stbi_failure_reason());
        return 0;
    }
    glGenTextures(1, &texId);
    glBindTexture(GL_TEXTURE_2D, texId);
    // GL_LINEAR (no mipmap) — avoids glGenerateMipmap crash on some Mali drivers
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0,
                 GL_RGBA, GL_UNSIGNED_BYTE, px);
    stbi_image_free(px);
    LOGI("Texture OK: %s  [%dx%d] id=%u", assetPath.c_str(), w, h, texId);
#else
    // Fallback: 1×1 magenta so the model is at least visible (not invisible)
    glGenTextures(1, &texId);
    glBindTexture(GL_TEXTURE_2D, texId);
    uint8_t px[4] = {255, 0, 255, 255};
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0,
                 GL_RGBA, GL_UNSIGNED_BYTE, px);
    LOGE("stb_image NOT available – using 1×1 magenta for: %s", assetPath.c_str());
#endif
    glBindTexture(GL_TEXTURE_2D, 0);
    return texId;
}

// ─────────────────────────────────────────────────────────────────────────────
// ReisaApp
// ─────────────────────────────────────────────────────────────────────────────
class ReisaApp {
public:
    // All asset paths are relative to the Android assets root
    static constexpr const char* MODEL_DIR  = "live2d/Reisa/";
    static constexpr const char* MODEL_JSON = "live2d/Reisa/reisa.model3.json";

    bool mInitialized = false;
    int  mWidth  = 1;
    int  mHeight = 1;

    Csm::CubismUserModel*        mModel   = nullptr;
    Csm::CubismModelSettingJson* mSetting = nullptr;
    Csm::CubismMotionManager     mMotionMgr;

    std::vector<GLuint> mTextures;

    // Eye blink
    const Csm::CubismId* mParamEyeLOpen = nullptr;
    const Csm::CubismId* mParamEyeROpen = nullptr;
    float mBlinkTimer = 0.f;

    // Idle timer
    float mIdleTimer = 0.f;
    static constexpr float IDLE_INTERVAL = 8.f;

    struct timespec mLastTime{};

    // ── Init (called on GL thread after surface is created) ──────────────────
    bool Init() {
        LOGI("=== ReisaApp::Init START ===");

        // 1. Load model3.json
        auto jsonBuf = LoadAsset(MODEL_JSON);
        if (jsonBuf.empty()) {
            LOGE("Init FAIL: cannot load %s", MODEL_JSON);
            return false;
        }
        mSetting = new Csm::CubismModelSettingJson(
            reinterpret_cast<const Csm::csmByte*>(jsonBuf.data()),
            static_cast<Csm::csmSizeInt>(jsonBuf.size()));
        if (!mSetting) {
            LOGE("Init FAIL: CubismModelSettingJson alloc failed");
            return false;
        }
        LOGI("Step1 OK: model3.json parsed, textures=%d", mSetting->GetTextureCount());

        // 2. Load moc3
        const char* mocFile = mSetting->GetModelFileName();
        LOGI("Step2: loading moc3: %s", mocFile);
        std::string mocPath = std::string(MODEL_DIR) + mocFile;
        auto mocBuf = LoadAsset(mocPath);
        if (mocBuf.empty()) {
            LOGE("Init FAIL: cannot load moc3: %s", mocPath.c_str());
            return false;
        }

        // 3. Create model
        mModel = new Csm::CubismUserModel();
        mModel->LoadModel(
            reinterpret_cast<const Csm::csmByte*>(mocBuf.data()),
            static_cast<Csm::csmSizeInt>(mocBuf.size()),
            false /* checkConsistency */);

        // SDK5: LoadModel does NOT set _initialized — check GetModel() instead
        if (!mModel->GetModel()) {
            LOGE("Init FAIL: LoadModel failed — moc3 may be corrupt or wrong version");
            return false;
        }
        // Mark as initialized so SDK update pipeline works
        mModel->IsInitialized(true);
        LOGI("Step3 OK: model loaded & initialized");

        // 4. Create OpenGL ES2 renderer
        //    SDK5: CreateRenderer(maskBufferWidth, maskBufferHeight)
        mModel->CreateRenderer(1024, 1024);

        auto* renderer = mModel->GetRenderer<CubismRenderer_OpenGLES2>();
        if (!renderer) {
            LOGE("Init FAIL: GetRenderer<CubismRenderer_OpenGLES2> returned null");
            return false;
        }
        LOGI("Step4 OK: renderer created");

        // 5. Load textures
        int texCount = mSetting->GetTextureCount();
        mTextures.resize(static_cast<size_t>(texCount), 0);
        for (int i = 0; i < texCount; i++) {
            const char* tf = mSetting->GetTextureFileName(i);
            std::string texPath = std::string(MODEL_DIR) + tf;
            LOGI("Step5 tex[%d]: %s", i, texPath.c_str());
            mTextures[static_cast<size_t>(i)] = LoadGLTexture(texPath);
            renderer->BindTexture(
                static_cast<Csm::csmUint32>(i),
                mTextures[static_cast<size_t>(i)]);
        }
        LOGI("Step5 OK: %d textures bound", texCount);

        // 6. Renderer settings
        renderer->IsPremultipliedAlpha(false);

        // 7. Eye blink parameter IDs
        mParamEyeLOpen = CubismFramework::GetIdManager()->GetId(
            Csm::DefaultParameterId::ParamEyeLOpen);
        mParamEyeROpen = CubismFramework::GetIdManager()->GetId(
            Csm::DefaultParameterId::ParamEyeROpen);

        // 8. Done
        clock_gettime(CLOCK_MONOTONIC, &mLastTime);
        mInitialized = true;
        LOGI("=== ReisaApp::Init SUCCESS ===");
        // Note: PlayMotion is NOT called here — it will be called after
        // onSurfaceChanged when the viewport is properly set up.
        return true;
    }

    // ── Surface changed ───────────────────────────────────────────────────────
    void OnSurfaceChanged(int w, int h) {
        mWidth  = w;
        mHeight = h;
        LOGI("SurfaceChanged: %dx%d", w, h);
        UpdateProjection();
        // Start idle motion now that viewport is set
        if (mInitialized) {
            PlayMotion("idle", 0, 2);
        }
    }

    // ── Draw frame ────────────────────────────────────────────────────────────
    void OnDrawFrame() {
        if (!mInitialized || !mModel) return;

        // Delta time
        struct timespec now{};
        clock_gettime(CLOCK_MONOTONIC, &now);
        float dt = static_cast<float>(now.tv_sec  - mLastTime.tv_sec)
                 + static_cast<float>(now.tv_nsec - mLastTime.tv_nsec) * 1e-9f;
        if (dt <= 0.f || dt > 0.5f) dt = 0.016f;
        mLastTime = now;

        // Idle auto-replay
        mIdleTimer += dt;
        if (mIdleTimer >= IDLE_INTERVAL) {
            mIdleTimer = 0.f;
            PlayMotion("idle", 0, 2);
        }

        // Update pipeline (Cubism SDK 5)
        Csm::CubismModel* core = mModel->GetModel();
        if (!core) return;

        core->LoadParameters();
        mMotionMgr.UpdateMotion(core, dt);
        core->SaveParameters();

        // Eye blink (applied after motion so motion doesn't override)
        UpdateBlink(dt);

        // Apply deformations
        core->Update();

        // Set up GL state for Live2D
        glDisable(GL_DEPTH_TEST);
        glDepthMask(GL_FALSE);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glBlendEquation(GL_FUNC_ADD);
        glViewport(0, 0, mWidth, mHeight);

        // Draw
        auto* renderer = mModel->GetRenderer<CubismRenderer_OpenGLES2>();
        if (renderer) {
            renderer->DrawModel();
        }
    }

    // ── Play motion ───────────────────────────────────────────────────────────
    bool PlayMotion(const std::string& group, int index, int priority) {
        if (!mInitialized || !mSetting) return false;

        int count = mSetting->GetMotionCount(group.c_str());
        if (count <= 0) {
            LOGE("PlayMotion: group '%s' has 0 motions", group.c_str());
            return false;
        }
        if (index >= count) index = 0;  // wrap

        const char* mf = mSetting->GetMotionFileName(group.c_str(), index);
        std::string motPath = std::string(MODEL_DIR) + mf;
        LOGI("PlayMotion: %s", motPath.c_str());

        auto buf = LoadAsset(motPath);
        if (buf.empty()) return false;

        // SDK5: CubismMotion::Create returns ACubismMotion*
        Csm::ACubismMotion* motion = Csm::CubismMotion::Create(
            reinterpret_cast<const Csm::csmByte*>(buf.data()),
            static_cast<Csm::csmSizeInt>(buf.size()),
            nullptr,   // onFinished callback
            nullptr,   // onBegan callback
            false      // checkConsistency
        );
        if (!motion) {
            LOGE("PlayMotion: CubismMotion::Create failed for %s", motPath.c_str());
            return false;
        }

        mMotionMgr.StartMotionPriority(motion, /*autoDelete=*/true, priority);
        mIdleTimer = 0.f;
        return true;
    }

    // ── Tap ───────────────────────────────────────────────────────────────────
    void OnTap(float /*nx*/, float /*ny*/) {
        if (!mInitialized) return;
        PlayMotion("idle", 0, 1);
    }

    // ── Release ───────────────────────────────────────────────────────────────
    void Release() {
        mInitialized = false;
        delete mModel;   mModel   = nullptr;
        delete mSetting; mSetting = nullptr;
        for (GLuint t : mTextures) if (t) glDeleteTextures(1, &t);
        mTextures.clear();
    }

private:
    void UpdateProjection() {
        if (!mModel) return;
        auto* renderer = mModel->GetRenderer<CubismRenderer_OpenGLES2>();
        if (!renderer) return;

        Csm::CubismMatrix44 proj;
        proj.LoadIdentity();

        // Scale so the model fills the viewport (portrait mode)
        float ratio = (float)mWidth / (float)mHeight;
        if (ratio < 1.0f) {
            // Portrait: scale X down (model is roughly square)
            proj.Scale(ratio * 2.0f, 2.0f);
        } else {
            // Landscape
            proj.Scale(2.0f, 2.0f / ratio);
        }

        renderer->SetMvpMatrix(&proj);
    }

    void UpdateBlink(float dt) {
        mBlinkTimer += dt;
        float eye = 1.0f;
        const float interval = 4.0f;  // blink every 4s
        const float close    = 0.1f;
        const float hold     = 0.05f;
        const float open     = 0.1f;
        if (mBlinkTimer >= interval) {
            float t = mBlinkTimer - interval;
            if      (t < close)            eye = 1.f - t / close;
            else if (t < close + hold)     eye = 0.f;
            else if (t < close+hold+open)  eye = (t - close - hold) / open;
            else                           mBlinkTimer = 0.f;
        }
        if (mModel && mParamEyeLOpen && mParamEyeROpen) {
            Csm::CubismModel* c = mModel->GetModel();
            if (c) {
                c->SetParameterValue(mParamEyeLOpen, eye);
                c->SetParameterValue(mParamEyeROpen, eye);
            }
        }
    }
};

// ─────────────────────────────────────────────────────────────────────────────
// JNI exports
// ─────────────────────────────────────────────────────────────────────────────
#define JNI_FN(ret, name) \
    extern "C" JNIEXPORT ret JNICALL \
    Java_com_reisa_game_Live2DRenderer_##name

JNI_FN(jlong, nativeInit)(JNIEnv* env, jobject /*thiz*/, jobject assetMgr) {
    LOGI("nativeInit called");

    // Init Cubism Framework (once per process)
    if (!CubismFramework::IsInitialized()) {
        CubismFramework::StartUp(&gAllocator, nullptr);
        CubismFramework::Initialize();
        LOGI("CubismFramework initialized");
    }

    gAssetMgr = AAssetManager_fromJava(env, assetMgr);
    if (!gAssetMgr) {
        LOGE("nativeInit: AAssetManager_fromJava returned null");
        return 0L;
    }

    auto* app = new ReisaApp();
    if (!app->Init()) {
        LOGE("nativeInit: ReisaApp::Init() failed — returning 0");
        delete app;
        return 0L;
    }
    LOGI("nativeInit: success, ptr=%p", app);
    return reinterpret_cast<jlong>(app);
}

JNI_FN(void, nativeSurfaceCreated)(JNIEnv*, jobject, jlong ptr) {
    LOGI("nativeSurfaceCreated ptr=%lld", (long long)ptr);
    // GL context is fresh — nothing extra needed; model loads in nativeInit
}

JNI_FN(void, nativeSurfaceChanged)(JNIEnv*, jobject, jlong ptr, jint w, jint h) {
    if (!ptr) return;
    reinterpret_cast<ReisaApp*>(ptr)->OnSurfaceChanged(w, h);
}

JNI_FN(void, nativeDrawFrame)(JNIEnv*, jobject, jlong ptr) {
    if (!ptr) return;
    reinterpret_cast<ReisaApp*>(ptr)->OnDrawFrame();
}

JNI_FN(jboolean, nativeStartMotion)(JNIEnv* env, jobject, jlong ptr,
                                     jstring group, jint index) {
    if (!ptr) return JNI_FALSE;
    const char* g = env->GetStringUTFChars(group, nullptr);
    bool ok = reinterpret_cast<ReisaApp*>(ptr)->PlayMotion(
        std::string(g), static_cast<int>(index), 3 /*PRIORITY_FORCE*/);
    env->ReleaseStringUTFChars(group, g);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNI_FN(void, nativeOnTap)(JNIEnv*, jobject, jlong ptr, jfloat x, jfloat y) {
    if (!ptr) return;
    reinterpret_cast<ReisaApp*>(ptr)->OnTap(x, y);
}

JNI_FN(void, nativeRelease)(JNIEnv*, jobject, jlong ptr) {
    if (!ptr) return;
    auto* app = reinterpret_cast<ReisaApp*>(ptr);
    app->Release();
    delete app;
    LOGI("nativeRelease done");
}
