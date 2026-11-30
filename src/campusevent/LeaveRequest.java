package campusevent;

/**
 * A student's request to leave an event; needs organizer approval.
 */
public class LeaveRequest {
    public static final String PENDING  = "pending";
    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";

    private int id;
    private int bookingId;
    private String email;
    private String name;
    private String reason;
    private String status;
    private long createdAt;

    public LeaveRequest(int id, int bookingId, String email, String name, String reason, String status, long createdAt) {
        this.id = id;
        this.bookingId = bookingId;
        this.email = email;
        this.name = name;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
    }

    public int getId() { return id; }
    public int getBookingId() { return bookingId; }
    public String getEmail() { return email; }
    public String getName() { return name; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public long getCreatedAt() { return createdAt; }

    public void setStatus(String status) { this.status = status; }

    /** File format: LEAVEREQ,id,bookingId,email,name,reason,status,createdAt */
    public String toFileString() {
        return "LEAVEREQ," + id + "," + bookingId + "," + email + "," + name + "," + reason.replace(",", ";") + "," + status + "," + createdAt;
    }
}
