// flac_frames.h

#pragma once

#include <cstddef>
#include <cstdint>

// mochy's own flac decoder: one frame in, integer pcm out at the file's own depth, lined up at the top of a 16, 24 or 32-bit container
namespace mochy::flac {

struct Info {
    unsigned sampleRate = 0;
    unsigned channels = 0;
    unsigned bits = 0;
    unsigned maxBlock = 0;
    unsigned maxFrame = 0;
};

// bytes per sample in the container a depth goes out in: 4 to 16 bits in 16, up to 24 in 24, the rest in 32
inline unsigned containerBytes(unsigned bits) { return bits <= 16 ? 2 : bits <= 24 ? 3 : 4; }

class Decoder;

// reads "fLaC" and the metadata blocks after it; null when it isn't a stream this decoder plays
Decoder *open(const uint8_t *header, size_t size, Info *info);

// decodes the one frame in input into output: the bytes written, 0 when no frame came out, below 0 when the frame broke
long decode(Decoder *decoder, const uint8_t *input, size_t size, uint8_t *output, size_t capacity);

// drops anything half read, for a seek
void flush(Decoder *decoder);

void close(Decoder *decoder);

}  // namespace mochy::flac
