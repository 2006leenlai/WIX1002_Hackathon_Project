package campusevent;

/** A university venue that can host events. */
public class Venue {
    private int id;
    private String name;
    private int capacity;
    private String facilities;
    private String[] activities;   // plain array, no Collections
    private int activityCount;

    public Venue(int id, String name, int capacity, String facilities, String[] activities, int activityCount) {
        this.id = id;
        this.name = name;
        this.capacity = capacity;
        this.facilities = facilities;
        this.activities = activities;
        this.activityCount = activityCount;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public int getCapacity() { return capacity; }
    public String getFacilities() { return facilities; }
    public String[] getActivities() { return activities; }
    public int getActivityCount() { return activityCount; }

    public boolean supportsActivity(String activity) {
        for (int i = 0; i < activityCount; i++) {
            if (activities[i].equalsIgnoreCase(activity)) return true;
        }
        return false;
    }

    /** File format: VENUE,id,name,capacity,facilities,act1|act2|act3 */
    public String toFileString() {
        StringBuilder sb = new StringBuilder();
        sb.append("VENUE,").append(id).append(",").append(name).append(",").append(capacity)
          .append(",").append(facilities).append(",");
        for (int i = 0; i < activityCount; i++) {
            sb.append(activities[i]);
            if (i < activityCount - 1) sb.append("|");
        }
        return sb.toString();
    }
}
