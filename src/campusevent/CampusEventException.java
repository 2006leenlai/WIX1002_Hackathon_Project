package campusevent;

/**
 * Parent of all custom exceptions in the system.
 * Thrown when a business rule of CampusEvent is violated.
 */
public class CampusEventException extends Exception {
    public CampusEventException(String message) {
        super(message);
    }
}
