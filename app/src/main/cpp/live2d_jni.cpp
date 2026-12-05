/**
 * live2d_jni.cpp
 * JNI bridge: Kotlin Live2DRenderer ↔ Cubism SDK 5 (OpenGL ES 2.0)
 * Target: Infinix Hot 9 / Mali-G52 / arm64-v8a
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

// ── Cubism Framework ──
#include "CubismFramework.hpp"
#include "Model/CubismUserModel.hpp"
#include "Motion/CubismMotionManager.hpp"
#include "Motion/CubismMotion.hpp"
#include "Rendering/OpenGL/CubismRenderer_OpenGLES2.hpp"
#include "CubismModelSettingJson.hpp"
#include "CubismDefaultParameterId.hpp"
#include "Id/CubismIdManager.hpp"
#include "Utils/CubismString.hpp"

#define LOG_TAG "Live2DJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

using namespace Live2D::Cubism::Core;
using namespace Live2D::Cubism::Framework;
using namespace Live2D::Cubism::Framework::Rendering;

// ─────────────────────────────────────────────
// Cubism allocator (required by framework)
// ─────────────────────────────────────────────
class SimpleAllocator : public Csm::ICubismAllocator {
public:
    void* Allocate(const Csm::csmSizeType size) override { return malloc(size); }
    void  Deallocate(void* mem)                 override { free(mem); }
    void* AllocateAligned(const Csm::csmSizeType size, const Csm::csmUint32 align) override {
        void* p = nullptr;
        posix_memalign(&p, align, size);
        return p;
    }
    void DeallocateAligned(void* mem) override { free(mem); }
};

static SimpleAllocator gAllocator;

// ─────────────────────────────────────────────
// Asset helpers
// ─────────────────────────────────────────────
static AAssetManager* gAssetMgr = nullptr;

static std::vector<uint8_t> LoadAsset(const std::string& path) {
    AAsset* asset = AAssetManager_open(gAssetMgr, path.c_str(), AASSET_MODE_BUFFER);
    if (!asset) { LOGE("Asset not found: %s", path.c_str()); return {}; }
    size_t len = AAsset_getLength(asset);
    std::vector<uint8_t> buf(len);
    AAsset_read(asset, buf.data(), len);
    AAsset_close(asset);
    return buf;
}

// ─────────────────────────────────────────────
// App class (wraps one Live2D model)
// ─────────────────────────────────────────────
class ReisaApp {
public:
    static constexpr const char* MODEL_DIR  = "live2d/Reisa/";
    static constexpr const char* MODEL_JSON = "live2d/Reisa/reisa.model3.json";

    bool  mInitialized  = false;
    int   mWidth  = 1, mHeight = 1;

    // Cubism model
    Csm::CubismUserModel* mModel = nullptr;
    Csm::CubismModelSettingJson* mSetting = nullptr;

    // Motion manager
    Csm::CubismMotionManager mMotionMgr;

    // Idle timer
    float mIdleTimer = 0.f;
    static constexpr float IDLE_MOTION_INTERVAL = 5.f;

    // Eye blink params
    const Csm::CubismId* mParamEyeLOpen  = nullptr;
    const Csm::CubismId* mParamEyeROpen  = nullptr;
    float mBlinkTimer = 0.f;
    bool  mBlinking   = false;

    // Last frame time (seconds)
    struct timespec mLastTime{};

    // Texture IDs loaded from assets
    std::vector<GLuint> mTextures;

    // ── Init ──────────────────────────────────
    bool Init() {
        // Load model3.json
        auto jsonBuf = LoadAsset(MODEL_JSON);
        if (jsonBuf.empty()) return false;

        mSetting = new Csm::CubismModelSettingJson(
            reinterpret_cast<const Csm::csmByte*>(jsonBuf.data()),
            static_cast<Csm::csmSizeInt>(jsonBuf.size())
        );

        // Load moc3
        std::string mocPath = std::string(MODEL_DIR) + mSetting->GetModelFileName();
        auto mocBuf = LoadAsset(mocPath);
        if (mocBuf.empty()) return false;

        mModel = new Csm::CubismUserModel();
        mModel->LoadModel(
            reinterpret_cast<const Csm::csmByte*>(mocBuf.data()),
            static_cast<Csm::csmSizeInt>(mocBuf.size())
        );
        if (!mModel->IsInitialized()) {
            LOGE("Model init failed"); return false;
        }

        // Setup renderer (Cubism SDK 5 requires width & height for mask buffer)
        mModel->CreateRenderer(1024, 1024);
        auto* renderer = dynamic_cast<CubismRenderer_OpenGLES2*>(mModel->GetRenderer<CubismRenderer>());
        if (!renderer) { LOGE("No OpenGL ES2 renderer"); return false; }

        // Load textures (OpenGL ES 2.0)
        int texCount = mSetting->GetTextureCount();
        mTextures.resize(texCount, 0);
        for (int i = 0; i < texCount; i++) {
            std::string texPath = std::string(MODEL_DIR) + mSetting->GetTextureFileName(i);
            mTextures[i] = LoadTexture(texPath);
            renderer->BindTexture(i, mTextures[i]);
        }

        // Cubism SDK 5 uses IsPremultipliedAlpha instead of SetIsPremultipliedAlpha
        renderer->IsPremultipliedAlpha(false);

        // Store eye param IDs
        mParamEyeLOpen = CubismFramework::GetIdManager()->GetId(DefaultParameterId::ParamEyeLOpen);
        mParamEyeROpen = CubismFramework::GetIdManager()->GetId(DefaultParameterId::ParamEyeROpen);

        clock_gettime(CLOCK_MONOTONIC, &mLastTime);
        mInitialized = true;

        // Start idle motion (must be called AFTER mInitialized = true)
        PlayMotionByGroup("idle", 0, 2 /*PRIORITY_IDLE*/);

        LOGI("ReisaApp initialized OK");
        return true;
    }

    // ── Surface changed ───────────────────────
    void OnSurfaceChanged(int w, int h) {
        mWidth = w; mHeight = h;
        if (!mInitialized || !mModel) return;
        auto* renderer = mModel->GetRenderer<CubismRenderer>();
        if (!renderer) return;

        CubismMatrix44 proj;
        float ratio = (float)w / (float)h;
        if (w > h) {
            proj.Scale(1.0f / ratio, 1.0f);
        } else {
            proj.Scale(1.0f, ratio);
        }
        renderer->SetMvpMatrix(&proj);
    }

    // ── Draw frame ────────────────────────────
    void OnDrawFrame() {
        if (!mInitialized || !mModel || !mModel->GetModel()) return;

        // Delta time
        struct timespec now{};
        clock_gettime(CLOCK_MONOTONIC, &now);
        float dt = (now.tv_sec  - mLastTime.tv_sec)
                 + (now.tv_nsec - mLastTime.tv_nsec) * 1e-9f;
        if (dt <= 0.f || dt > 1.f) dt = 0.016f;
        mLastTime = now;

        // Idle auto-play
        mIdleTimer += dt;
        if (mIdleTimer >= IDLE_MOTION_INTERVAL) {
            mIdleTimer = 0.f;
            PlayMotionByGroup("idle", 0, 2);
        }

        // Update parameters & motion (Cubism SDK 5 pipeline)
        Csm::CubismModel* coreModel = mModel->GetModel();
        coreModel->LoadParameters();
        mMotionMgr.UpdateMotion(coreModel, dt);
        coreModel->SaveParameters();

        // Eye blink override after motion
        UpdateBlink(dt);

        // Apply vertex updates
        coreModel->Update();

        // Enable alpha blending & configure render state for Cubism SDK 5
        glViewport(0, 0, mWidth, mHeight);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

        auto* renderer = dynamic_cast<CubismRenderer_OpenGLES2*>(
            mModel->GetRenderer<CubismRenderer>()
        );
        if (renderer) {
            GLint currentFbo = 0;
            glGetIntegerv(GL_FRAMEBUFFER_BINDING, &currentFbo);
            int viewport[4] = {0, 0, mWidth, mHeight};
            renderer->SetRenderState(static_cast<GLuint>(currentFbo), viewport);
            renderer->DrawModel();
        }
    }

    // ── Motion ────────────────────────────────
    bool PlayMotionByGroup(const std::string& group, int index, int priority) {
        if (!mInitialized) return false;
        if (!mSetting) return false;

        int count = mSetting->GetMotionCount(group.c_str());
        if (count <= 0 || index >= count) {
            LOGE("Motion group '%s' index %d not found", group.c_str(), index);
            return false;
        }
        std::string motionFile = std::string(MODEL_DIR)
            + mSetting->GetMotionFileName(group.c_str(), index);

        auto motBuf = LoadAsset(motionFile);
        if (motBuf.empty()) return false;

        auto* motion = static_cast<CubismMotion*>(
            CubismMotion::Create(
                reinterpret_cast<const Csm::csmByte*>(motBuf.data()),
                static_cast<Csm::csmSizeInt>(motBuf.size())
            )
        );
        if (!motion) return false;

        mMotionMgr.StartMotionPriority(motion, true, priority);
        mIdleTimer = 0.f; // reset idle timer on explicit play
        return true;
    }

    // ── Tap hit test → idle motion ─────────────
    void OnTap(float nx, float ny) {
        if (!mInitialized) return;
        PlayMotionByGroup("idle", 0, 1);
    }

    // ── Release ───────────────────────────────
    void Release() {
        if (mModel) {
            delete mModel; mModel = nullptr;
        }
        if (mSetting) {
            delete mSetting; mSetting = nullptr;
        }
        for (auto& tex : mTextures) {
            if (tex) glDeleteTextures(1, &tex);
        }
        mTextures.clear();
        mInitialized = false;
    }

