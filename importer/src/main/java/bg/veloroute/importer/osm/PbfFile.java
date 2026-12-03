package bg.veloroute.importer.osm;

import crosby.binary.BinaryParser;
import crosby.binary.Osmformat;
import crosby.binary.file.BlockInputStream;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** An {@code .osm.pbf} file, decoded with the osmpbf library. */
public final class PbfFile implements OsmSource {

    private static final Set<String> SUPPORTED_FEATURES = Set.of("OsmSchema-V0.6", "DenseNodes");

    private final Path path;

    public PbfFile(Path path) {
        this.path = Objects.requireNonNull(path, "path");
    }

    @Override
    public void read(OsmHandler handler) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(path), 1 << 16);
             BlockInputStream blocks = new BlockInputStream(in, new Parser(handler))) {
            blocks.process();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    @Override
    public String toString() {
        return path.toString();
    }

    /** Decodes the delta-coded protobuf blocks and calls the handler for each element. */
    private static final class Parser extends BinaryParser {
        private final OsmHandler handler;

        Parser(OsmHandler handler) {
            this.handler = handler;
        }

        @Override
        protected void parse(Osmformat.HeaderBlock header) {
            for (String feature : header.getRequiredFeaturesList()) {
                if (!SUPPORTED_FEATURES.contains(feature)) {
                    throw new UncheckedIOException(new IOException("Unsupported PBF feature: " + feature));
                }
            }
        }

        @Override
        protected void parseDense(Osmformat.DenseNodes nodes) {
            long id = 0;
            long lat = 0;
            long lon = 0;
            int keyValue = 0;
            boolean hasTags = nodes.getKeysValsCount() > 0;
            for (int i = 0; i < nodes.getIdCount(); i++) {
                id += nodes.getId(i);
                lat += nodes.getLat(i);
                lon += nodes.getLon(i);
                Map<String, String> tags = Map.of();
                if (hasTags) {
                    // keys_vals holds key, value, key, value, ..., 0 for each node in turn.
                    Map<String, String> found = null;
                    while (nodes.getKeysVals(keyValue) != 0) {
                        int key = nodes.getKeysVals(keyValue++);
                        int value = nodes.getKeysVals(keyValue++);
                        if (found == null) {
                            found = new HashMap<>();
                        }
                        found.put(getStringById(key), getStringById(value));
                    }
                    keyValue++; // skip the 0 that ends this node's tags
                    if (found != null) {
                        tags = found;
                    }
                }
                handler.node(id, parseLat(lat), parseLon(lon), tags);
            }
        }

        @Override
        protected void parseNodes(List<Osmformat.Node> nodes) {
            for (Osmformat.Node node : nodes) {
                Map<String, String> tags = new HashMap<>();
                for (int i = 0; i < node.getKeysCount(); i++) {
                    tags.put(getStringById(node.getKeys(i)), getStringById(node.getVals(i)));
                }
                handler.node(node.getId(), parseLat(node.getLat()), parseLon(node.getLon()), tags);
            }
        }

        @Override
        protected void parseWays(List<Osmformat.Way> ways) {
            for (Osmformat.Way way : ways) {
                Map<String, String> tags = new HashMap<>();
                for (int i = 0; i < way.getKeysCount(); i++) {
                    tags.put(getStringById(way.getKeys(i)), getStringById(way.getVals(i)));
                }
                long[] refs = new long[way.getRefsCount()];
                long ref = 0;
                for (int i = 0; i < refs.length; i++) {
                    ref += way.getRefs(i);
                    refs[i] = ref;
                }
                handler.way(way.getId(), refs, tags);
            }
        }

        @Override
        protected void parseRelations(List<Osmformat.Relation> relations) {
            for (Osmformat.Relation relation : relations) {
                Map<String, String> tags = new HashMap<>();
                for (int i = 0; i < relation.getKeysCount(); i++) {
                    tags.put(getStringById(relation.getKeys(i)), getStringById(relation.getVals(i)));
                }
                List<RelationMember> members = new ArrayList<>(relation.getMemidsCount());
                long memberId = 0;
                for (int i = 0; i < relation.getMemidsCount(); i++) {
                    memberId += relation.getMemids(i);
                    RelationMember.Type type = switch (relation.getTypes(i)) {
                        case NODE -> RelationMember.Type.NODE;
                        case WAY -> RelationMember.Type.WAY;
                        case RELATION -> RelationMember.Type.RELATION;
                    };
                    members.add(new RelationMember(type, memberId, getStringById(relation.getRolesSid(i))));
                }
                handler.relation(relation.getId(), members, tags);
            }
        }

        @Override
        public void complete() {
        }
    }
}
