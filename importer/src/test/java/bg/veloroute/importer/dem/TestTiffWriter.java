package bg.veloroute.importer.dem;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.Deflater;

/** Writes small single-band Float32 GeoTIFFs in the variants {@link GeoTiffReader} must understand. */
final class TestTiffWriter {

    private final int width;
    private final int height;
    private final float[] values;
    private double west = 23.0;
    private double north = 43.0;
    private double cellDegrees = 0.1;
    private boolean tiled = true;
    private int chunkSize = 16;
    private boolean deflate;
    private int predictor = 1;
    private boolean pixelIsPoint;
    private String noData;
    private ByteOrder order = ByteOrder.LITTLE_ENDIAN;

    TestTiffWriter(int width, int height, float[] values) {
        this.width = width;
        this.height = height;
        this.values = values;
    }

    TestTiffWriter origin(double west, double north, double cellDegrees) {
        this.west = west;
        this.north = north;
        this.cellDegrees = cellDegrees;
        return this;
    }

    TestTiffWriter strips(int rowsPerStrip) {
        this.tiled = false;
        this.chunkSize = rowsPerStrip;
        return this;
    }

    TestTiffWriter tiles(int tileSize) {
        this.tiled = true;
        this.chunkSize = tileSize;
        return this;
    }

    TestTiffWriter deflate(boolean deflate) {
        this.deflate = deflate;
        return this;
    }

    /** TIFF predictor: 1 none, 2 horizontal differencing, 3 floating point. */
    TestTiffWriter predictor(int predictor) {
        this.predictor = predictor;
        return this;
    }

    TestTiffWriter pixelIsPoint(boolean pixelIsPoint) {
        this.pixelIsPoint = pixelIsPoint;
        return this;
    }

    TestTiffWriter noData(String noData) {
        this.noData = noData;
        return this;
    }

    TestTiffWriter order(ByteOrder order) {
        this.order = order;
        return this;
    }