private:
    // ── Eye blink simulation ──────────────────
    void UpdateBlink(float dt) {
        mBlinkTimer += dt;
        float eyeVal = 1.0f;
        if (mBlinkTimer > 4.0f) {
            float blinkPhase = mBlinkTimer - 4.0f;
            if (blinkPhase < 0.15f)       eyeVal = 1.f - blinkPhase / 0.15f;
            else if (blinkPhase < 0.30f)  eyeVal = 0.f;
            else if (blinkPhase < 0.45f)  eyeVal = (blinkPhase - 0.30f) / 0.15f;
            else mBlinkTimer = 0.f;
        }
        if (mModel && mParamEyeLOpen) {
            mModel->GetModel()->SetParameterValue(mParamEyeLOpen, eyeVal);
            mModel->GetModel()->SetParameterValue(mParamEyeROpen, eyeVal);
        }
    }

    // ── PNG loader ──
    GLuint LoadTexture(const std::string& assetPath) {
        auto buf = LoadAsset(assetPath);
        if (buf.empty()) {
            LOGE("Texture asset empty: %s", assetPath.c_str());
            return 0;
        }
        GLuint texId = 0;
#ifdef STB_IMAGE_INCLUDED
        int w, h, ch;
        uint8_t* pixels = stbi_load_from_memory(buf.data(), (int)buf.size(), &w, &h, &ch, 4);
        if (!pixels) {
            LOGE("stbi failed: %s", assetPath.c_str());
            return 0;
        }
        glGenTextures(1, &texId);
        glBindTexture(GL_TEXTURE_2D, texId);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        stbi_image_free(pixels);
        LOGI("Texture loaded [%d×%d]: %s", w, h, assetPath.c_str());
#else
        glGenTextures(1, &texId);
        glBindTexture(GL_TEXTURE_2D, texId);
        uint8_t px[4] = {255, 0, 255, 255};
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, px);
        LOGE("stb_image not included, placeholder texture for: %s", assetPath.c_str());
