package campusevent;

/** Thrown when a booking clashes with an approved booking on the same venue, date and slot. */
public class SlotTakenException extends CampusEventException {
    public SlotTakenException(String venueName, String date, String slot) {
        super("The slot " + slot + " on " + date + " at " + venueName + " is already booked.");
    }
}
