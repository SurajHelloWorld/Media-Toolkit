#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
abi=${1:-arm64-v8a}
case "$abi" in
 arm64-v8a) triple=aarch64-linux-android; arch=aarch64;;
 x86_64) triple=x86_64-linux-android; arch=x86_64;;
 *) exit 2;;
esac
dest="$root/app/src/main/jniLibs/$abi"
work=${WORK:-"$root/build/native"}
mkdir -p "$work/$abi" "$dest"
cd "$work"
fetch(){
 local name=${1##*/}
 test -f "$name" || cp "$root/native/archives/$name" . 2>/dev/null || true
 test -f "$name" || curl -fLsS "$1" -o "$name"
 echo "$2  $name" | sha256sum -c -
 tar xf "$name" -C "$abi"
}
fetch https://downloads.xiph.org/releases/ogg/libogg-1.3.6.tar.xz 5c8253428e181840cd20d41f3ca16557a9cc04bad4a3d04cce84808677fa1061
fetch https://downloads.xiph.org/releases/vorbis/libvorbis-1.3.7.tar.xz b33cc4934322bcbf6efcbacf49e3ca01aadbea4114ec9589d1b1e9d20f72954b
fetch https://ffmpeg.org/releases/ffmpeg-9.1.tar.xz 1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433
fetch https://www.libraw.org/data/LibRaw-0.21.4.tar.gz 6be43f19397e43214ff56aab056bf3ff4925ca14012ce5a1538a172406a09e63
cd "$abi"
export PATH="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH"
export CC=${triple}29-clang CXX=${triple}29-clang++ AR=llvm-ar RANLIB=llvm-ranlib STRIP=llvm-strip
prefix="$PWD/local"
export PKG_CONFIG_LIBDIR="$prefix/lib/pkgconfig" CFLAGS="-Os -fPIC" CXXFLAGS="-Os -fPIC -static-libstdc++" LDFLAGS="-Wl,-z,max-page-size=16384"
for dir in libogg-1.3.6 libvorbis-1.3.7; do
 (cd "$dir"; ./configure --host="$triple" --prefix="$prefix" --disable-shared --enable-static --disable-oggtest --with-ogg="$prefix"; make -j3 install)
done
cd ffmpeg-9.1
./configure --target-os=android --arch="$arch" --enable-cross-compile --cc="$CC" --cxx="$CXX" --ar=llvm-ar --nm=llvm-nm --strip=llvm-strip --ranlib=llvm-ranlib --enable-pic --enable-small --disable-x86asm --disable-debug --disable-doc --disable-network --disable-autodetect --disable-everything --disable-ffplay --enable-ffmpeg --enable-ffprobe --enable-zlib --enable-libvorbis --pkg-config=pkg-config --pkg-config-flags=--static --extra-cflags="-I$prefix/include" --extra-ldflags="-L$prefix/lib -Wl,-z,max-page-size=16384" \
 --enable-protocol=file --enable-demuxer=wav,w64,ogg,flac,mov,matroska,avi,aiff,mp3,aac,image2,image_j2k_pipe,image_jpeg_pipe,image_png_pipe,image_tiff_pipe,image_webp_pipe \
 --enable-muxer=wav,w64,ogg,mp4,ipod,flac,image2,null --enable-parser=flac,vorbis,aac,h264,hevc,mpegaudio,mjpeg,png,opus \
 --enable-decoder=pcm_u8,pcm_s8,pcm_s16le,pcm_s24le,pcm_s32le,pcm_f32le,pcm_f64le,pcm_s16be,pcm_s24be,pcm_s32be,vorbis,opus,flac,alac,aac,mp3float,png,mjpeg,jpeg2000,tiff,webp \
 --enable-encoder=pcm_u8,pcm_s16le,pcm_s24le,pcm_s32le,pcm_f32le,pcm_f64le,libvorbis,aac,flac,png,mjpeg,jpeg2000,tiff,wrapped_avframe \
 --enable-filter=aresample,aformat,format,scale,trim,atrim,transpose,vflip,hflip,crop --enable-bsf=aac_adtstoasc
make -j3 ffmpeg ffprobe
for exe in ffmpeg ffprobe;do cp "$exe" "$dest/lib$exe.so";done
source "$root/native/raw.sh"
