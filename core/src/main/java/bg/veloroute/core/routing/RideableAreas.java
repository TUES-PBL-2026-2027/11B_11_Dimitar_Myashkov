package bg.veloroute.core.routing;

import bg.veloroute.core.graph.Edge;
import bg.veloroute.core.graph.Graph;
import bg.veloroute.core.graph.Node;
import bg.veloroute.core.profile.RoutingProfile;

import java.util.Arrays;
import java.util.OptionalInt;
import java.util.stream.LongStream;

/**
 * The connected areas a profile can ride in, ignoring one-way restrictions, with the total length
 * of way in each. In a city most of the graph is one big area; the rest are small islands that
 * can only be reached over stairs or forbidden ways (underpasses, platforms, private grounds).
 *
 * <p>Stored compactly (sorted node ids and an area per id), so a router can keep one per profile.
 */
public final class RideableAreas {

    private final long[] ids;
    private final int[] areaOfIndex;
    private final double[] lengthM;
    private final int largest;

    private RideableAreas(long[] ids, int[] areaOfIndex, double[] lengthM, int largest) {
        this.ids = ids;
        this.areaOfIndex = areaOfIndex;
        this.lengthM = lengthM;
        this.largest = largest;
    }

    public static RideableAreas of(Graph graph, RoutingProfile profile) {
        long[] ids = uniqueSorted(graph.edges().filter(profile::isTraversable)
                .flatMapToLong(e -> LongStream.of(e.from().id(), e.to().id()))
                .toArray());
        int[] parent = new int[ids.length];
        for (int i = 0; i < parent.length; i++) {
            parent[i] = i;
        }
        graph.edges().filter(profile::isTraversable).forEach(e ->
                parent[find(parent, Arrays.binarySearch(ids, e.from().id()))] =
                        find(parent, Arrays.binarySearch(ids, e.to().id())));

        int[] area = new int[ids.length];
        for (int i = 0; i < ids.length; i++) {
            area[i] = find(parent, i);
        }
        // A two-way way is two edges; count each half so every way is counted once.
        double[] length = new double[ids.length];
        graph.edges().filter(profile::isTraversable).forEach(e -> {
            boolean twoWay = graph.neighbours(e.to()).stream()
                    .anyMatch(back -> back.to().id() == e.from().id() && profile.isTraversable(back));
            length[area[Arrays.binarySearch(ids, e.from().id())]] += twoWay ? e.lengthM() / 2 : e.lengthM();
        });

        int largest = -1;
        for (int i = 0; i < length.length; i++) {
            if (largest < 0 || length[i] > length[largest]) {
                largest = i;
            }
        }
        return new RideableAreas(ids, area, length, largest);
    }

    /** The area a node is in, or empty if the profile may ride no way at the node. */
    public OptionalInt areaOf(Node node) {
        int index = Arrays.binarySearch(ids, node.id());
        return index < 0 ? OptionalInt.empty() : OptionalInt.of(areaOfIndex[index]);
    }

    /** Total length of way in an area, in metres. */
    public double lengthM(int area) {
        return lengthM[area];
    }

    /** Whether the node is in the largest area: the main network, where routes can start and end. */
    public boolean inLargest(Node node) {
        OptionalInt area = areaOf(node);
        return area.isPresent() && area.getAsInt() == largest;
    }

    /** Sorts and removes duplicates; much faster than {@code LongStream.distinct()}, which boxes. */
    private static long[] uniqueSorted(long[] values) {
        Arrays.parallelSort(values);
        int unique = 0;
        for (int i = 0; i < values.length; i++) {
            if (i == 0 || values[i] != values[i - 1]) {
                values[unique++] = values[i];
            }
        }
        return Arrays.copyOf(values, unique);
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}
