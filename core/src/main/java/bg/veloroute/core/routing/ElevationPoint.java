package bg.veloroute.core.routing;

/**
 * One point of the elevation chart.
 *
 * @param distanceM  distance from the start of the route
 * @param elevationM elevation at that point
 */
public record ElevationPoint(double distanceM, double elevationM) {
}
