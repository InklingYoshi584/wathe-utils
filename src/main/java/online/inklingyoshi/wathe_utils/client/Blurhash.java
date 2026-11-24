package online.inklingyoshi.wathe_utils.client;

import java.util.Arrays;

/**
 * Dependency-free BlurHash encoder and decoder following the original
 * <a href="https://github.com/woltapp/blurhash">woltapp/blurhash</a> algorithm.
 *
 * <p>A blurhash is a short ASCII string that stores a low-frequency approximation of an image.
 * It begins with a one-character component-count flag ({@code (x - 1) + (y - 1) * 9}), one
 * character holding the quantized magnitude of the AC components, four characters holding the
 * DC term (the average colour as a 24-bit sRGB integer), and two characters per remaining
 * (AC) component. Each value is written in base 83 using the alphabet in {@link #BASE83}.
 *
 * <p>Encoding works in linear sRGB: each channel is converted to linear light, then projected
 * onto the cosine basis
 * {@code cos(pi * cx * x / width) * cos(pi * cy * y / height)}. The DC coefficient
 * (cx = cy = 0) is the average colour and is stored directly; the remaining coefficients
 * carry detail and are normalized by the largest AC magnitude, then nonlinearly quantized to
 * 19 levels per channel. Decoding sums {@code coefficient * basis} per pixel and converts
 * back to sRGB. Alpha is ignored when encoding and is always {@code 0xFF} when decoding.
 *
 * <p>This class is stateless and safe for concurrent use.
 */
public final class Blurhash {
    /** Base-83 alphabet mandated by the blurhash format. */
    private static final String BASE83 =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#$%*+,-.:;=?@[]^_{|}~";

    /** Reverse lookup from ASCII character to base-83 digit, -1 for invalid characters. */
    private static final int[] BASE83_INDEX = new int[128];

    /** Powers of 83 used by the fixed-width base-83 encoder, index 0 == 83^0. */
    private static final int[] POW83 = {1, 83, 83 * 83, 83 * 83 * 83};

    /** Maximum number of components per axis supported by the format. */
    private static final int MAX_COMPONENTS = 9;

    static {
        Arrays.fill(BASE83_INDEX, -1);
        for (int i = 0; i < BASE83.length(); i++) {
            BASE83_INDEX[BASE83.charAt(i)] = i;
        }
    }

    private Blurhash() {
    }

    /**
     * Encodes ARGB pixels as a blurhash string.
     *
     * @param argb        pixel data, row-major, alpha ignored
     * @param width       image width in pixels, at least 1
     * @param height      image height in pixels, at least 1
     * @param componentsX horizontal component count, 1 through 9
     * @param componentsY vertical component count, 1 through 9
     * @return the blurhash string
     * @throws IllegalArgumentException if the dimensions, component counts, or pixel array length are invalid
     */
    public static String encode(int[] argb, int width, int height, int componentsX, int componentsY) {
        if (argb == null) {
            throw new IllegalArgumentException("pixel array must not be null");
        }
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("width and height must be at least 1");
        }
        if (componentsX < 1 || componentsX > MAX_COMPONENTS) {
            throw new IllegalArgumentException("componentsX must be between 1 and " + MAX_COMPONENTS);
        }
        if (componentsY < 1 || componentsY > MAX_COMPONENTS) {
            throw new IllegalArgumentException("componentsY must be between 1 and " + MAX_COMPONENTS);
        }
        if (argb.length != width * height) {
            throw new IllegalArgumentException("pixel array length must equal width * height");
        }

        // Precompute the cosine tables once; the naive form evaluates them w*h*cx*cy times.
        double[] cosX = new double[componentsX * width];
        for (int cx = 0; cx < componentsX; cx++) {
            for (int x = 0; x < width; x++) {
                cosX[cx * width + x] = Math.cos(Math.PI * cx * x / width);
            }
        }
        double[] cosY = new double[componentsY * height];
        for (int cy = 0; cy < componentsY; cy++) {
            for (int y = 0; y < height; y++) {
                cosY[cy * height + y] = Math.cos(Math.PI * cy * y / height);
            }
        }

