package campusevent;

/** Thrown when a record (venue, booking, user...) cannot be found by id or key. */
public class NotFoundException extends CampusEventException {
    public NotFoundException(String what, String key) {
        super(what + " not found: " + key);
    }
}
