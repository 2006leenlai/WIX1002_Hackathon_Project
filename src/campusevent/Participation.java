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

    /** File format: PARTICIPATION,email,bookingId,name,course,joinedAt,reminded */
    public String toFileString() {
        return "PARTICIPATION," + email + "," + bookingId + "," + name + "," + course.replace(",", ";") + "," + joinedAt + "," + reminded;
    }
}