    byte[] write() {
        int chunkWidth = tiled ? chunkSize : width;
        int chunkHeight = chunkSize;
        int across = (width + chunkWidth - 1) / chunkWidth;
        int down = (height + chunkHeight - 1) / chunkHeight;

        List<byte[]> chunks = new ArrayList<>();
        for (int cr = 0; cr < down; cr++) {
            for (int cc = 0; cc < across; cc++) {
                int rows = tiled ? chunkHeight : Math.min(chunkHeight, height - cr * chunkHeight);
                byte[] raw = encodeChunk(cc * chunkWidth, cr * chunkHeight, chunkWidth, rows);
                chunks.add(deflate ? compress(raw) : raw);
            }
        }

        List<Entry> entries = new ArrayList<>();
        entries.add(longs(256, width));
        entries.add(longs(257, height));
        entries.add(shorts(258, 32));
        entries.add(shorts(259, deflate ? 8 : 1));
        entries.add(shorts(277, 1));
        entries.add(shorts(284, 1));
        entries.add(shorts(317, predictor));
        entries.add(shorts(339, 3));
        long[] counts = chunks.stream().mapToLong(c -> c.length).toArray();
        Entry offsetsEntry;
        if (tiled) {
            entries.add(longs(322, chunkWidth));
            entries.add(longs(323, chunkHeight));
            offsetsEntry = longs(324, new long[chunks.size()]);
            entries.add(offsetsEntry);
            entries.add(longs(325, counts));
        } else {
            offsetsEntry = longs(273, new long[chunks.size()]);
            entries.add(offsetsEntry);
            entries.add(longs(278, chunkHeight));
            entries.add(longs(279, counts));
        }
        entries.add(doubles(33550, cellDegrees, cellDegrees, 0));
        entries.add(doubles(33922, 0, 0, 0, west, north, 0));
        entries.add(shorts(34735, 1, 1, 0, 1, 1025, 0, 1, pixelIsPoint ? 2 : 1));
        if (noData != null) {
            entries.add(ascii(42113, noData));
        }
        entries.sort(Comparator.comparingInt(Entry::tag));

        // Layout: header, IFD, values that do not fit in an entry, then the chunks.
        int ifdSize = 2 + entries.size() * 12 + 4;
        int position = 8 + ifdSize;
        int[] overflowOffsets = new int[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).data().length > 4) {
                overflowOffsets[i] = position;
                position += entries.get(i).data().length;
                position += position % 2; // word alignment
            }
        }
        long[] chunkOffsets = new long[chunks.size()];
        for (int i = 0; i < chunks.size(); i++) {
            chunkOffsets[i] = position;
            position += chunks.get(i).length;
        }
        byte[] offsetBytes = longs(0, chunkOffsets).data();
        System.arraycopy(offsetBytes, 0, offsetsEntry.data(), 0, offsetBytes.length);

        ByteBuffer out = ByteBuffer.allocate(position).order(order);
        out.put(order == ByteOrder.LITTLE_ENDIAN ? (byte) 'I' : (byte) 'M');
        out.put(order == ByteOrder.LITTLE_ENDIAN ? (byte) 'I' : (byte) 'M');
        out.putShort((short) 42);
        out.putInt(8);
        out.putShort((short) entries.size());
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            out.putShort((short) e.tag());
            out.putShort((short) e.type());
            out.putInt(e.count());
            if (e.data().length <= 4) {
                byte[] inline = new byte[4];
                System.arraycopy(e.data(), 0, inline, 0, e.data().length);
                out.put(inline);
            } else {
                out.putInt(overflowOffsets[i]);
                out.put(overflowOffsets[i], e.data());
            }
        }
        out.putInt(0);
        for (int i = 0; i < chunks.size(); i++) {
            out.put((int) chunkOffsets[i], chunks.get(i));
        }
        return out.array();
    }

    private byte[] encodeChunk(int left, int top, int chunkWidth, int rows) {
        int rowBytes = chunkWidth * 4;
        byte[] raw = new byte[rowBytes * rows];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < chunkWidth; c++) {
                int x = left + c;
                int y = top + r;
                float value = x < width && y < height ? values[y * width + x] : 0f; // padding
                int bits = Float.floatToRawIntBits(value);
                int start = r * rowBytes;
                if (predictor == 3) {
                    raw[start + c] = (byte) (bits >>> 24);
                    raw[start + chunkWidth + c] = (byte) (bits >>> 16);
                    raw[start + 2 * chunkWidth + c] = (byte) (bits >>> 8);
                    raw[start + 3 * chunkWidth + c] = (byte) bits;
                } else {
                    ByteBuffer.wrap(raw, start + c * 4, 4).order(order).putFloat(value);
                }
            }
            int start = r * rowBytes;
            if (predictor == 3) {
                for (int i = start + rowBytes - 1; i > start; i--) {
                    raw[i] -= raw[i - 1];
                }
            } else if (predictor == 2) {
                ByteBuffer row = ByteBuffer.wrap(raw, start, rowBytes).order(order);
                for (int c = chunkWidth - 1; c > 0; c--) {
                    row.putInt(start + c * 4, row.getInt(start + c * 4) - row.getInt(start + (c - 1) * 4));
                }
            }
        }
        return raw;
    }

    private static byte[] compress(byte[] data) {
        Deflater deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        while (!deflater.finished()) {
            out.write(buffer, 0, deflater.deflate(buffer));
        }
        deflater.end();
        return out.toByteArray();
    }

    private record Entry(int tag, int type, int count, byte[] data) {
    }

    private Entry shorts(int tag, int... values) {
        ByteBuffer b = ByteBuffer.allocate(values.length * 2).order(order);
        for (int v : values) {
            b.putShort((short) v);
        }
        return new Entry(tag, 3, values.length, b.array());
    }

    private Entry longs(int tag, long... values) {
        ByteBuffer b = ByteBuffer.allocate(values.length * 4).order(order);
        for (long v : values) {
            b.putInt((int) v);
        }
        return new Entry(tag, 4, values.length, b.array());
    }

    private Entry doubles(int tag, double... values) {
        ByteBuffer b = ByteBuffer.allocate(values.length * 8).order(order);
        for (double v : values) {
            b.putDouble(v);
        }
        return new Entry(tag, 12, values.length, b.array());
    }

    private Entry ascii(int tag, String text) {
        byte[] bytes = (text + "\0").getBytes(StandardCharsets.US_ASCII);
        return new Entry(tag, 2, bytes.length, bytes);
    }
}
