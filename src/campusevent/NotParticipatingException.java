package campusevent;

/** Thrown when a student who is not attending an event tries to leave it. */
public class NotParticipatingException extends CampusEventException {
    public NotParticipatingException(String email, String eventName) {
        super(email + " is not participating in \"" + eventName + "\", so they cannot leave it.");
    }
}
