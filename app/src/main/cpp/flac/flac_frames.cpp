// flac_frames.cpp

#include "flac_frames.h"

#include <FLAC/stream_decoder.h>

#include <cstring>

namespace mochy::flac {

class Decoder {
public:
    FLAC__StreamDecoder *stream = nullptr;
    Info info;
    bool haveInfo = false;
    // the bytes libflac reads from: the header while opening, then one frame per decode
    const uint8_t *input = nullptr;
    size_t inputSize = 0;
    size_t inputPos = 0;
    uint8_t *output = nullptr;
    size_t capacity = 0;
    size_t written = 0;
    bool wrote = false;
    bool broken = false;
};

namespace {

constexpr unsigned MinBits = 4;
constexpr unsigned MaxBits = 32;
constexpr unsigned MaxChannels = 8;

FLAC__StreamDecoderReadStatus onRead(const FLAC__StreamDecoder *, FLAC__byte buffer[], size_t *bytes, void *client) {
    auto *d = static_cast<Decoder *>(client);
    const size_t left = d->inputSize - d->inputPos;
    // the frame is used up; libflac stops here instead of waiting for bytes that belong to the next call
    if (left == 0) {
        *bytes = 0;
        return FLAC__STREAM_DECODER_READ_STATUS_END_OF_STREAM;
    }
    const size_t take = *bytes < left ? *bytes : left;
    memcpy(buffer, d->input + d->inputPos, take);
    d->inputPos += take;
    *bytes = take;
    return FLAC__STREAM_DECODER_READ_STATUS_CONTINUE;
}

FLAC__StreamDecoderWriteStatus onWrite(const FLAC__StreamDecoder *, const FLAC__Frame *frame, const FLAC__int32 *const buffer[], void *client) {
    auto *d = static_cast<Decoder *>(client);
    const FLAC__FrameHeader &header = frame->header;
    // a stream that changes rate, channels or depth part way can't go on through one output untouched
    if (!d->haveInfo || header.channels != d->info.channels || header.bits_per_sample != d->info.bits || header.sample_rate != d->info.sampleRate) {
        d->broken = true;
        return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    }
    const unsigned bytes = containerBytes(header.bits_per_sample);
    const unsigned shift = bytes * 8 - header.bits_per_sample;
    const size_t need = static_cast<size_t>(header.blocksize) * header.channels * bytes;
    if (need > d->capacity) {
        d->broken = true;
        return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    }
    // libflac fills frames that went missing with silence before the real one; when that's more than fits, the newest frame wins
    if (d->written + need > d->capacity) d->written = 0;
    uint8_t *out = d->output + d->written;
    for (unsigned i = 0; i < header.blocksize; i++) {
        for (unsigned c = 0; c < header.channels; c++) {
            // moved up as an unsigned number so the low bits a shallower file doesn't have stay zero and nothing is scaled
            const uint32_t value = static_cast<uint32_t>(buffer[c][i]) << shift;
            out[0] = static_cast<uint8_t>(value);
            out[1] = static_cast<uint8_t>(value >> 8);
            if (bytes > 2) out[2] = static_cast<uint8_t>(value >> 16);
            if (bytes > 3) out[3] = static_cast<uint8_t>(value >> 24);
            out += bytes;
        }
    }
    d->written += need;
    d->wrote = true;
    return FLAC__STREAM_DECODER_WRITE_STATUS_CONTINUE;
}

void onMetadata(const FLAC__StreamDecoder *, const FLAC__StreamMetadata *metadata, void *client) {
    if (metadata->type != FLAC__METADATA_TYPE_STREAMINFO) return;
    auto *d = static_cast<Decoder *>(client);
    const FLAC__StreamMetadata_StreamInfo &info = metadata->data.stream_info;
    d->info.sampleRate = info.sample_rate;
    d->info.channels = info.channels;
    d->info.bits = info.bits_per_sample;
    d->info.maxBlock = info.max_blocksize;
    d->info.maxFrame = info.max_framesize;
    d->haveInfo = true;
}

// a lost sync or a bad crc only drops that frame, libflac carries on with the next one
void onError(const FLAC__StreamDecoder *, FLAC__StreamDecoderErrorStatus, void *) {}

void clearIo(Decoder *d) {
    d->input = nullptr;
    d->inputSize = 0;
    d->inputPos = 0;
    d->output = nullptr;
    d->capacity = 0;
}

}  // namespace

Decoder *open(const uint8_t *header, size_t size, Info *info) {
    auto *d = new Decoder();
    d->stream = FLAC__stream_decoder_new();
    if (d->stream == nullptr) {
        delete d;
        return nullptr;
    }
    FLAC__stream_decoder_set_md5_checking(d->stream, false);
    if (FLAC__stream_decoder_init_stream(d->stream, onRead, nullptr, nullptr, nullptr, nullptr, onWrite, onMetadata, onError, d) !=
        FLAC__STREAM_DECODER_INIT_STATUS_OK) {
        close(d);
        return nullptr;
    }
    d->input = header;
    d->inputSize = size;
    const bool read = FLAC__stream_decoder_process_until_end_of_metadata(d->stream);
    clearIo(d);
    // whatever the header's last block said, the decoder now waits for the first frame
    FLAC__stream_decoder_flush(d->stream);
    const Info &found = d->info;
    if (!read || !d->haveInfo || found.sampleRate == 0 || found.channels == 0 || found.channels > MaxChannels || found.bits < MinBits ||
        found.bits > MaxBits) {
        close(d);
        return nullptr;
    }
    *info = found;
    return d;
}

long decode(Decoder *d, const uint8_t *input, size_t size, uint8_t *output, size_t capacity) {
    if (size == 0) return 0;
    d->input = input;
    d->inputSize = size;
    d->inputPos = 0;
    d->output = output;
    d->capacity = capacity;
    d->written = 0;
    d->wrote = false;
    d->broken = false;
    const bool ok = FLAC__stream_decoder_process_single(d->stream);
    const FLAC__StreamDecoderState state = FLAC__stream_decoder_get_state(d->stream);
    clearIo(d);
    // a frame cut short or an abort leaves libflac stuck, so it starts clean at the next frame
    if (!ok || d->broken || state == FLAC__STREAM_DECODER_END_OF_STREAM || state == FLAC__STREAM_DECODER_ABORTED) {
        FLAC__stream_decoder_flush(d->stream);
    }
    if (!ok || d->broken) return -1;
    return d->wrote ? static_cast<long>(d->written) : 0;
}

void flush(Decoder *d) { FLAC__stream_decoder_flush(d->stream); }

void close(Decoder *d) {
    if (d == nullptr) return;
    if (d->stream != nullptr) {
        FLAC__stream_decoder_finish(d->stream);
        FLAC__stream_decoder_delete(d->stream);
    }
    delete d;
}

}  // namespace mochy::flac
