#!/usr/bin/env bash
# 重建内嵌 Tailscale tsnet 桥 AAR（arm64，API 24）。
# 前置：Go 1.27.5、gomobile（golang.org/x/mobile）、JDK 21、NDK 28.2.13676358。
# 环境变量可覆盖：GO_BIN_DIR、GOPATH、ANDROID_NDK_HOME、JAVA_HOME。
set -euo pipefail
cd "$(dirname "$0")"
export PATH="${GO_BIN_DIR:-$HOME/workspace/system/tools/go1.27.5/bin}:${GOPATH:-$HOME/workspace/system/tsnet-proto-cache/gopath}/bin:${JAVA_HOME:-$HOME/android-build/jdk21}/bin:$PATH"
export GOPATH="${GOPATH:-$HOME/workspace/system/tsnet-proto-cache/gopath}"
export GOCACHE="${GOCACHE:-$HOME/workspace/system/tsnet-proto-cache/gocache}"
export JAVA_HOME="${JAVA_HOME:-$HOME/android-build/jdk21}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-build/android-sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$HOME/android-build/android-sdk/ndk/28.2.13676358}"
gomobile bind -target=android/arm64 -androidapi 24 \
  -javapkg=com.jobeen.ime \
  -ldflags="-s -w" -trimpath \
  -o ../../app/libs/tsbridge.aar .
echo "built app/libs/tsbridge.aar"
# gomobile 按 javapkg 生成 -keep com.jobeen.ime.** 会关掉全 app 混淆，收窄到 tsbridge。
python3 - <<'PY'
import zipfile, shutil
src = "../../app/libs/tsbridge.aar"; tmp = src + ".tmp"
keep = "-keep class go.** { *; }\n-keep class com.jobeen.ime.tsbridge.** { *; }\n"
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data = keep.encode() if item.filename == "proguard.txt" else zin.read(item.filename)
        zi = zipfile.ZipInfo(item.filename, date_time=(1980, 1, 1, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        zi.external_attr = item.external_attr
        zout.writestr(zi, data)
shutil.move(tmp, src)
PY
