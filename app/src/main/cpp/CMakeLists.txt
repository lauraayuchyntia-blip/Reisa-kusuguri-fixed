cmake_minimum_required(VERSION 3.18.1)
project(live2d_jni)

set(CMAKE_CXX_STANDARD 17)

# ── Live2D SDK paths (bundled in jniLibs/arm64-v8a/) ──
set(L2D_CORE_DIR      ${CMAKE_SOURCE_DIR}/CubismSdkForNative/Core)
set(L2D_FRAMEWORK_DIR ${CMAKE_SOURCE_DIR}/CubismSdkForNative/Framework/src)

# ── Cubism Core (prebuilt .a) ──
add_library(CubismCore STATIC IMPORTED)
set_target_properties(CubismCore PROPERTIES
    IMPORTED_LOCATION ${L2D_CORE_DIR}/lib/android/arm64-v8a/libLive2DCubismCore.a
)

# ── Cubism Framework source ──
file(GLOB_RECURSE FRAMEWORK_SRC
    ${L2D_FRAMEWORK_DIR}/*.cpp
)

# Hapus renderer non-OpenGL (DirectX, Metal, Vulkan) agar tidak ikut ter-compile di Android
list(FILTER FRAMEWORK_SRC EXCLUDE REGEX ".*/Rendering/(D3D9|D3D11|Metal|Vulkan)/.*")

# ── Our JNI library ──
add_library(live2d_jni SHARED
    live2d_jni.cpp
    ${FRAMEWORK_SRC}
)

target_include_directories(live2d_jni PRIVATE
    ${L2D_CORE_DIR}/include
    ${L2D_FRAMEWORK_DIR}
    ${L2D_FRAMEWORK_DIR}/Rendering/OpenGL
)

# Android / OpenGL / log
find_library(log-lib     log)
find_library(gl-lib      GLESv2)
find_library(egl-lib     EGL)
find_library(android-lib android)

target_link_libraries(live2d_jni
    CubismCore
    ${log-lib}
    ${gl-lib}
    ${egl-lib}
    ${android-lib}
)

# Cubism Framework build flags
target_compile_definitions(live2d_jni PRIVATE
    CSM_TARGET_ANDROID_ES2
    COCOS2DX_BUILD_ES2
)

target_compile_options(live2d_jni PRIVATE
    -std=c++17
    -O2
    -fvisibility=hidden
    -Wno-deprecated-declarations
)
