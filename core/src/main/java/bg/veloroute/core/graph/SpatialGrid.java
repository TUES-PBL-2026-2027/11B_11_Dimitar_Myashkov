package bg.veloroute.core.graph;

import bg.veloroute.core.geo.Geo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** Buckets nodes into a lat/lon grid so the nearest node can be found without scanning all of them. */
final class SpatialGrid {

    /** Cell size in degrees: about 1.1 km north-south and 0.8 km east-west in Sofia. */
    private static final double CELL_DEG = 0.01;

    private final Map<Long, List<Node>> cells = new HashMap<>();
    private int minRow = Integer.MAX_VALUE;
    private int maxRow = Integer.MIN_VALUE;
    private int minCol = Integer.MAX_VALUE;
    private int maxCol = Integer.MIN_VALUE;

    SpatialGrid(Collection<Node> nodes) {
        for (Node node : nodes) {
            int row = row(node.lat());
            int col = col(node.lon());
            cells.computeIfAbsent(key(row, col), k -> new ArrayList<>()).add(node);
            minRow = Math.min(minRow, row);
            maxRow = Math.max(maxRow, row);
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);
        }
    }

    /** The closest node that passes {@code accept}, or empty if none does. */
    Optional<Node> nearest(double lat, double lon, Predicate<Node> accept) {
        if (cells.isEmpty()) {
            return Optional.empty();
        }
        int row0 = row(lat);
        int col0 = col(lon);
        int lastRing = Math.max(
                Math.max(Math.abs(row0 - minRow), Math.abs(row0 - maxRow)),
                Math.max(Math.abs(col0 - minCol), Math.abs(col0 - maxCol)));
        // The narrowest side of a cell (east-west), with a small safety margin.
        double minCellM = CELL_DEG * Geo.METRES_PER_DEGREE * Math.cos(Math.toRadians(lat)) * 0.95;

        Node best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int ring = 0; ring <= lastRing; ring++) {
            for (int dr = -ring; dr <= ring; dr++) {
                for (int dc = -ring; dc <= ring; dc++) {
                    if (Math.max(Math.abs(dr), Math.abs(dc)) != ring) {
                        continue; // inner rings were already checked
                    }
                    List<Node> cell = cells.get(key(row0 + dr, col0 + dc));
                    if (cell == null) {
                        continue;
                    }
                    for (Node node : cell) {
                        if (!accept.test(node)) {
                            continue;
                        }
                        double d = Geo.haversineM(lat, lon, node.lat(), node.lon());
                        if (d < bestDistance) {
                            bestDistance = d;
                            best = node;
                        }
                    }
                }
            }
            // Every cell in the next ring is at least `ring` whole cells away from the query point.
            if (best != null && bestDistance <= ring * minCellM) {
                break;
            }
        }
        return Optional.ofNullable(best);
    }

    private static int row(double lat) {
        return (int) Math.floor(lat / CELL_DEG);
    }

    private static int col(double lon) {
        return (int) Math.floor(lon / CELL_DEG);
    }

    private static long key(int row, int col) {
        return ((long) row << 32) | (col & 0xFFFF_FFFFL);
    }
}
