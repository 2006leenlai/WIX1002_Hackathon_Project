package campusevent;

/**
 * A broadcast announcement created when the admin approves an event.
 */
public class Broadcast {
    private String text;
    private long at;
    private int bookingId;

    public Broadcast(String text, long at, int bookingId) {
        this.text = text;
        this.at = at;
        this.bookingId = bookingId;
    }

    public String getText() { return text; }
    public long getAt() { return at; }
    public int getBookingId() { return bookingId; }

    /** File format: BROADCAST,text,at,bookingId */
    public String toFileString() {
        return "BROADCAST," + text.replace(",", ";") + "," + at + "," + bookingId;
    }
}
