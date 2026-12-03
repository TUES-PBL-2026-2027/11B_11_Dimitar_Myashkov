package bg.veloroute.importer.park;

import java.util.List;

/** All parks of the imported area; answers "is this point inside a park?". */
public final class ParkAreas {

    private final List<Polygon> parks;

    public ParkAreas(List<Polygon> parks) {
        this.parks = List.copyOf(parks);
    }

    public boolean contains(double lat, double lon) {
        for (Polygon park : parks) {
            if (park.contains(lat, lon)) {
                return true;
            }
        }
        return false;
    }

    public int size() {
        return parks.size();
    }
}
