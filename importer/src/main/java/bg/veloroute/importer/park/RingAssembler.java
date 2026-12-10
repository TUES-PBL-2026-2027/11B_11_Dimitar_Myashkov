package bg.veloroute.importer.park;

import java.util.ArrayList;
import java.util.List;

/**
 * Joins the outer ways of a multipolygon relation (e.g. a big park drawn from several pieces)
 * into closed rings of node ids. Pieces may point either way; incomplete rings are dropped.
 */
public final class RingAssembler {

    private RingAssembler() {
    }

    public static List<long[]> assemble(List<long[]> ways) {
        List<long[]> remaining = new ArrayList<>();
        for (long[] way : ways) {
            if (way.length >= 2) {
                remaining.add(way);
            }
        }
        List<long[]> rings = new ArrayList<>();
        while (!remaining.isEmpty()) {
            List<Long> ring = new ArrayList<>();
            for (long id : remaining.removeFirst()) {
                ring.add(id);
            }
            boolean closed = ring.getFirst().equals(ring.getLast());
            while (!closed) {
                long end = ring.getLast();
                long[] next = null;
                boolean reversed = false;
                for (long[] candidate : remaining) {
                    if (candidate[0] == end) {
                        next = candidate;
                        break;
                    }
                    if (candidate[candidate.length - 1] == end) {
                        next = candidate;
                        reversed = true;
                        break;
                    }
                }
                if (next == null) {
                    break; // an open ring: part of the area lies outside the extract
                }
                remaining.remove(next);
                for (int i = 1; i < next.length; i++) {
                    ring.add(reversed ? next[next.length - 1 - i] : next[i]);
                }
                closed = ring.getFirst().equals(ring.getLast());
            }
            if (closed && ring.size() >= 4) {
                rings.add(ring.stream().mapToLong(Long::longValue).toArray());
            }
        }
        return rings;
    }
}
