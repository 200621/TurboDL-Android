#!/bin/bash
# TurboDL native engine — Android arm64-v8a 交叉编译
#
# 目标：产出 libturbodl_engine.so（含 HTTP/1.1/2/3、FTP/SFTP、HLS/DASH、
#       BitTorrent/magnet、Metalink、ED2K-over-HTTP、repair）+ tdl-vnext CLI。
#
# 与上游 native/engine 的关系：直接编译上游源码，不修改协议实现。
# 仅有三处构建期适配（见下方 PATCH 注释），均为 target 平台能力差异，
# 不改变引擎逻辑。
#
# 前置：Ubuntu/Debian 主机、apt deb-src 已启用、NDK r29。
#   sudo apt-get install -y build-essential cmake ninja-build perl tcl pkg-config \
#        bison flex autoconf automake libtool nasm
#   sudo apt-get source curl openssl nghttp2 nghttp3 ngtcp2 libssh2 pugixml \
#        sqlite3 libtorrent-rasterbar boost1.90 ffmpeg
#
# 用法：./build-android-native.sh <源码目录> <NDK> <ABI> <输出目录>
#   ABI: arm64-v8a（当前仅验证此 ABI）

set -euo pipefail

SRC_ROOT=${1:?source dir containing curl-*, openssl-*, nghttp2-*, ... }
NDK=${2:?NDK path}
ABI=${3:-arm64-v8a}
OUT=${4:-$(pwd)/out}

API=24
JOBS=${JOBS:-$(nproc)}
PREFIX=$OUT/prefix/$ABI
BUILD=$OUT/build/$ABI
TC=$NDK/build/cmake/android.toolchain.cmake
TCBIN=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin

mkdir -p "$PREFIX" "$BUILD"

# 源码目录探测：apt-get source 会解出带版本号前缀的目录
find_src() { local p=$1; ls -d "$SRC_ROOT"/$p-*/ 2>/dev/null | head -1 | sed 's:/$::'; }
CURL_SRC=$(find_src curl); OPENSSL_SRC=$(find_src openssl)
NGHTTP2_SRC=$(find_src nghttp2); NGHTTP3_SRC=$(find_src nghttp3)
NGTCP2_SRC=$(find_src ngtcp2); LIBSSH2_SRC=$(find_src libssh2)
PUGIXML_SRC=$(find_src pugixml); SQLITE_SRC=$(find_src sqlite3)
LIBTORRENT_SRC=$(find_src libtorrent-rasterbar); FFMPEG_SRC=$(find_src ffmpeg)
for v in CURL_SRC OPENSSL_SRC NGHTTP2_SRC NGHTTP3_SRC NGTCP2_SRC LIBSSH2_SRC \
         PUGIXML_SRC SQLITE_SRC LIBTORRENT_SRC FFMPEG_SRC; do
  eval "d=\$$v"; [ -n "$d" ] || { echo "missing source: $v"; exit 1; }
done

# Boost 的 Debian 源码包是 libs/*/include/boost 分散布局，需要拼成扁平 boost/
prepare_boost() {
  local tarball dst=$OUT/boost
  tarball=$(ls "$SRC_ROOT"/boost*_*.orig.tar.* 2>/dev/null | head -1)
  [ -n "$tarball" ] || { echo "missing boost source archive"; exit 1; }
  rm -rf "$dst"; mkdir -p "$dst"
  tar xf "$tarball" -C "$dst"
  local root; root=$(ls -d "$dst"/boost_*/ | head -1)
  mkdir -p "$dst/boost"
  find "$root/libs" -maxdepth 4 -type d -path 'libs/*/include/boost' -print0 \
    | while IFS= read -r -d '' d; do cp -a "$d/." "$dst/boost/"; done
  [ -f "$dst/boost/version.hpp" ] || { echo "boost header merge failed"; exit 1; }
  BOOST_ROOT=$dst
}
COMMON=(
  -GNinja -DCMAKE_MAKE_PROGRAM="$(command -v ninja)"
  -DCMAKE_TOOLCHAIN_FILE="$TC" -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API"
  -DANDROID_STL=c++_static -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON
  -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON
  -DCMAKE_INSTALL_PREFIX="$PREFIX" -DCMAKE_PREFIX_PATH="$PREFIX"
  -DCMAKE_FIND_ROOT_PATH="$PREFIX" -DCMAKE_INSTALL_LIBDIR=lib
  -DBUILD_SHARED_LIBS=OFF -DBUILD_TESTING=OFF
)

step() { printf '\n########## %s ##########\n' "$1"; }
build_cmake() { # name source [extra args...]
  local name=$1 src=$2; shift 2
  step "$name"
  cmake -S "$src" -B "$BUILD/$name" "${COMMON[@]}" "$@"
  cmake --build "$BUILD/$name" --target install --parallel "$JOBS"
}

