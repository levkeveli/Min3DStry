#include "m3ds_canvas_jpeg.h"
#include <string.h>

#define STB_IMAGE_STATIC
#define STB_IMAGE_IMPLEMENTATION
#define STBI_ONLY_JPEG
#define STBI_NO_STDIO
#define STBI_NO_SIMD
#include "stb_image.h"

/* Keep the JPEG decode, temporary RGBA raster and Java copy within the app heap. */
#define CANVAS_JPEG_MAX_PIXELS (1024 * 1024)

int32_t m3ds_canvas_jpeg_dimensions(const uint8_t *bytes, int32_t length, int32_t *dimensions) {
    int x, y, channels;
    if (length <= 0 || !stbi_info_from_memory(bytes, length, &x, &y, &channels)
        || x <= 0 || y <= 0 || x > CANVAS_JPEG_MAX_PIXELS / y) return 0;
    dimensions[0] = x;
    dimensions[1] = y;
    return 1;
}

int32_t m3ds_canvas_jpeg_decode(const uint8_t *bytes, int32_t length, uint8_t *rgba, int32_t width, int32_t height) {
    int32_t dimensions[2];
    if (!m3ds_canvas_jpeg_dimensions(bytes, length, dimensions)
        || dimensions[0] != width || dimensions[1] != height) return 0;
    int x, y, channels;
    uint8_t *decoded = stbi_load_from_memory(bytes, length, &x, &y, &channels, STBI_rgb_alpha);
    if (decoded == NULL) return 0;
    int32_t matches = x == width && y == height;
    if (matches) memcpy(rgba, decoded, (size_t)x * y * STBI_rgb_alpha);
    stbi_image_free(decoded);
    return matches;
}
