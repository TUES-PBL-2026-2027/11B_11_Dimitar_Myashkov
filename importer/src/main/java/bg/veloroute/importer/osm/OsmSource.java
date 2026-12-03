package bg.veloroute.importer.osm;

import java.io.IOException;

/** OSM data that can be read from start to end, as many times as needed (one read per pass). */
@FunctionalInterface
public interface OsmSource {

    void read(OsmHandler handler) throws IOException;
}
