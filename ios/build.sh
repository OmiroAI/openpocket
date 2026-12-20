#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
root="$PWD"
mkdir -p ios/build
cd ios/build
swiftc ../App/Recording.swift ../Tests/main.swift -o checks
./checks
app=Payload/OpenPocket.app
mkdir -p "$app/Frameworks"
for engine in SpeechEngine SummaryEngine; do
    cmake -S ../Native -B "$engine" -G Ninja -DENGINE="$engine" -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_SYSTEM_NAME=iOS -DCMAKE_OSX_SYSROOT=iphoneos -DCMAKE_OSX_ARCHITECTURES=arm64 \
        -DCMAKE_OSX_DEPLOYMENT_TARGET=17.0 -DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY \
        -DGGML_METAL=ON
    cmake --build "$engine" --target "$engine" --parallel 3
    ditto "$engine/$engine.framework" "$app/Frameworks/$engine.framework"
    otool -L "$app/Frameworks/$engine.framework/$engine"
done
xcrun --sdk iphoneos swiftc -swift-version 5 -O -target arm64-apple-ios17.0 \
    -sdk "$(xcrun --sdk iphoneos --show-sdk-path)" -module-name OpenPocket \
    -import-objc-header ../Native/Engines.h ../App/*.swift -F "$app/Frameworks" \
    -framework SpeechEngine -framework SummaryEngine -Xlinker -rpath \
    -Xlinker @executable_path/Frameworks -o "$app/OpenPocket"
cp "$root/android/app/src/main/assets/licenses/whisper.cpp.txt" \
   "$root/android/gemma/src/main/assets/licenses/"*.txt "$app/"
sips -s format png "$root/android/app/src/main/res/drawable-nodpi/pocket_logo.webp" --out open-pocket-icon.png
sips -z 120 120 open-pocket-icon.png --out "$app/Icon60@2x.png"
sips -z 180 180 open-pocket-icon.png --out "$app/Icon60@3x.png"
if [[ "${GITHUB_REF_TYPE:-}" == tag ]]; then export VERSION="${GITHUB_REF_NAME#v}"; fi
python3 ../package.py
plutil -lint "$app/Info.plist"
unzip -tq open-pocket.ipa