#endif
        return texId;
    }
};

// ─────────────────────────────────────────────
// JNI exports
// ─────────────────────────────────────────────
#define JNI_FN(ret, name) \
    extern "C" JNIEXPORT ret JNICALL \
    Java_com_reisa_game_Live2DRenderer_##name

JNI_FN(jlong, nativeInit)(JNIEnv* env, jobject /*thiz*/, jobject assetMgr) {
    static bool frameworkInited = false;
    if (!frameworkInited) {
        CubismFramework::StartUp(&gAllocator, nullptr);
        CubismFramework::Initialize();
        frameworkInited = true;
        LOGI("CubismFramework initialized");
    }

    gAssetMgr = AAssetManager_fromJava(env, assetMgr);
    if (!gAssetMgr) {
        LOGE("AAssetManager null");
        return 0;
    }

    auto* app = new ReisaApp();
    if (!app->Init()) {
        delete app;
        return 0;
    }
    return reinterpret_cast<jlong>(app);
}

JNI_FN(void, nativeSurfaceCreated)(JNIEnv*, jobject, jlong ptr) {
    if (!ptr) return;
    LOGI("nativeSurfaceCreated ptr=0x%llx", (unsigned long long)ptr);
}

JNI_FN(void, nativeSurfaceChanged)(JNIEnv*, jobject, jlong ptr, jint w, jint h) {
    if (!ptr) return;
    reinterpret_cast<ReisaApp*>(ptr)->OnSurfaceChanged(w, h);
}

JNI_FN(void, nativeDrawFrame)(JNIEnv*, jobject, jlong ptr) {
    if (!ptr) return;
    reinterpret_cast<ReisaApp*>(ptr)->OnDrawFrame();
}

JNI_FN(jboolean, nativeStartMotion)(JNIEnv* env, jobject, jlong ptr, jstring group, jint index) {
    if (!ptr) return JNI_FALSE;
    const char* g = env->GetStringUTFChars(group, nullptr);
    bool ok = reinterpret_cast<ReisaApp*>(ptr)->PlayMotionByGroup(g, index, 3 /*PRIORITY_FORCE*/);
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
    LOGI("ReisaApp released");
}
