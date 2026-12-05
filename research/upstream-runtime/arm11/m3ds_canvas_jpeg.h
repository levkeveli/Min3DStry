#pragma once

#include <stdint.h>

int32_t m3ds_canvas_jpeg_dimensions(const uint8_t *bytes, int32_t length, int32_t *dimensions);
int32_t m3ds_canvas_jpeg_decode(const uint8_t *bytes, int32_t length, uint8_t *rgba, int32_t width, int32_t height);
