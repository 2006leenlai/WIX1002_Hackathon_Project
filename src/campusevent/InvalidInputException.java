package campusevent;

/** Thrown when input fails validation (empty names, negative numbers, bad emails). */
public class InvalidInputException extends CampusEventException {
    public InvalidInputException(String message) {
        super(message);
    }
}