        int componentCount = componentsX * componentsY;
        double[] factors = new double[componentCount * 3];
        double scale = 1.0 / ((double) width * height);
        for (int cy = 0; cy < componentsY; cy++) {
            for (int cx = 0; cx < componentsX; cx++) {
                double r = 0.0;
                double g = 0.0;
                double b = 0.0;
                for (int y = 0; y < height; y++) {
                    double basisY = cosY[cy * height + y];
                    int row = y * width;
                    for (int x = 0; x < width; x++) {
                        double basis = cosX[cx * width + x] * basisY;
                        int pixel = argb[row + x];
                        r += basis * srgbToLinear((pixel >> 16) & 0xFF);
                        g += basis * srgbToLinear((pixel >> 8) & 0xFF);
                        b += basis * srgbToLinear(pixel & 0xFF);
                    }
                }
                double normalisation = (cx == 0 && cy == 0) ? 1.0 : 2.0;
                int index = (cx + cy * componentsX) * 3;
                factors[index] = r * normalisation * scale;
                factors[index + 1] = g * normalisation * scale;
                factors[index + 2] = b * normalisation * scale;
            }
        }

        StringBuilder hash = new StringBuilder(4 + 2 * componentCount);
        appendBase83(hash, (componentsX - 1) + (componentsY - 1) * 9, 1);

        double maximumValue;
        if (componentCount == 1) {
            // No AC data; the magnitude slot is fixed at zero.
            maximumValue = 1.0;
            appendBase83(hash, 0, 1);
        } else {
            double actualMaximum = 0.0;
            for (int i = 3; i < factors.length; i++) {
                actualMaximum = Math.max(actualMaximum, Math.abs(factors[i]));
            }
            int quantisedMaximum = (int) Math.max(0.0, Math.min(82.0, Math.floor(actualMaximum * 166.0 - 0.5)));
            // Quantization and dequantization both use the recovered maximum, matching the reference.
            maximumValue = (quantisedMaximum + 1) / 166.0;
            appendBase83(hash, quantisedMaximum, 1);
        }

        int dc = (linearToSrgb(factors[0]) << 16)
                | (linearToSrgb(factors[1]) << 8)
                | linearToSrgb(factors[2]);
        appendBase83(hash, dc, 4);

