package campusevent;

/** A university venue that can host events. */
public class Venue {
    private int id;
    private String name;
    private int capacity;
    private String facilities;
    private String[] activities;   // plain array, no Collections
    private int activityCount;
    private String[] availableSlots = new String[10];  // admin-restricted slots (empty = all allowed)
    private int slotCount = 0;
    private boolean rentRequired = false;  // venue charges rent
    private double rentFee = 0;
    private String rentInfo = "";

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

    public String[] getAvailableSlots() { return availableSlots; }
    public int getSlotCount() { return slotCount; }
    public boolean hasSlotRestriction() { return slotCount > 0; }
    public boolean allowsSlot(String slot) {
        if (slotCount == 0) return true;
        for (int i = 0; i < slotCount; i++) if (availableSlots[i].equals(slot)) return true;
        return false;
    }
    public void setSlots(String[] slots) {
        slotCount = 0;
        for (int i = 0; i < slots.length && slotCount < availableSlots.length; i++) {
            if (!slots[i].trim().isEmpty()) availableSlots[slotCount++] = slots[i].trim();
        }
    }
    public boolean isRentRequired() { return rentRequired; }
    public double getRentFee() { return rentFee; }
    public String getRentInfo() { return rentInfo; }
    public void setRent(boolean r, double f, String info) {
        rentRequired = r; rentFee = f; rentInfo = info == null ? "" : info;
    }

    public boolean supportsActivity(String activity) {
        for (int i = 0; i < activityCount; i++) {
            if (activities[i].equalsIgnoreCase(activity)) return true;
        }
        return false;
    }

    /** File format: VENUE,id,name,capacity,facilities,act1|act2|act3 */
    public String toFileString() {
        StringBuilder sb = new StringBuilder();
        sb.append("VENUE,").append(id).append(",").append(name.replace(",", ";")).append(",").append(capacity)
          .append(",").append(facilities.replace(",", ";")).append(",");
        for (int i = 0; i < activityCount; i++) {
            sb.append(activities[i]);
            if (i < activityCount - 1) sb.append("|");
        }
        sb.append(",");
        for (int i = 0; i < slotCount; i++) {
            sb.append(availableSlots[i]);
            if (i < slotCount - 1) sb.append("|");
        }
        sb.append(",").append(rentRequired).append(",").append(rentFee).append(",").append(rentInfo.replace(",", ";"));
        return sb.toString();
    }
}
