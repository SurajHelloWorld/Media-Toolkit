cd "$work/$abi/LibRaw-0.21.4"
./configure --host="$triple" --disable-openmp --disable-shared --disable-examples --disable-jpeg --disable-jasper --disable-lcms --enable-zlib
make -j2 lib/libraw.la
"$CXX" -Os -static-libstdc++ -I. "$root/native/raw.cpp" lib/.libs/libraw.a -lz -lm -Wl,-z,max-page-size=16384 -o "$dest/libdevelop.so"
llvm-strip "$dest/libdevelop.so"
