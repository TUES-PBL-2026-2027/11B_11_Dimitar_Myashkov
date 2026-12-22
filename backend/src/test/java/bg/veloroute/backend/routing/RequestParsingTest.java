package bg.veloroute.backend.routing;

import bg.veloroute.core.routing.Hilliness;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequestParsingTest {

    private static final LatLon A = new LatLon(42.69, 23.32);
    private static final LatLon B = new LatLon(42.70, 23.33);

    @Test
    void parsesLatLon() {
        assertEquals(new LatLon(42.6977, 23.3219), LatLon.parse(" 42.6977, 23.3219 "));
    }

    @Test
    void rejectsBadLatLon() {
        assertThrows(IllegalArgumentException.class, () -> LatLon.parse("42.69"));
        assertThrows(IllegalArgumentException.class, () -> LatLon.parse("north,east"));
        assertThrows(IllegalArgumentException.class, () -> LatLon.parse("95,23"));
        assertThrows(IllegalArgumentException.class, () -> LatLon.parse("NaN,23"));
    }

    @Test
    void bikeTypesIgnoreCase() {
        assertEquals(BikeType.CITY, BikeType.parse("city"));
        assertEquals(BikeType.CARGO, BikeType.parse("CARGO"));
        assertThrows(IllegalArgumentException.class, () -> BikeType.parse("tandem"));
    }

    @Test
    void hillinessNamesAsInTheConsole() {
        assertEquals(Hilliness.FLAT, HillinessParam.parse("flat"));
        assertEquals(Hilliness.SOME_HILLS, HillinessParam.parse("some"));
        assertEquals(Hilliness.HILLY, HillinessParam.parse("Hilly"));
        assertEquals("some", HillinessParam.apiName(Hilliness.SOME_HILLS));
        assertThrows(IllegalArgumentException.class, () -> HillinessParam.parse("steep"));
    }

    @Test
    void tripModeFollowsTheGivenPoints() {
        assertEquals(TripMode.A_TO_B, trip(B, null).mode());
        assertEquals(TripMode.ROUND_TRIP, trip(null, B).mode());
        assertEquals(TripMode.LOOP, trip(null, null).mode());
        assertThrows(IllegalArgumentException.class, () -> trip(B, B));
    }

    @Test
    void tripLengthMustBeSensible() {
        assertThrows(IllegalArgumentException.class, () -> new TripRequest(A, null, null, 0, Hilliness.FLAT, BikeType.CITY, true));
        assertThrows(IllegalArgumentException.class, () -> new TripRequest(A, null, null, 301, Hilliness.FLAT, BikeType.CITY, true));
    }

    private static TripRequest trip(LatLon to, LatLon stop) {
        return new TripRequest(A, to, stop, 10, Hilliness.FLAT, BikeType.CITY, true);
    }
}
