#!/bin/sh
# builds the flac decoder's host test with the mac's own compiler; run from anywhere, then ./tools/flac/build/flac_test some.flac
set -e
here=$(cd "$(dirname "$0")" && pwd)
cpp="$here/../../app/src/main/cpp"
lib="$cpp/third_party/flac"
out="$here/build"
mkdir -p "$out/libflac"
for f in "$lib"/src/libFLAC/*.c; do
    o="$out/libflac/$(basename "$f" .c).o"
    [ -f "$o" ] || cc -std=gnu11 -O2 -w -DHAVE_CONFIG_H -DFLAC__NO_ASM -DFLAC__NO_DLL -I"$lib/include" -I"$lib/src/libFLAC/include" -I"$lib/android" -c "$f" -o "$o"
done
c++ -std=c++17 -O2 -Wall -DFLAC__NO_DLL -I"$cpp/flac" -I"$lib/include" "$here/flac_test.cpp" "$cpp/flac/flac_frames.cpp" "$out"/libflac/*.o -o "$out/flac_test"
echo "built: flac_test (give it .flac files)"