        for (int i = 1; i < componentCount; i++) {
            int index = i * 3;
            int value = quantiseAc(factors[index], maximumValue) * 19 * 19
                    + quantiseAc(factors[index + 1], maximumValue) * 19
                    + quantiseAc(factors[index + 2], maximumValue);
            appendBase83(hash, value, 2);
        }
        return hash.toString();
    }

    /**
     * Decodes a blurhash string to ARGB pixels.
     *
     * @param blurhash the hash to decode
     * @param width    output width in pixels, at least 1
     * @param height   output height in pixels, at least 1
     * @return row-major pixels with alpha {@code 0xFF}
     * @throws IllegalArgumentException if the string is malformed or the output size is invalid
     */
    public static int[] decode(String blurhash, int width, int height) {
        if (blurhash == null) {
            throw new IllegalArgumentException("blurhash must not be null");
        }
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("width and height must be at least 1");
        }
        if (blurhash.length() < 6) {
            throw new IllegalArgumentException("blurhash must be at least 6 characters");
        }

        int sizeFlag = decode83(blurhash, 0, 1);
        int componentsY = sizeFlag / 9 + 1;
        int componentsX = sizeFlag % 9 + 1;
        if (componentsX > MAX_COMPONENTS || componentsY > MAX_COMPONENTS) {
            throw new IllegalArgumentException("blurhash component counts exceed " + MAX_COMPONENTS + "x" + MAX_COMPONENTS);
        }
        int expectedLength = 4 + 2 * componentsX * componentsY;
        if (blurhash.length() != expectedLength) {
            throw new IllegalArgumentException(
                    "blurhash length is " + blurhash.length() + " but should be " + expectedLength);
        }

        int quantisedMaximum = decode83(blurhash, 1, 2);
        double maximumValue = (quantisedMaximum + 1) / 166.0;

        int componentCount = componentsX * componentsY;
        double[] colors = new double[componentCount * 3];
        int dc = decode83(blurhash, 2, 6);
        colors[0] = srgbToLinear(dc >> 16);
        colors[1] = srgbToLinear((dc >> 8) & 0xFF);
        colors[2] = srgbToLinear(dc & 0xFF);
        for (int i = 1; i < componentCount; i++) {
            int value = decode83(blurhash, 4 + i * 2, 6 + i * 2);
            if (value >= 19 * 19 * 19) {
                throw new IllegalArgumentException("blurhash AC component out of range");
            }
            int quantR = value / (19 * 19);
            int quantG = (value / 19) % 19;
            int quantB = value % 19;
            int index = i * 3;
            colors[index] = signPow((quantR - 9) / 9.0, 2.0) * maximumValue;
            colors[index + 1] = signPow((quantG - 9) / 9.0, 2.0) * maximumValue;
            colors[index + 2] = signPow((quantB - 9) / 9.0, 2.0) * maximumValue;
        }

        double[] cosX = new double[width * componentsX];
        for (int x = 0; x < width; x++) {
            for (int cx = 0; cx < componentsX; cx++) {
                cosX[x * componentsX + cx] = Math.cos(Math.PI * cx * x / width);
            }
        }
        double[] cosY = new double[height * componentsY];
        for (int y = 0; y < height; y++) {
            for (int cy = 0; cy < componentsY; cy++) {
                cosY[y * componentsY + cy] = Math.cos(Math.PI * cy * y / height);
            }
        }

        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                double r = 0.0;
                double g = 0.0;
                double b = 0.0;
                for (int cy = 0; cy < componentsY; cy++) {
                    double basisY = cosY[y * componentsY + cy];
                    int colorBase = cy * componentsX * 3;
                    for (int cx = 0; cx < componentsX; cx++) {
                        double basis = cosX[x * componentsX + cx] * basisY;
                        int index = colorBase + cx * 3;
                        r += colors[index] * basis;
                        g += colors[index + 1] * basis;
                        b += colors[index + 2] * basis;
                    }
                }
                pixels[row + x] = 0xFF000000
                        | (linearToSrgb(r) << 16)
                        | (linearToSrgb(g) << 8)
                        | linearToSrgb(b);
            }
        }
        return pixels;
    }

    private static int quantiseAc(double value, double maximumValue) {
        double scaled = signPow(value / maximumValue, 0.5) * 9.0 + 9.5;
        return (int) Math.max(0.0, Math.min(18.0, Math.floor(scaled)));
    }

    private static void appendBase83(StringBuilder out, int value, int length) {
        for (int i = length - 1; i >= 0; i--) {
            out.append(BASE83.charAt((value / POW83[i]) % 83));
        }
    }

    private static int decode83(String hash, int start, int end) {
        int value = 0;
        for (int i = start; i < end; i++) {
            char c = hash.charAt(i);
            int digit = c < BASE83_INDEX.length ? BASE83_INDEX[c] : -1;
            if (digit < 0) {
                throw new IllegalArgumentException("invalid base83 character '" + c + "' at index " + i);
            }
            value = value * 83 + digit;
        }
        return value;
    }

    /** sRGB 8-bit channel to linear light. */
    private static double srgbToLinear(int value) {
        double v = value / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    /** Linear light to a rounded, clamped sRGB 8-bit channel. */
    private static int linearToSrgb(double value) {
        double v = Math.max(0.0, Math.min(1.0, value));
        double s = v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1.0 / 2.4) - 0.055;
        return (int) (s * 255.0 + 0.5);
    }

    /** {@code sign(value) * abs(value)^exponent}, matching the reference's signPow. */
    private static double signPow(double value, double exponent) {
        return Math.copySign(Math.pow(Math.abs(value), exponent), value);
    }
}
