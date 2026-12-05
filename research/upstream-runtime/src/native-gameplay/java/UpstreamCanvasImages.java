import java.io.IOException;
import javax.imageio.ImageIO;

import arc.files.Fi;
import arc.graphics.Pixmap;
import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.PlatformMarker;
import org.teavm.interop.c.Include;

/** Supplies the JPEG decoding normally provided by Arc's JNI image backend. */
final class UpstreamCanvasImages {
    private static final int maxJpegBytes = 4 * 1024 * 1024;

    private UpstreamCanvasImages() {}

    static Pixmap read(Fi file) throws IOException {
        if (file.extEquals("png")) return new Pixmap(file);
        long length = file.length();
        if (length <= 0 || length > maxJpegBytes) throw new IOException("JPEG exceeds the handheld image budget");
        if (!isTeaVmC()) return readJvmJpeg(file);

        byte[] jpeg = file.readBytes();
        if (jpeg.length > maxJpegBytes) throw new IOException("JPEG exceeds the handheld image budget");
        int[] size = new int[2];
        if (NativeJpeg.dimensions(Address.ofData(jpeg), jpeg.length, Address.ofData(size)) == 0) {
            throw new IOException("Unreadable or oversized JPEG");
        }
        byte[] rgba = new byte[size[0] * size[1] * 4];
        if (NativeJpeg.decode(Address.ofData(jpeg), jpeg.length, Address.ofData(rgba), size[0], size[1]) == 0) {
            throw new IOException("Could not decode JPEG");
        }
        var pixmap = new Pixmap(size[0], size[1]);
        pixmap.pixels.put(rgba).rewind();
        return pixmap;
    }

    private static Pixmap readJvmJpeg(Fi file) throws IOException {
        var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
        try (var input = ImageIO.createImageInputStream(file.file())) {
            if (input == null) throw new IOException("Could not open JPEG");
            reader.setInput(input);
            int width = reader.getWidth(0), height = reader.getHeight(0);
            if (width <= 0 || height <= 0 || width > (1024 * 1024) / height) {
                throw new IOException("Oversized JPEG");
            }
            var image = reader.read(0);
            var pixmap = new Pixmap(width, height);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) pixmap.setRaw(x, y, (image.getRGB(x, y) << 8) | 255);
            }
            return pixmap;
        } finally {
            reader.dispose();
        }
    }

    @PlatformMarker("c")
    private static boolean isTeaVmC() {
        return false;
    }

    @Include(value = "m3ds_canvas_jpeg.h", isSystem = true)
    private static final class NativeJpeg {
        @Import(name = "m3ds_canvas_jpeg_dimensions")
        static native int dimensions(Address bytes, int length, Address size);

        @Import(name = "m3ds_canvas_jpeg_decode")
        static native int decode(Address bytes, int length, Address rgba, int width, int height);
    }
}
