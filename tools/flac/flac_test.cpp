// flac_test.cpp

// checks mochy's frame-by-frame flac decoder against libflac's own whole-file decode, sample by sample, for every file given

#include "flac_frames.h"

#include <FLAC/stream_decoder.h>

#include <cstdio>
#include <cstring>
#include <vector>

namespace {

struct Reference {
    const std::vector<uint8_t> *file = nullptr;
    size_t pos = 0;
    unsigned channels = 0, bits = 0, rate = 0;
    std::vector<std::vector<int32_t>> frames;
    bool md5Checked = false;
};

FLAC__StreamDecoderReadStatus refRead(const FLAC__StreamDecoder *, FLAC__byte buffer[], size_t *bytes, void *client) {
    auto *r = static_cast<Reference *>(client);
    const size_t left = r->file->size() - r->pos;
    if (left == 0) {
        *bytes = 0;
        return FLAC__STREAM_DECODER_READ_STATUS_END_OF_STREAM;
    }
    const size_t take = *bytes < left ? *bytes : left;
    memcpy(buffer, r->file->data() + r->pos, take);
    r->pos += take;
    *bytes = take;
    return FLAC__STREAM_DECODER_READ_STATUS_CONTINUE;
}

FLAC__StreamDecoderTellStatus refTell(const FLAC__StreamDecoder *, FLAC__uint64 *offset, void *client) {
    *offset = static_cast<Reference *>(client)->pos;
    return FLAC__STREAM_DECODER_TELL_STATUS_OK;
}

FLAC__StreamDecoderWriteStatus refWrite(const FLAC__StreamDecoder *, const FLAC__Frame *frame, const FLAC__int32 *const buffer[], void *client) {
    auto *r = static_cast<Reference *>(client);
    std::vector<int32_t> samples;
    for (unsigned i = 0; i < frame->header.blocksize; i++) {
        for (unsigned c = 0; c < frame->header.channels; c++) samples.push_back(buffer[c][i]);
    }
    r->frames.push_back(samples);
    return FLAC__STREAM_DECODER_WRITE_STATUS_CONTINUE;
}

void refMetadata(const FLAC__StreamDecoder *, const FLAC__StreamMetadata *m, void *client) {
    if (m->type != FLAC__METADATA_TYPE_STREAMINFO) return;
    auto *r = static_cast<Reference *>(client);
    r->channels = m->data.stream_info.channels;
    r->bits = m->data.stream_info.bits_per_sample;
    r->rate = m->data.stream_info.sample_rate;
}

void refError(const FLAC__StreamDecoder *, FLAC__StreamDecoderErrorStatus status, void *) {
    fprintf(stderr, "  reference decoder error: %s\n", FLAC__StreamDecoderErrorStatusString[status]);
}

// reads a stored sample back out of mochy's container and undoes the shift, so it can be compared with libflac's own value
int32_t unpack(const uint8_t *p, unsigned bytes, unsigned bits) {
    uint32_t v = p[0] | (uint32_t(p[1]) << 8);
    if (bytes > 2) v |= uint32_t(p[2]) << 16;
    if (bytes > 3) v |= uint32_t(p[3]) << 24;
    const unsigned width = bytes * 8;
    int32_t signedValue = width == 32 ? int32_t(v) : int32_t(v << (32 - width)) >> (32 - width);
    const unsigned shift = width - bits;
    // the low bits below the file's own depth must be exactly zero
    if (shift > 0 && (signedValue & ((1 << shift) - 1)) != 0) return INT32_MIN;
    return signedValue >> shift;
}

bool checkFile(const char *path) {
    FILE *f = fopen(path, "rb");
    if (f == nullptr) {
        printf("FAIL %s: can't open\n", path);
        return false;
    }
    std::vector<uint8_t> file;
    uint8_t chunk[65536];
    size_t n;
    while ((n = fread(chunk, 1, sizeof chunk, f)) > 0) file.insert(file.end(), chunk, chunk + n);
    fclose(f);

    // libflac's own decode of the whole file, with the md5 in streaminfo checked, and where each frame starts and ends
    Reference ref;
    ref.file = &file;
    FLAC__StreamDecoder *whole = FLAC__stream_decoder_new();
    FLAC__stream_decoder_set_md5_checking(whole, true);
    FLAC__stream_decoder_init_stream(whole, refRead, nullptr, refTell, nullptr, nullptr, refWrite, refMetadata, refError, &ref);
    FLAC__stream_decoder_process_until_end_of_metadata(whole);
    FLAC__uint64 headerEnd = 0;
    FLAC__stream_decoder_get_decode_position(whole, &headerEnd);
    std::vector<FLAC__uint64> bounds{headerEnd};
    while (true) {
        const size_t before = ref.frames.size();
        if (!FLAC__stream_decoder_process_single(whole)) break;
        if (FLAC__stream_decoder_get_state(whole) == FLAC__STREAM_DECODER_END_OF_STREAM) break;
        if (ref.frames.size() == before) continue;
        FLAC__uint64 end = 0;
        FLAC__stream_decoder_get_decode_position(whole, &end);
        bounds.push_back(end);
    }
    const bool md5 = FLAC__stream_decoder_finish(whole);
    FLAC__stream_decoder_delete(whole);
    if (ref.frames.size() + 1 != bounds.size()) {
        printf("FAIL %s: reference found %zu frames but %zu boundaries\n", path, ref.frames.size(), bounds.size() - 1);
        return false;
    }

    // both header shapes media3 hands over: the full header, and "fLaC" with streaminfo marked as the last block
    std::vector<uint8_t> full(file.begin(), file.begin() + headerEnd);
    std::vector<uint8_t> shortHeader(file.begin(), file.begin() + 42);
    shortHeader[4] |= 0x80;
    bool good = true;
    for (int variant = 0; variant < 2 && good; variant++) {
        const std::vector<uint8_t> &header = variant == 0 ? full : shortHeader;
        mochy::flac::Info info;
        mochy::flac::Decoder *d = mochy::flac::open(header.data(), header.size(), &info);
        if (d == nullptr || info.bits != ref.bits || info.channels != ref.channels || info.sampleRate != ref.rate) {
            printf("FAIL %s: header variant %d didn't open the same stream\n", path, variant);
            return false;
        }
        const unsigned bytes = mochy::flac::containerBytes(info.bits);
        std::vector<uint8_t> out(size_t(info.maxBlock ? info.maxBlock : 65535) * info.channels * bytes);
        const size_t seekFrom = ref.frames.size() / 2;
        const size_t seekTo = ref.frames.size() * 3 / 4;
        size_t compared = 0;
        for (size_t i = 0; i < ref.frames.size(); i++) {
            // halfway, jump ahead the way a seek does: flush, then carry on from a later frame
            if (i == seekFrom && seekTo > seekFrom + 1) {
                mochy::flac::flush(d);
                i = seekTo;
            }
            const long written = mochy::flac::decode(d, file.data() + bounds[i], bounds[i + 1] - bounds[i], out.data(), out.size());
            const std::vector<int32_t> &expected = ref.frames[i];
            if (written != long(expected.size() * bytes)) {
                printf("FAIL %s: frame %zu gave %ld bytes, expected %zu\n", path, i, written, expected.size() * bytes);
                good = false;
                break;
            }
            for (size_t s = 0; s < expected.size(); s++) {
                if (unpack(out.data() + s * bytes, bytes, info.bits) != expected[s]) {
                    printf("FAIL %s: frame %zu sample %zu differs\n", path, i, s);
                    good = false;
                    break;
                }
            }
            if (!good) break;
            compared += expected.size();
        }
        mochy::flac::close(d);
        if (good) {
            printf("ok   %s: %u-bit %u Hz %u ch, %zu frames, %zu samples exact (header %s)%s\n", path, info.bits, info.sampleRate, info.channels,
                   ref.frames.size(), compared, variant == 0 ? "full" : "streaminfo only", md5 ? ", md5 matches" : ", MD5 MISMATCH");
            if (!md5) good = false;
        }
    }
    return good;
}

}  // namespace

int main(int argc, char **argv) {
    if (argc < 2) {
        printf("usage: flac_test file.flac...\n");
        return 2;
    }
    bool all = true;
    for (int i = 1; i < argc; i++) all = checkFile(argv[i]) && all;
    return all ? 0 : 1;
}
