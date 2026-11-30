package campusevent;

/** Thrown when the participant limit of an event is already full. */
public class EventFullException extends CampusEventException {
    public EventFullException(String eventName, int limit) {
        super("Sorry, we are full! \"" + eventName + "\" has reached its limit of " + limit + " participants.");
    }
}
