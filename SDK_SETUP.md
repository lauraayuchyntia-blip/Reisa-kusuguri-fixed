# Live2D SDK Setup

Before building, place the Cubism SDK for Native inside:

```
app/src/main/cpp/CubismSdkForNative/
├── Core/
│   ├── include/        ← CubismFramework.hpp and all headers
│   └── lib/
│       └── android/
│           └── arm64-v8a/
│               └── libLive2DCubismCore.a   ← prebuilt static lib
└── Framework/
    └── src/            ← all .cpp and .hpp framework source files
        ├── CubismFramework.cpp
        ├── Model/
        ├── Motion/
        ├── Rendering/
        │   └── OpenGL/   ← CubismRenderer_OpenGLES2.cpp etc.
        └── ...
```

## Download SDK

1. Register at https://www.live2d.com/en/sdk/download/native/
2. Download **CubismSdkForNative-5-r.5.zip** (or latest 5.x)
3. Extract only `Core/` and `Framework/` into `app/src/main/cpp/CubismSdkForNative/`

## Push to repo (SDK is > 25MB, use git LFS or split method)

```bash
# From repo root:
cd app/src/main/cpp
git lfs track "CubismSdkForNative/Core/lib/**/*.a"
git add .gitattributes
git add CubismSdkForNative/
git commit -m "Add Live2D Cubism SDK"
git push
```

Or push with force (to override .gitignore for the .a file):
```bash
git add -f app/src/main/cpp/CubismSdkForNative/Core/lib/android/arm64-v8a/libLive2DCubismCore.a
```

## GitHub Actions

The workflow (`build_apk.yml`) automatically:
- Downloads `stb_image.h` (PNG loader, public domain)
- Builds the APK with NDK arm64-v8a + OpenGL ES 2.0
- Uploads `app-debug.apk` as a workflow artifact
