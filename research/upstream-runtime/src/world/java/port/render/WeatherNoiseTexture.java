package port.render;

import arc.graphics.Texture;

/** Holds stock texture dimensions for the repeating weather and launch surfaces. */
public final class WeatherNoiseTexture extends Texture {
    public final int index;

    private WeatherNoiseTexture(int index, int size) {
        this.index = index;
        width = height = size;
    }

    public static WeatherNoiseTexture load(String name) {
        return switch (name) {
            case "noiseAlpha" -> new WeatherNoiseTexture(0, 128);
            case "fog" -> new WeatherNoiseTexture(1, 256);
            case "clouds" -> new WeatherNoiseTexture(2, 256);
            default -> throw new IllegalArgumentException("Unrecognized stock weather texture " + name);
        };
    }
}
