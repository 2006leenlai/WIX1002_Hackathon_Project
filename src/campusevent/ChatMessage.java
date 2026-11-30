package campusevent;

/**
 * A chat message attached to a booking (student <-> admin conversation).
 */
public class ChatMessage {
    private int bookingId;
    private String from;   // "student" or "admin"
    private String text;
    private long at;

    public ChatMessage(int bookingId, String from, String text, long at) {
        this.bookingId = bookingId;
        this.from = from;
        this.text = text;
        this.at = at;
    }

    public int getBookingId() { return bookingId; }
    public String getFrom() { return from; }
    public String getText() { return text; }
    public long getAt() { return at; }

    /** File format: CHAT,bookingId,from,text,at */
    public String toFileString() {
        return "CHAT," + bookingId + "," + from + "," + text.replace(",", ";") + "," + at;
    }
}
