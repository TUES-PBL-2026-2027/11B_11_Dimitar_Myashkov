package bg.veloroute.core.routing;

/**
 * Summary numbers of a route; the input of the difficulty score.
 *
 * @param distanceM      length in metres
 * @param ascentM        total climb in metres
 * @param descentM       total descent in metres
 * @param maxGrade       steepest climb, percent
 * @param unevenShare    share of length on non-asphalt surfaces, 0…1
 * @param bikeInfraShare share of length on bike lanes, cycleways and park paths, 0…1
 */
public record RouteStats(double distanceM,
                         double ascentM,
                         double descentM,
                         double maxGrade,
                         double unevenShare,
                         double bikeInfraShare) {
}
