package campusevent;

/** Thrown when a wrong team code is entered, or a user tries to join a team twice. */
public class InvalidTeamCodeException extends CampusEventException {
    public InvalidTeamCodeException(String message) {
        super(message);
    }
}
