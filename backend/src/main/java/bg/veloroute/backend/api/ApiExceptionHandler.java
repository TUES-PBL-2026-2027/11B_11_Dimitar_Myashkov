package bg.veloroute.backend.api;

import bg.veloroute.backend.auth.EmailTakenException;
import bg.veloroute.backend.auth.InvalidLoginException;
import bg.veloroute.backend.auth.UsernameTakenException;
import bg.veloroute.backend.graph.GraphNotReadyException;
import bg.veloroute.backend.obstacle.ObstacleExceptions;
import bg.veloroute.backend.preset.PresetNotFoundException;
import bg.veloroute.backend.routing.NoRouteException;
import bg.veloroute.backend.routing.OutsideMapException;
import bg.veloroute.backend.saved.SavedRouteNotFoundException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Map;
import java.util.TreeMap;

/** Errors as RFC 9457 problem details ({@code application/problem+json}). */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(NoRouteException.class)
    ProblemDetail noRoute(NoRouteException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("No route");
        if (e.pushingWouldHelp()) {
            problem.setProperty("hint", "Allow pushing the bike for short stretches (pushing=true); "
                    + "a route over a footway may exist.");
        }
        return problem;
    }

    @ExceptionHandler(OutsideMapException.class)
    ProblemDetail outsideMap(OutsideMapException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("Outside the map");
        return problem;
    }

    @ExceptionHandler(GraphNotReadyException.class)
    ResponseEntity<ProblemDetail> notReady(GraphNotReadyException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        problem.setTitle("Road graph not loaded");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header(HttpHeaders.RETRY_AFTER, "10").body(problem);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badArgument(IllegalArgumentException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        problem.setTitle("Bad request");
        return problem;
    }

    @ExceptionHandler({UsernameTakenException.class, EmailTakenException.class})
    ProblemDetail taken(RuntimeException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Already registered");
        return problem;
    }

    @ExceptionHandler({SavedRouteNotFoundException.class, PresetNotFoundException.class,
            ObstacleExceptions.NotFound.class})
    ProblemDetail notFound(RuntimeException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Not found");
        return problem;
    }

    @ExceptionHandler(ObstacleExceptions.TooManyReports.class)
    ProblemDetail tooMany(ObstacleExceptions.TooManyReports e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        problem.setTitle("Too many reports");
        return problem;
    }

    @ExceptionHandler(ObstacleExceptions.Conflict.class)
    ProblemDetail conflict(ObstacleExceptions.Conflict e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Not possible now");
        return problem;
    }

    @ExceptionHandler(ObstacleExceptions.NotModerator.class)
    ProblemDetail notModerator(ObstacleExceptions.NotModerator e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        problem.setTitle("Moderators only");
        return problem;
    }

    @ExceptionHandler(InvalidLoginException.class)
    ProblemDetail invalidLogin(InvalidLoginException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
        problem.setTitle("Not signed in");
        return problem;
    }

    /** Bean validation of request bodies: one message per invalid field. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Some fields are invalid.");
        problem.setTitle("Invalid request");
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }
}
