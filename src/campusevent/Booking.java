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
    private boolean teamEvent = false;   // true when participants join as teams
    private int teamSize = 0;            // max members per team

    // event participation fee (optional, set by organizer at booking time)
    private boolean paymentRequired = false;
    private double fee = 0;
    private String paymentInfo = "";

    // venue rental payment (optional, set by admin on the venue)
    private boolean rentRequired = false;
    private double rentFee = 0;
    private String rentInfo = "";
    private String rentStatus = "";      // "" | pending | submitted | paid | rejected
    private String rentNote = "";        // receipt reference number
    private String rentReceipt = "";     // uploads/ path to the receipt image
    private long rentRejectedAt = 0;     // when a receipt was rejected (24h rule)
    private int rentAttempts = 0;        // max 2 submissions (original + 1 retry)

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
    public boolean isTeamEvent() { return teamEvent; }
    public void setTeamEvent(boolean t) { this.teamEvent = t; }
    public int getTeamSize() { return teamSize; }
    public void setTeamSize(int s) { this.teamSize = s; }
    public boolean isPaymentRequired() { return paymentRequired; }
    public void setPaymentRequired(boolean p) { this.paymentRequired = p; }
    public double getFee() { return fee; }
    public void setFee(double f) { this.fee = f; }
    public String getPaymentInfo() { return paymentInfo; }
    public void setPaymentInfo(String i) { this.paymentInfo = i; }
    public boolean isRentRequired() { return rentRequired; }
    public void setRentRequired(boolean r) { this.rentRequired = r; }
    public double getRentFee() { return rentFee; }
    public void setRentFee(double f) { this.rentFee = f; }
    public String getRentInfo() { return rentInfo; }
    public void setRentInfo(String i) { this.rentInfo = i; }
    public String getRentStatus() { return rentStatus; }
    public void setRentStatus(String s) { this.rentStatus = s; }
    public String getRentNote() { return rentNote; }
    public void setRentNote(String n) { this.rentNote = n; }
    public String getRentReceipt() { return rentReceipt; }
    public void setRentReceipt(String r) { this.rentReceipt = r; }
    public long getRentRejectedAt() { return rentRejectedAt; }
    public void setRentRejectedAt(long t) { this.rentRejectedAt = t; }
    public int getRentAttempts() { return rentAttempts; }
    public void setRentAttempts(int a) { this.rentAttempts = a; }

    public void setStatus(String status) { this.status = status; }

    /** Used by edit booking: update the editable details. */
    public void setEventDetails(String eventName, String activity, int paxLimit,
                                String organizer, String contact, String reason) {
        this.eventName = eventName;
        this.activity = activity;
        this.headcount = paxLimit;
        this.paxLimit = paxLimit;
        this.organizer = organizer;
        this.contact = contact;
        this.reason = reason;
    }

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
             + status + "," + createdAt + "," + (poster == null ? "" : poster)
             + "," + teamEvent + "," + teamSize
             + "," + paymentRequired + "," + fee + "," + paymentInfo.replace(",", ";")
             + "," + rentRequired + "," + rentFee + "," + rentInfo.replace(",", ";")
             + "," + rentStatus + "," + rentNote.replace(",", ";") + "," + rentReceipt.replace(",", ";")
             + "," + rentRejectedAt + "," + rentAttempts;
    }
}
