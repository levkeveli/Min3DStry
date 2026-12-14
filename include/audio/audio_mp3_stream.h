#pragma once

#include "audio/audio_stream.h"

/* Opens an MP3 file. The returned stream takes ownership of the decoder and file. */
bool m3ds_audio_mp3_open(
    const char *path,
    M3dsAudioStreamFormat *out_format,
    M3dsAudioStreamSource *out_source);
