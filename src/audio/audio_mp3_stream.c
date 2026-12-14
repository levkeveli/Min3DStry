#include "audio/audio_mp3_stream.h"

#include <limits.h>
#include <stdlib.h>

#define MINIMP3_NO_STDIO
#define MINIMP3_NO_SIMD
#define MINIMP3_ONLY_MP3
#define MINIMP3_IMPLEMENTATION
#include "third_party/minimp3/minimp3_ex.h"

typedef struct M3dsMp3Source {
    FILE *file;
    mp3dec_io_t io;
    mp3dec_ex_t decoder;
    uint8_t channels;
} M3dsMp3Source;

static size_t read_bytes(void *output, size_t size, void *raw) {
    return fread(output, 1, size, raw);
}

static int seek_bytes(uint64_t position, void *raw) {
    return position <= LONG_MAX ? fseek(raw, (long)position, SEEK_SET) : -1;
}

static bool read_frames(void *raw, int16_t *output, uint32_t capacity, uint32_t *frames) {
    M3dsMp3Source *src = raw;
    size_t samples = mp3dec_ex_read(&src->decoder, output, (size_t)capacity * src->channels);
    *frames = (uint32_t)(samples / src->channels);
    return src->decoder.last_error == 0 && !ferror(src->file) && samples % src->channels == 0;
}

static bool rewind_frames(void *raw) {
    M3dsMp3Source *src = raw;
    return mp3dec_ex_seek(&src->decoder, 0) == 0;
}

static void close_source(void *raw) {
    M3dsMp3Source *src = raw;
    mp3dec_ex_close(&src->decoder);
    fclose(src->file);
    free(src);
}

bool m3ds_audio_mp3_open(const char *path, M3dsAudioStreamFormat *out_format, M3dsAudioStreamSource *out_source) {
    if (!path || !out_format || !out_source) return false;
    FILE *file = fopen(path, "rb");
    if (!file) return false;

    M3dsMp3Source *src = calloc(1, sizeof(*src));
    if (!src) {
        fclose(file);
        return false;
    }
    src->file = file;
    src->io = (mp3dec_io_t){read_bytes, file, seek_bytes, file};
    int opened = mp3dec_ex_open_cb(&src->decoder, &src->io, MP3D_DO_NOT_SCAN);
    const mp3dec_frame_info_t *info = &src->decoder.info;
    if (opened != 0 || info->layer != 3 || info->hz < 4000 || info->hz > 48000
        || (info->channels != 1 && info->channels != (int)M3DS_AUDIO_STREAM_MAX_CHANNELS)) {
        close_source(src);
        return false;
    }

    src->channels = (uint8_t)info->channels;
    *out_format = (M3dsAudioStreamFormat){(uint32_t)info->hz, src->channels};
    *out_source = (M3dsAudioStreamSource){src, read_frames, rewind_frames, close_source};
    return true;
}