step "0. Boost 头文件"
prepare_boost

# PATCH 1/3：OpenSSL 4.x 的 fips_mode.c 直接调用 glibc 的 secure_getenv，
# Android bionic（API 24）没有该符号。改用 OpenSSL 自己的 ossl_safe_getenv，
# 后者在 crypto/getenv.c 已对非 glibc 平台回退到 getenv。
step "1. OpenSSL（含 bionic secure_getenv 适配）"
if [ ! -f "$PREFIX/lib/libcrypto.a" ]; then
  ( cd "$OPENSSL_SRC"
    cp -n crypto/fips_mode.c crypto/fips_mode.c.orig 2>/dev/null || true
    sed -i 's/\bsecure_getenv(/ossl_safe_getenv(/g' crypto/fips_mode.c
    grep -q 'include "internal/cryptlib.h"' crypto/fips_mode.c || \
      sed -i '0,/^#include/s//#include "internal\/cryptlib.h"\n#include/' crypto/fips_mode.c
    export ANDROID_NDK_ROOT=$NDK PATH="$TCBIN:$PATH"
    ./Configure "android-$([ "$ABI" = arm64-v8a ] && echo arm64 || echo arm)" \
      -D__ANDROID_API__=$API --prefix="$PREFIX" --openssldir="$PREFIX/ssl" \
      no-shared no-tests no-apps no-docs no-engine
    make -j"$JOBS"
    make install_sw )
fi

build_cmake nghttp2  "$NGHTTP2_SRC"  -DENABLE_LIB_ONLY=ON -DBUILD_STATIC_LIBS=ON
build_cmake nghttp3  "$NGHTTP3_SRC"  -DENABLE_LIB_ONLY=ON -DENABLE_SHARED_LIB=OFF -DENABLE_STATIC_LIB=ON
build_cmake ngtcp2   "$NGTCP2_SRC"   -DENABLE_LIB_ONLY=ON -DENABLE_SHARED_LIB=OFF \
  -DENABLE_STATIC_LIB=ON -DENABLE_OPENSSL=ON -DOPENSSL_ROOT_DIR="$PREFIX" -DOPENSSL_USE_STATIC_LIBS=ON
build_cmake libssh2  "$LIBSSH2_SRC"  -DCRYPTO_BACKEND=OpenSSL -DBUILD_EXAMPLES=OFF \
  -DBUILD_STATIC_LIBS=ON -DOPENSSL_ROOT_DIR="$PREFIX" -DOPENSSL_USE_STATIC_LIBS=ON
build_cmake pugixml  "$PUGIXML_SRC"

step "SQLite amalgamation"
if [ ! -f "$SQLITE_SRC/sqlite3.c" ]; then
  ( cd "$SQLITE_SRC"
    CC=$TCBIN/aarch64-linux-android$API-clang ./configure --host=aarch64-linux-android
    # sqlite3.c 由 main.mk 的 target 生成，需要显式包含 main.mk
    make -f Makefile -f main.mk sqlite3.c sqlite3.h )
fi
[ -f "$SQLITE_SRC/sqlite3.c" ] || { echo "sqlite3.c generation failed"; exit 1; }

build_cmake curl "$CURL_SRC" \
  -DBUILD_CURL_EXE=OFF -DBUILD_STATIC_LIBS=ON -DBUILD_EXAMPLES=OFF \
  -DBUILD_LIBCURL_DOCS=OFF -DBUILD_MISC_DOCS=OFF \
  -DCURL_USE_OPENSSL=ON -DOPENSSL_ROOT_DIR="$PREFIX" -DOPENSSL_USE_STATIC_LIBS=ON \
  -DCURL_USE_LIBSSH2=ON -DLIBSSH2_USE_STATIC_LIBS=ON \
  -DNGHTTP2_USE_STATIC_LIBS=ON -DNGHTTP3_USE_STATIC_LIBS=ON -DNGTCP2_USE_STATIC_LIBS=ON \
  -DUSE_NGHTTP2=ON -DUSE_NGTCP2=ON -DUSE_NGHTTP3=ON \
  -DCURL_USE_LIBPSL=OFF -DUSE_LIBIDN2=OFF -DCURL_DISABLE_LDAP=ON -DCURL_DISABLE_LDAPS=ON \
  -DCURL_DISABLE_HTTPSIG=ON -DCURL_BROTLI=OFF -DCURL_ZSTD=OFF -DUSE_LIBUV=OFF

# 校验 curl 五项能力，缺任何一项后续 TD_REQUIRE_FULL_TRANSPORT 都会失败
for f in HTTP2 HTTP3 HTTPS FTP SFTP; do
  grep -q "$f" "$PREFIX/lib/cmake/CURL/CURLConfig.cmake" \
    || { echo "curl missing $f"; exit 1; }
