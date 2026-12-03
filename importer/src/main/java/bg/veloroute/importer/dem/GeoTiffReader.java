package bg.veloroute.importer.dem;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Reads single-band Float32 GeoTIFF elevation files such as the Copernicus DEM GLO-30 and
 * FABDEM tiles.
 *
 * <p>Supported: classic (not Big) TIFF, either byte order, tiles or strips, no compression or
 * DEFLATE, predictor 1 (none), 2 (horizontal) or 3 (floating point), and georeferencing through the
 * ModelPixelScale and ModelTiepoint tags. Anything else is rejected with a clear error.
 */
public final class GeoTiffReader {

    // Baseline TIFF tags
    private static final int IMAGE_WIDTH = 256;
    private static final int IMAGE_LENGTH = 257;
    private static final int BITS_PER_SAMPLE = 258;
    private static final int COMPRESSION = 259;
    private static final int STRIP_OFFSETS = 273;
    private static final int SAMPLES_PER_PIXEL = 277;
    private static final int ROWS_PER_STRIP = 278;
    private static final int STRIP_BYTE_COUNTS = 279;
    private static final int PLANAR_CONFIGURATION = 284;
    private static final int PREDICTOR = 317;
    private static final int TILE_WIDTH = 322;
    private static final int TILE_LENGTH = 323;
    private static final int TILE_OFFSETS = 324;
    private static final int TILE_BYTE_COUNTS = 325;
    private static final int SAMPLE_FORMAT = 339;
    // GeoTIFF and GDAL tags
    private static final int MODEL_PIXEL_SCALE = 33550;
    private static final int MODEL_TIEPOINT = 33922;
    private static final int GEO_KEY_DIRECTORY = 34735;
    private static final int GDAL_NODATA = 42113;

    private static final int GT_RASTER_TYPE_GEO_KEY = 1025;
    private static final int RASTER_PIXEL_IS_POINT = 2;

    private static final int COMPRESSION_NONE = 1;
    private static final int COMPRESSION_DEFLATE = 8;
    private static final int COMPRESSION_DEFLATE_OLD = 32946;
    private static final int PREDICTOR_NONE = 1;
    private static final int PREDICTOR_HORIZONTAL = 2;
    private static final int PREDICTOR_FLOATING_POINT = 3;
    private static final int SAMPLE_FORMAT_FLOAT = 3;

    private GeoTiffReader() {
    }

    public static ElevationGrid read(Path file) throws IOException {
        return read(Files.readAllBytes(file));
    }

    public static ElevationGrid read(byte[] file) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(file);
        if (file.length < 8) {
            throw new IOException("File too short to be a TIFF");
        }
        if (file[0] == 'I' && file[1] == 'I') {
            buffer.order(ByteOrder.LITTLE_ENDIAN);
        } else if (file[0] == 'M' && file[1] == 'M') {
            buffer.order(ByteOrder.BIG_ENDIAN);
        } else {
            throw new IOException("Not a TIFF file");
        }
        int magic = Short.toUnsignedInt(buffer.getShort(2));
        if (magic == 43) {
            throw new IOException("BigTIFF is not supported");
        }
        if (magic != 42) {
            throw new IOException("Not a TIFF file");
        }

