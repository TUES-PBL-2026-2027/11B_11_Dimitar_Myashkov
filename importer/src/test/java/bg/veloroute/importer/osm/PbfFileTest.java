package bg.veloroute.importer.osm;

import com.google.protobuf.ByteString;
import crosby.binary.Osmformat;
import crosby.binary.file.BlockOutputStream;
import crosby.binary.file.FileBlock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Writes a tiny PBF file with the osmpbf protobuf classes and checks that it decodes correctly. */
class PbfFileTest {

    // String table: index 0 must be the empty string.
    private static final String[] STRINGS = {"", "highway", "residential", "barrier", "kerb",
            "type", "multipolygon", "leisure", "park", "outer"};

    private static int s(String text) {
        for (int i = 0; i < STRINGS.length; i++) {
            if (STRINGS[i].equals(text)) {
                return i;
            }
        }
        throw new IllegalArgumentException(text);
    }

    /** Coordinates in the default granularity of 100 nanodegrees. */
    private static long fixed(double degrees) {
        return Math.round(degrees * 1e7);
    }

    private static void writeFile(Path file, String... requiredFeatures) throws IOException {
        Osmformat.StringTable.Builder strings = Osmformat.StringTable.newBuilder();
        for (String text : STRINGS) {
            strings.addS(ByteString.copyFromUtf8(text));
        }

        // Nodes 100, 101, 105 – all values delta coded. Node 101 has a tag.
        Osmformat.DenseNodes dense = Osmformat.DenseNodes.newBuilder()
                .addId(100).addId(1).addId(4)
                .addLat(fixed(42.7)).addLat(fixed(0.001)).addLat(fixed(-0.002))
                .addLon(fixed(23.3)).addLon(fixed(0.002)).addLon(fixed(0.001))
                .addKeysVals(0)
                .addKeysVals(s("barrier")).addKeysVals(s("kerb")).addKeysVals(0)
                .addKeysVals(0)
                .build();
        Osmformat.Way way = Osmformat.Way.newBuilder()
                .setId(200)
                .addKeys(s("highway")).addVals(s("residential"))
                .addRefs(100).addRefs(1).addRefs(4) // 100, 101, 105
                .build();
        Osmformat.Relation relation = Osmformat.Relation.newBuilder()
                .setId(300)
                .addKeys(s("type")).addVals(s("multipolygon"))
                .addKeys(s("leisure")).addVals(s("park"))
                .addMemids(200).addRolesSid(s("outer")).addTypes(Osmformat.Relation.MemberType.WAY)
                .build();
        Osmformat.PrimitiveBlock block = Osmformat.PrimitiveBlock.newBuilder()
                .setStringtable(strings)
                .addPrimitivegroup(Osmformat.PrimitiveGroup.newBuilder().setDense(dense))
                .addPrimitivegroup(Osmformat.PrimitiveGroup.newBuilder().addWays(way))
                .addPrimitivegroup(Osmformat.PrimitiveGroup.newBuilder().addRelations(relation))
                .build();

        Osmformat.HeaderBlock.Builder header = Osmformat.HeaderBlock.newBuilder();
        for (String feature : requiredFeatures) {
            header.addRequiredFeatures(feature);
        }

        try (OutputStream out = Files.newOutputStream(file)) {
            BlockOutputStream blocks = new BlockOutputStream(out);
            blocks.write(FileBlock.newInstance("OSMHeader", header.build().toByteString(), null));
            blocks.write(FileBlock.newInstance("OSMData", block.toByteString(), null));
            blocks.flush();
        }
    }

    @Test
    void decodesNodesWaysAndRelations(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("tiny.osm.pbf");
        writeFile(file, "OsmSchema-V0.6", "DenseNodes");

        List<String> seen = new ArrayList<>();
        new PbfFile(file).read(new OsmHandler() {
            @Override
            public void node(long id, double lat, double lon, Map<String, String> tags) {
                seen.add(String.format(java.util.Locale.ROOT, "node %d %.4f %.4f %s", id, lat, lon, tags));
            }

            @Override
            public void way(long id, long[] nodeIds, Map<String, String> tags) {
                assertArrayEquals(new long[]{100, 101, 105}, nodeIds);
                seen.add("way " + id + " " + tags);
            }

            @Override
            public void relation(long id, List<RelationMember> members, Map<String, String> tags) {
                assertEquals(List.of(new RelationMember(RelationMember.Type.WAY, 200, "outer")), members);
                seen.add("relation " + id + " " + tags.get("leisure"));
            }
        });

        assertEquals(List.of(
                "node 100 42.7000 23.3000 {}",
                "node 101 42.7010 23.3020 {barrier=kerb}",
                "node 105 42.6990 23.3030 {}",
                "way 200 {highway=residential}",
                "relation 300 park"), seen);
    }

    @Test
    void rejectsFilesNeedingFeaturesItDoesNotSupport(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("history.osm.pbf");
        writeFile(file, "OsmSchema-V0.6", "HistoricalInformation");
        assertThrows(IOException.class, () -> new PbfFile(file).read(new OsmHandler() {
        }));
    }
}
