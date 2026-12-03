package campusevent;

/**
 * One student's participation in an approved event.
 */
public class Participation {
    private String email;
    private int bookingId;
    private String name;
    private String course;
    private long joinedAt;
    private boolean reminded;
    private String paymentStatus = "";   // "" | pending | submitted | paid | rejected
    private String paymentNote = "";     // receipt reference number
    private String receipt = "";         // uploads/ path
    private long paymentRejectedAt = 0;

    public Participation(String email, int bookingId, String name, String course, long joinedAt, boolean reminded) {
        this.email = email;
        this.bookingId = bookingId;
        this.name = name;
        this.course = course;
        this.joinedAt = joinedAt;
        this.reminded = reminded;
    }

    public String getEmail() { return email; }
    public int getBookingId() { return bookingId; }
    public String getName() { return name; }
    public String getCourse() { return course; }
    public long getJoinedAt() { return joinedAt; }
    public boolean isReminded() { return reminded; }
    public void setReminded(boolean reminded) { this.reminded = reminded; }
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String s) { this.paymentStatus = s; }
    public String getPaymentNote() { return paymentNote; }
    public void setPaymentNote(String n) { this.paymentNote = n; }
    public String getReceipt() { return receipt; }
    public void setReceipt(String r) { this.receipt = r; }
    public long getPaymentRejectedAt() { return paymentRejectedAt; }
    public void setPaymentRejectedAt(long t) { this.paymentRejectedAt = t; }

    /** File format: PARTICIPATION,email,bookingId,name,course,joinedAt,reminded,paymentStatus,paymentNote,receipt,paymentRejectedAt */
    public String toFileString() {
        return "PARTICIPATION," + email + "," + bookingId + "," + name + "," + course.replace(",", ";") + "," + joinedAt + "," + reminded
             + "," + paymentStatus + "," + paymentNote.replace(",", ";") + "," + receipt.replace(",", ";") + "," + paymentRejectedAt;
    }
}
