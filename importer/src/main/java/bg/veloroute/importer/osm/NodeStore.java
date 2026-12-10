package bg.veloroute.importer.osm;

/**
 * Coordinates of OSM nodes by id, in primitive arrays (open addressing). Sofia has millions of
 * nodes (most of them building corners), so a {@code HashMap<Long, ...>} would waste hundreds of
 * megabytes. Coordinates are stored as fixed-point integers with 1e-7 degree precision (about 1 cm),
 * the same precision OSM itself uses.
 */
public final class NodeStore {

    private static final double SCALE = 1e7;
    private static final double MAX_LOAD = 0.6;

    private long[] keys;
    private int[] lats;
    private int[] lons;
    private int size;

    public NodeStore() {
        this(1 << 16);
    }

    public NodeStore(int expectedSize) {
        int capacity = Integer.highestOneBit((int) Math.max(16, expectedSize / MAX_LOAD) - 1) << 1;
        allocate(capacity);
    }

    /** Stores a node. OSM node ids are positive; 0 marks an empty slot. */
    public void put(long id, double lat, double lon) {
        if (id <= 0) {
            throw new IllegalArgumentException("OSM node ids must be positive: " + id);
        }
        if (size + 1 > keys.length * MAX_LOAD) {
            grow();
        }
        int slot = slotOf(id);
        if (keys[slot] == 0) {
            keys[slot] = id;
            size++;
        }
        lats[slot] = (int) Math.round(lat * SCALE);
        lons[slot] = (int) Math.round(lon * SCALE);
    }

    public boolean contains(long id) {
        return id > 0 && keys[slotOf(id)] == id;
    }

    /** Latitude of a stored node, or {@code NaN} if the node is not stored. */
    public double lat(long id) {
        int slot = slotOf(id);
        return keys[slot] == id ? lats[slot] / SCALE : Double.NaN;
    }

    /** Longitude of a stored node, or {@code NaN} if the node is not stored. */
    public double lon(long id) {
        int slot = slotOf(id);
        return keys[slot] == id ? lons[slot] / SCALE : Double.NaN;
    }

    public int size() {
        return size;
    }

    /** The slot holding {@code id}, or the empty slot where it would go. */
    private int slotOf(long id) {
        int mask = keys.length - 1;
        long hash = id * 0x9E37_79B9_7F4A_7C15L;
        int slot = (int) (hash ^ (hash >>> 32)) & mask;
        while (keys[slot] != 0 && keys[slot] != id) {
            slot = (slot + 1) & mask;
        }
        return slot;
    }

    private void grow() {
        long[] oldKeys = keys;
        int[] oldLats = lats;
        int[] oldLons = lons;
        allocate(keys.length * 2);
        for (int i = 0; i < oldKeys.length; i++) {
            if (oldKeys[i] != 0) {
                int slot = slotOf(oldKeys[i]);
                keys[slot] = oldKeys[i];
                lats[slot] = oldLats[i];
                lons[slot] = oldLons[i];
            }
        }
    }

    private void allocate(int capacity) {
        keys = new long[capacity];
        lats = new int[capacity];
        lons = new int[capacity];
    }
}
