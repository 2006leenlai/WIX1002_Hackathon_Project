package campusevent;

/**
 * All data of the system stored in PLAIN ARRAYS with integer counters.
 * No Java Collections (ArrayList, HashMap, ...) are used anywhere.
 */
public class DataStore {
    public static final int MAX = 500;

    // plain arrays + counters (FOP requirement)
    private Venue[] venues = new Venue[MAX];
    private int venueCount = 0;

    private Booking[] bookings = new Booking[MAX];
    private int bookingCount = 0;

    private Participation[] participations = new Participation[MAX];
    private int participationCount = 0;

    private LeaveRequest[] leaveRequests = new LeaveRequest[MAX];
    private int leaveRequestCount = 0;

    private ChatMessage[] chats = new ChatMessage[MAX * 4];
    private int chatCount = 0;

    private Broadcast[] broadcasts = new Broadcast[MAX];
    private int broadcastCount = 0;

    private User[] users = new User[MAX];
    private int userCount = 0;

    // ------- generic array operations with counters -------

    public void addVenue(Venue v)   { venues[venueCount++] = v; }
    public void addBooking(Booking b) { bookings[bookingCount++] = b; }
    public void addParticipation(Participation p) { participations[participationCount++] = p; }
    public void addLeaveRequest(LeaveRequest r) { leaveRequests[leaveRequestCount++] = r; }
    public void addChat(ChatMessage c) { chats[chatCount++] = c; }
    public void addBroadcast(Broadcast b) { broadcasts[broadcastCount++] = b; }
    public void addUser(User u)     { users[userCount++] = u; }

    /**
     * Removes an element from an object array by shifting left and
     * decrementing the counter — the FOP-approved replacement for ArrayList.remove().
     */
    private void removeAtIndex(Object[] arr, int count, int index) {
        for (int i = index; i < count - 1; i++) {
            arr[i] = arr[i + 1];
        }
        arr[count - 1] = null;
    }

    public boolean removeParticipation(String email, int bookingId) {
        for (int i = 0; i < participationCount; i++) {
            Participation p = participations[i];
            if (p.getEmail().equals(email) && p.getBookingId() == bookingId) {
                removeAtIndex(participations, participationCount, i);
                participationCount--;
                return true;
            }
        }
        return false;
    }

    // ------- getters exposing the raw arrays and counters -------

    public Venue[] getVenues() { return venues; }
    public int getVenueCount() { return venueCount; }
    public Booking[] getBookings() { return bookings; }
    public int getBookingCount() { return bookingCount; }
    public Participation[] getParticipations() { return participations; }
    public int getParticipationCount() { return participationCount; }
    public LeaveRequest[] getLeaveRequests() { return leaveRequests; }
    public int getLeaveRequestCount() { return leaveRequestCount; }
    public ChatMessage[] getChats() { return chats; }
    public int getChatCount() { return chatCount; }
    public Broadcast[] getBroadcasts() { return broadcasts; }
    public int getBroadcastCount() { return broadcastCount; }
    public User[] getUsers() { return users; }
    public int getUserCount() { return userCount; }

    // ------- finders -------

    public Venue findVenue(int id) throws NotFoundException {
        for (int i = 0; i < venueCount; i++) {
            if (venues[i].getId() == id) return venues[i];
        }
        throw new NotFoundException("Venue", String.valueOf(id));
    }

    public Booking findBooking(int id) throws NotFoundException {
        for (int i = 0; i < bookingCount; i++) {
            if (bookings[i].getId() == id) return bookings[i];
        }
        throw new NotFoundException("Booking", String.valueOf(id));
    }

    public int countParticipations(int bookingId) {
        int n = 0;
        for (int i = 0; i < participationCount; i++) {
            if (participations[i].getBookingId() == bookingId) n++;
        }
        return n;
    }

    public boolean isParticipating(String email, int bookingId) {
        for (int i = 0; i < participationCount; i++) {
            if (participations[i].getEmail().equals(email) && participations[i].getBookingId() == bookingId) return true;
        }
        return false;
    }

    public int nextVenueId()   { return venueCount == 0 ? 1 : venues[venueCount - 1].getId() + 1; }
    public int nextBookingId() { int m = 0; for (int i = 0; i < bookingCount; i++) m = Math.max(m, bookings[i].getId()); return m + 1; }
    public int nextLeaveId()   { int m = 0; for (int i = 0; i < leaveRequestCount; i++) m = Math.max(m, leaveRequests[i].getId()); return m + 1; }
}