        Tags tags = Tags.parse(buffer, Integer.toUnsignedLong(buffer.getInt(4)));
        return new Decoder(buffer, tags).decode();
    }

    /** The tags of the first image (IFD), numeric ones as {@code double[]} and text ones as {@code String}. */
    private record Tags(Map<Integer, double[]> numbers, Map<Integer, String> texts) {

        static Tags parse(ByteBuffer buffer, long ifdOffset) throws IOException {
            Map<Integer, double[]> numbers = new HashMap<>();
            Map<Integer, String> texts = new HashMap<>();
            int pos = checkedPosition(buffer, ifdOffset, 2);
            int entries = Short.toUnsignedInt(buffer.getShort(pos));
            for (int i = 0; i < entries; i++) {
                int entry = checkedPosition(buffer, pos + 2L + i * 12L, 12);
                int tag = Short.toUnsignedInt(buffer.getShort(entry));
                int type = Short.toUnsignedInt(buffer.getShort(entry + 2));
                long count = Integer.toUnsignedLong(buffer.getInt(entry + 4));
                int size = typeSize(type);
                if (size == 0) {
                    continue; // a type we never need
                }
                long byteCount = count * size;
                int valuePos = byteCount <= 4
                        ? entry + 8
                        : checkedPosition(buffer, Integer.toUnsignedLong(buffer.getInt(entry + 8)), byteCount);
                if (type == 2) {
                    byte[] text = new byte[(int) count];
                    buffer.get(valuePos, text);
                    texts.put(tag, new String(text, StandardCharsets.US_ASCII).replace("\0", "").trim());
                } else {
                    double[] values = new double[(int) count];
                    for (int v = 0; v < count; v++) {
                        values[v] = readNumber(buffer, type, valuePos + v * size);
                    }
                    numbers.put(tag, values);
                }
            }
            return new Tags(numbers, texts);
        }

        int required(int tag) throws IOException {
            double[] values = numbers.get(tag);
            if (values == null || values.length == 0) {
                throw new IOException("Missing TIFF tag " + tag);
            }
            return (int) values[0];
        }

        int optional(int tag, int defaultValue) {
            double[] values = numbers.get(tag);
            return values == null || values.length == 0 ? defaultValue : (int) values[0];
        }

        double[] array(int tag) throws IOException {
            double[] values = numbers.get(tag);
            if (values == null) {
                throw new IOException("Missing TIFF tag " + tag);
            }
            return values;
        }

        private static int typeSize(int type) {
            return switch (type) {
                case 1, 2, 6, 7 -> 1;  // BYTE, ASCII, SBYTE, UNDEFINED
                case 3, 8 -> 2;        // SHORT, SSHORT
                case 4, 9, 11 -> 4;    // LONG, SLONG, FLOAT
                case 12 -> 8;          // DOUBLE
                default -> 0;
            };
        }

        private static double readNumber(ByteBuffer buffer, int type, int pos) {
            return switch (type) {
                case 1, 7 -> Byte.toUnsignedInt(buffer.get(pos));
                case 6 -> buffer.get(pos);
                case 3 -> Short.toUnsignedInt(buffer.getShort(pos));
                case 8 -> buffer.getShort(pos);
                case 4 -> Integer.toUnsignedLong(buffer.getInt(pos));
                case 9 -> buffer.getInt(pos);
                case 11 -> buffer.getFloat(pos);
                case 12 -> buffer.getDouble(pos);
                default -> throw new IllegalArgumentException("Unexpected type " + type);
            };
        }
    }

    /** Turns the raster data described by the tags into an {@link ElevationGrid}. */
    private static final class Decoder {
        private final ByteBuffer buffer;
        private final Tags tags;

        Decoder(ByteBuffer buffer, Tags tags) {
            this.buffer = buffer;
            this.tags = tags;
        }

        ElevationGrid decode() throws IOException {
            int width = tags.required(IMAGE_WIDTH);
            int height = tags.required(IMAGE_LENGTH);
            require(tags.optional(SAMPLES_PER_PIXEL, 1) == 1, "only single-band images are supported");
            require(tags.optional(BITS_PER_SAMPLE, 1) == 32, "only 32-bit samples are supported");
            require(tags.optional(SAMPLE_FORMAT, 1) == SAMPLE_FORMAT_FLOAT, "only floating-point samples are supported");
            require(tags.optional(PLANAR_CONFIGURATION, 1) == 1, "only chunky planar configuration is supported");
            int compression = tags.optional(COMPRESSION, COMPRESSION_NONE);
            require(compression == COMPRESSION_NONE || compression == COMPRESSION_DEFLATE
                    || compression == COMPRESSION_DEFLATE_OLD, "unsupported compression " + compression);
            int predictor = tags.optional(PREDICTOR, PREDICTOR_NONE);
            require(predictor == PREDICTOR_NONE || predictor == PREDICTOR_HORIZONTAL
                            || predictor == PREDICTOR_FLOATING_POINT,
                    "unsupported predictor " + predictor);

            // Tiles and strips are both "chunks"; a strip is a chunk as wide as the image.
            boolean tiled = tags.numbers().containsKey(TILE_OFFSETS);
            int chunkWidth = tiled ? tags.required(TILE_WIDTH) : width;
            int chunkHeight = tiled ? tags.required(TILE_LENGTH) : Math.min(tags.optional(ROWS_PER_STRIP, height), height);
            double[] offsets = tags.array(tiled ? TILE_OFFSETS : STRIP_OFFSETS);
            double[] byteCounts = tags.array(tiled ? TILE_BYTE_COUNTS : STRIP_BYTE_COUNTS);
            int chunksAcross = ceilDiv(width, chunkWidth);
            int chunksDown = ceilDiv(height, chunkHeight);
            require(offsets.length == chunksAcross * chunksDown && byteCounts.length == offsets.length,
                    "chunk table does not match the image size");

            float noData = noDataValue();
            float[] values = new float[width * height];
            for (int chunkRow = 0; chunkRow < chunksDown; chunkRow++) {
                for (int chunkCol = 0; chunkCol < chunksAcross; chunkCol++) {
                    int index = chunkRow * chunksAcross + chunkCol;
                    int rowsInChunk = tiled ? chunkHeight : Math.min(chunkHeight, height - chunkRow * chunkHeight);
                    byte[] raw = readChunk((long) offsets[index], (long) byteCounts[index], compression,
                            chunkWidth * rowsInChunk * 4);
                    float[] samples = toFloats(raw, chunkWidth, rowsInChunk, predictor);
                    copyIntoImage(samples, chunkWidth, rowsInChunk, chunkCol * chunkWidth, chunkRow * chunkHeight,
                            values, width, height, noData);
                }
            }
            return georeference(width, height, values);
        }

        private byte[] readChunk(long offset, long byteCount, int compression, int expectedSize) throws IOException {
            int pos = checkedPosition(buffer, offset, byteCount);
            byte[] stored = new byte[(int) byteCount];
            buffer.get(pos, stored);
            if (compression == COMPRESSION_NONE) {
                require(stored.length >= expectedSize, "chunk shorter than expected");
                return stored;
            }
            Inflater inflater = new Inflater();
            try {
                inflater.setInput(stored);
                byte[] out = new byte[expectedSize];
                int length = 0;
                while (length < expectedSize && !inflater.finished()) {
                    int n = inflater.inflate(out, length, expectedSize - length);
                    if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                        break;
                    }
                    length += n;
                }
                require(length == expectedSize, "chunk decompressed to " + length + " bytes, expected " + expectedSize);
                return out;
            } catch (DataFormatException e) {
                throw new IOException("Corrupt DEFLATE data", e);
            } finally {
                inflater.end();
            }
        }

        private float[] toFloats(byte[] raw, int chunkWidth, int rows, int predictor) {
            float[] samples = new float[chunkWidth * rows];
            int rowBytes = chunkWidth * 4;
            if (predictor == PREDICTOR_FLOATING_POINT) {
                // TIFF Technical Note 3: each row is byte-wise delta coded, and its bytes are stored
                // as four planes (most significant bytes of all samples first, then the next, ...).
                for (int row = 0; row < rows; row++) {
                    int start = row * rowBytes;
                    for (int i = start + 1; i < start + rowBytes; i++) {
                        raw[i] += raw[i - 1];
                    }
                    for (int i = 0; i < chunkWidth; i++) {
                        int bits = (raw[start + i] & 0xFF) << 24
                                | (raw[start + chunkWidth + i] & 0xFF) << 16
                                | (raw[start + 2 * chunkWidth + i] & 0xFF) << 8
                                | (raw[start + 3 * chunkWidth + i] & 0xFF);
                        samples[row * chunkWidth + i] = Float.intBitsToFloat(bits);
                    }
                }
            } else if (predictor == PREDICTOR_HORIZONTAL) {
                // Each sample is stored as the difference from its left neighbour, computed on the
                // 32-bit words (not on the float values), as libtiff and GDAL write it.
                ByteBuffer data = ByteBuffer.wrap(raw).order(buffer.order());
                for (int row = 0; row < rows; row++) {
                    int bits = 0;
                    for (int i = 0; i < chunkWidth; i++) {
                        bits += data.getInt((row * chunkWidth + i) * 4);
                        samples[row * chunkWidth + i] = Float.intBitsToFloat(bits);
                    }
                }
            } else {
                ByteBuffer data = ByteBuffer.wrap(raw).order(buffer.order());
                for (int i = 0; i < samples.length; i++) {
                    samples[i] = data.getFloat(i * 4);
                }
            }
            return samples;
        }

        private static void copyIntoImage(float[] samples, int chunkWidth, int rows, int left, int top,
                                          float[] image, int width, int height, float noData) {
            // Tiles on the right and bottom edges are padded beyond the image; skip the padding.
            for (int r = 0; r < rows && top + r < height; r++) {
                for (int c = 0; c < chunkWidth && left + c < width; c++) {
                    float value = samples[r * chunkWidth + c];
                    image[(top + r) * width + left + c] = value == noData ? Float.NaN : value;
                }
            }
        }

        private float noDataValue() {
            String text = tags.texts().get(GDAL_NODATA);
            if (text == null || text.isEmpty()) {
                return Float.NaN; // NaN never equals anything, so nothing is treated as no-data
            }
            try {
                return Float.parseFloat(text);
            } catch (NumberFormatException e) {
                return Float.NaN;
            }
        }

        private ElevationGrid georeference(int width, int height, float[] values) throws IOException {
            double[] scale = tags.array(MODEL_PIXEL_SCALE);
            double[] tiepoint = tags.array(MODEL_TIEPOINT);
            require(scale.length >= 2 && tiepoint.length >= 6, "incomplete georeferencing tags");
            // Pixel-is-area: raster coordinate (i, j) is a cell corner, so cell centres are half a cell in.
            double centreOffset = rasterType() == RASTER_PIXEL_IS_POINT ? 0.0 : 0.5;
            double firstLon = tiepoint[3] + (centreOffset - tiepoint[0]) * scale[0];
            double firstLat = tiepoint[4] - (centreOffset - tiepoint[1]) * scale[1];
            return new ElevationGrid(width, height, values, firstLat, firstLon, scale[1], scale[0]);
        }

        private int rasterType() {
            double[] keys = tags.numbers().get(GEO_KEY_DIRECTORY);
            if (keys == null || keys.length < 4) {
                return 1;
            }
            int count = (int) keys[3];
            for (int k = 0; k < count && 4 + k * 4 + 3 < keys.length; k++) {
                int base = 4 + k * 4;
                if ((int) keys[base] == GT_RASTER_TYPE_GEO_KEY && (int) keys[base + 1] == 0) {
                    return (int) keys[base + 3];
                }
            }
            return 1;
        }
    }

    private static int checkedPosition(ByteBuffer buffer, long offset, long length) throws IOException {
        if (offset < 0 || length < 0 || offset + length > buffer.capacity()) {
            throw new IOException("TIFF data points outside the file (offset " + offset + ")");
        }
        return (int) offset;
    }

    private static int ceilDiv(int a, int b) {
        return (a + b - 1) / b;
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) {
            throw new IOException("Unsupported GeoTIFF: " + message);
        }
    }
}
