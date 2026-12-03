package bg.veloroute.core.graph;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads and writes {@code graph.bin}, the file the importer produces and the API loads at startup.
 *
 * <p>Format (big-endian): magic {@code "VRG1"}, version, node count, nodes
 * {@code (id, lat, lon, elevation)}, edge count, edges
 * {@code (fromId, toId, length, wayType, surface, bikeAccess, barrier, flags, grade)}.
 * Enums are stored by ordinal, so bump {@link #VERSION} whenever an enum is reordered.
 */
public final class GraphFile {

    private static final int MAGIC = 0x56524731; // "VRG1"
    private static final int VERSION = 1;

    private static final int FLAG_BIKE_LANE = 1;
    private static final int FLAG_IN_PARK = 1 << 1;

    private GraphFile() {
    }

    public static void write(Graph graph, Path file) throws IOException {
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
            write(graph, out);
        }
    }

    public static Graph read(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            return read(in);
        }
    }

    public static void write(Graph graph, OutputStream stream) throws IOException {
        DataOutputStream out = new DataOutputStream(stream);
        out.writeInt(MAGIC);
        out.writeInt(VERSION);

        out.writeInt(graph.nodeCount());
        for (Node node : graph.nodes()) {
            out.writeLong(node.id());
            out.writeDouble(node.lat());
            out.writeDouble(node.lon());
            out.writeDouble(node.elevation());
        }

        out.writeInt(graph.edgeCount());
        for (Edge edge : (Iterable<Edge>) graph.edges()::iterator) {
            out.writeLong(edge.from().id());
            out.writeLong(edge.to().id());
            out.writeDouble(edge.lengthM());
            out.writeByte(edge.wayType().ordinal());
            out.writeByte(edge.surface().ordinal());
            out.writeByte(edge.bikeAccess().ordinal());
            out.writeByte(edge.barrier().ordinal());
            out.writeByte((edge.bikeLane() ? FLAG_BIKE_LANE : 0) | (edge.inPark() ? FLAG_IN_PARK : 0));
            out.writeDouble(edge.grade());
        }
        out.flush();
    }

    public static Graph read(InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
        if (in.readInt() != MAGIC) {
            throw new IOException("Not a VeloRoute graph file");
        }
        int version = in.readInt();
        if (version != VERSION) {
            throw new IOException("Unsupported graph file version " + version + ", expected " + VERSION
                    + "; rebuild the graph with the importer");
        }

        Graph.Builder builder = Graph.builder();
        int nodeCount = in.readInt();
        Map<Long, Node> nodes = new HashMap<>(nodeCount * 2);
        for (int i = 0; i < nodeCount; i++) {
            Node node = new Node(in.readLong(), in.readDouble(), in.readDouble(), in.readDouble());
            nodes.put(node.id(), node);
            builder.addNode(node);
        }

        int edgeCount = in.readInt();
        for (int i = 0; i < edgeCount; i++) {
            Node from = requireNode(nodes, in.readLong());
            Node to = requireNode(nodes, in.readLong());
            double length = in.readDouble();
            WayType wayType = enumAt(WayType.values(), in.readUnsignedByte());
            Surface surface = enumAt(Surface.values(), in.readUnsignedByte());
            BikeAccess access = enumAt(BikeAccess.values(), in.readUnsignedByte());
            Barrier barrier = enumAt(Barrier.values(), in.readUnsignedByte());
            int flags = in.readUnsignedByte();
            double grade = in.readDouble();
            builder.addEdge(new Edge(from, to, length, wayType, surface, access,
                    (flags & FLAG_BIKE_LANE) != 0, (flags & FLAG_IN_PARK) != 0, barrier, grade));
        }
        return builder.build();
    }

    private static Node requireNode(Map<Long, Node> nodes, long id) throws IOException {
        Node node = nodes.get(id);
        if (node == null) {
            throw new IOException("Edge refers to unknown node " + id);
        }
        return node;
    }

    private static <E extends Enum<E>> E enumAt(E[] values, int ordinal) throws IOException {
        if (ordinal >= values.length) {
            throw new IOException("Unknown " + values[0].getDeclaringClass().getSimpleName() + " ordinal " + ordinal);
        }
        return values[ordinal];
    }
}