done

# FFmpeg 8.x 已移除 --disable-postproc；不要传 --objcopy（不受支持）
step "FFmpeg（HLS/DASH 分段与 muxing）"
if [ ! -f "$PREFIX/lib/libavformat.a" ]; then
  ( cd "$FFMPEG_SRC"
    ./configure --prefix="$PREFIX" --enable-cross-compile --target-os=android \
      --arch=aarch64 --cpu=armv8-a \
      --cc="$TCBIN/aarch64-linux-android$API-clang" \
      --cxx="$TCBIN/aarch64-linux-android$API-clang++" \
      --ar="$TCBIN/llvm-ar" --ranlib="$TCBIN/llvm-ranlib" --strip="$TCBIN/llvm-strip" \
      --nm="$TCBIN/llvm-nm" --sysroot="$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot" \
      --enable-static --disable-shared --enable-pic --disable-symver \
      --disable-programs --disable-doc --disable-avdevice \
      --disable-swscale --disable-avfilter \
      --disable-encoders --disable-muxers --disable-filters \
      --disable-vulkan --disable-x86asm
    make -j"$JOBS"
    make install )
fi

step "TurboDL engine"
ENGINE=${ENGINE_SRC:?set ENGINE_SRC to the upstream native/engine directory}
# PATCH 2/3：bionic API 24 没有 std::aligned_alloc，Boost.Asio 会误判可用。
# 关掉它让 asio 走 BOOST_ALIGN 路径。
ASIO_FLAGS="-DBOOST_ASIO_DISABLE_STD_ALIGNED_ALLOC=1 -DBOOST_ASIO_HAS_BOOST_ALIGN=1"
# PATCH 3/3：curl 的静态归档不带 ngtcp2 的 crypto 辅助库，FFmpeg 的
# swresample 也不在 TD_* 组件列表里，两者都要显式补到链接行。
EXTRA_LIBS="-L$PREFIX/lib -lngtcp2_crypto_ossl -lswresample"
cmake -S "$ENGINE" -B "$BUILD/engine" "${COMMON[@]}" \
  -DTD_USE_SYSTEM_DEPS=OFF \
  -DTD_CURL_ROOT="$PREFIX" -DTD_CRYPTO_ROOT="$PREFIX" \
  -DTD_REQUIRE_FULL_TRANSPORT=ON \
  -DTD_SQLITE_SOURCE="$SQLITE_SRC" -DTD_PUGIXML_SOURCE="$PUGIXML_SRC" \
  -DTD_FFMPEG_ROOT="$PREFIX" -DTD_ENABLE_MEDIA=ON \
  -DTD_ENABLE_BITTORRENT=ON -DTD_LIBTORRENT_SOURCE="$LIBTORRENT_SRC" \
  -DTD_BOOST_ROOT="$BOOST_ROOT" -DTD_STATIC_BITTORRENT=ON \
  -DTD_BUILD_CLI=ON -DTD_BUILD_JNI=ON \
  -DBUILD_SHARED_LIBS=ON \
  -DCMAKE_CXX_FLAGS="$ASIO_FLAGS" \
  -DCMAKE_EXE_LINKER_FLAGS="$EXTRA_LIBS" \
  -DCMAKE_SHARED_LINKER_FLAGS="$EXTRA_LIBS"
cmake --build "$BUILD/engine" --parallel "$JOBS"

SO=$BUILD/engine/libturbodl_engine.so
step "产物校验"
"$TCBIN/llvm-readelf" -h "$SO" | grep -E 'Class|Machine'
# 期望只有 bionic 系统库，任何外部 .so 都说明静态链接没生效
"$TCBIN/llvm-readelf" -d "$SO" | grep NEEDED
# Android 15 起要求 LOAD 段 16 KiB 对齐
"$TCBIN/llvm-readelf" -l "$SO" | awk '/LOAD/ {print "align="$NF}' | sort -u
# JNI 符号必须导出（-Wl,--gc-sections 会剔除未引用的 JNI 入口）
n=$("$TCBIN/llvm-nm" -D --defined-only "$SO" | grep -c Java_dev_turbodl)
echo "JNI symbols: $n"
[ "$n" -gt 0 ] || { echo "JNI symbols stripped"; exit 1; }

mkdir -p "$OUT/jniLibs/$ABI"
"$TCBIN/llvm-strip" -o "$OUT/jniLibs/$ABI/libturbodl_engine.so" "$SO"
cp "$BUILD/engine/tdl-vnext" "$OUT/" 2>/dev/null || true
ls -l "$OUT/jniLibs/$ABI/libturbodl_engine.so"
echo "done"
