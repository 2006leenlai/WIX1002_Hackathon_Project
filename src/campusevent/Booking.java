package campusevent;

/**
 * A booking request for a venue. Status flow: PENDING -> APPROVED / REJECTED.
 */
public class Booking {
    public static final String PENDING  = "Pending";
    public static final String APPROVED = "Approved";
    public static final String REJECTED = "Rejected";

    private int id;
    private int venueId;
    private String date;       // YYYY-MM-DD
    private String slot;       // e.g. 10:00-12:00
    private String eventName;
    private String activity;
    private int headcount;
    private int paxLimit;      // participant limit for joining students
    private String organizer;
    private String contact;    // contact number of the person booking
    private String requesterEmail;
    private String reason;
    private String status;
    private long createdAt;
    private String poster;     // path to the uploaded event picture (e.g. uploads/poster-1-...png), may be null

    public Booking(int id, int venueId, String date, String slot, String eventName,
                   String activity, int headcount, int paxLimit, String organizer,
                   String contact, String requesterEmail, String reason, String status, long createdAt) {
        this.id = id;
        this.venueId = venueId;
        this.date = date;
        this.slot = slot;
        this.eventName = eventName;
        this.activity = activity;
        this.headcount = headcount;
        this.paxLimit = paxLimit;
        this.organizer = organizer;
        this.contact = contact;
        this.requesterEmail = requesterEmail;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
        this.poster = "";
    }

    public int getId() { return id; }
    public int getVenueId() { return venueId; }
    public String getDate() { return date; }
    public String getSlot() { return slot; }
    public String getEventName() { return eventName; }
    public String getActivity() { return activity; }
    public int getHeadcount() { return headcount; }
    public int getPaxLimit() { return paxLimit; }
    public String getOrganizer() { return organizer; }
    public String getContact() { return contact; }
    public String getRequesterEmail() { return requesterEmail; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public long getCreatedAt() { return createdAt; }
    public String getPoster() { return poster == null ? "" : poster; }
    public void setPoster(String poster) { this.poster = poster; }

    public void setStatus(String status) { this.status = status; }

    public boolean clashesWith(Booking other) {
        return other.venueId == this.venueId
            && other.date.equals(this.date)
            && other.slot.equals(this.slot);
    }

    /** File format: BOOKING,id,venueId,date,slot,eventName,activity,headcount,paxLimit,organizer,contact,requesterEmail,reason,status,createdAt */
    public String toFileString() {
        return "BOOKING," + id + "," + venueId + "," + date + "," + slot + ","
             + eventName + "," + activity + "," + headcount + "," + paxLimit + ","
             + organizer + "," + contact + "," + requesterEmail + "," + reason.replace(",", ";") + ","
             + status + "," + createdAt + "," + (poster == null ? "" : poster);
    }
}
