package campusevent;

/**
 * A team inside a team-based event.
 * Members join with a short team code (e.g. T-A7K3).
 */
public class Team {
    private int id;
    private int bookingId;
    private String code;        // e.g. "T-A7K3"
    private String teamName;
    private String captainEmail;   // creator of the team
    private String captainName;
    private int maxSize;

    public Team(int id, int bookingId, String code, String teamName,
                String captainEmail, String captainName, int maxSize) {
        this.id = id;
        this.bookingId = bookingId;
        this.code = code;
        this.teamName = teamName;
        this.captainEmail = captainEmail;
        this.captainName = captainName;
        this.maxSize = maxSize;
    }

    public int getId() { return id; }
    public int getBookingId() { return bookingId; }
    public String getCode() { return code; }
    public String getTeamName() { return teamName; }
    public String getCaptainEmail() { return captainEmail; }
    public String getCaptainName() { return captainName; }
    public int getMaxSize() { return maxSize; }

    /** File format: TEAM,id,bookingId,code,teamName,captainEmail,captainName,maxSize */
    public String toFileString() {
        return "TEAM," + id + "," + bookingId + "," + code + "," + teamName.replace(",", ";")
             + "," + captainEmail + "," + captainName.replace(",", ";") + "," + maxSize;
    }
}
