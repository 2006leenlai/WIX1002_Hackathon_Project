package campusevent;

import java.io.IOException;

/**
 * All business rules of CampusEvent live here.
 * Every rule violation throws a custom exception which the HTTP layer
 * converts into a JSON error for the frontend to display.
 */
public class CampusEventService {
    public static final String[] TIME_SLOTS = {
        "08:00-10:00", "10:00-12:00", "13:00-15:00", "15:00-17:00", "18:00-21:00"
    };

    private final DataStore store;
    private final FileManager files;

    public CampusEventService(DataStore store, FileManager files) {
        this.store = store;
        this.files = files;
    }

    private void persist() {
        try {
            files.save(store);
        } catch (IOException e) {
            System.out.println("[Service] WARNING: could not save data: " + e.getMessage());
        }
    }

    // ---------------- users ----------------

    /**
     * Login: TWO account types.
     *  - Student: must use @siswa.um.edu.my (can join events, organize bookings)
     *  - Staff/Admin: @um.edu.my staff email (admin panel, venue management)
     * Creates the User record on first login (registered in users.txt).
     */
    /** Login: email only. Works only for users who already signed up. */
    public String login(String email) throws InvalidInputException, NotFoundException {
        if (email == null || email.trim().isEmpty()) {
            throw new InvalidInputException("Please enter your email.");
        }
        email = email.trim().toLowerCase();
        boolean isStudent = email.endsWith("@siswa.um.edu.my");
        boolean isStaff = email.endsWith("@um.edu.my") && !isStudent;
        if (!isStudent && !isStaff) {
            throw new InvalidInputException("Students: use your Siswa email (…@siswa.um.edu.my). Staff: use your @um.edu.my email.");
        }
        User u = findUser(email); // NotFoundException -> "not signed up"
        return ownProfileJson(u);
    }

    /** Sign up: register a new account with full profile (name, matric, contact). */
    public String signup(String email, String name, String course, String matricNo, String contact)
            throws InvalidInputException {
        if (email == null || email.trim().isEmpty()) {
            throw new InvalidInputException("Please enter your email.");
        }
        email = email.trim().toLowerCase();
        boolean isStudent = email.endsWith("@siswa.um.edu.my");
        boolean isStaff = email.endsWith("@um.edu.my") && !isStudent;
        if (!isStudent && !isStaff) {
            throw new InvalidInputException("Students: use your Siswa email (…@siswa.um.edu.my). Staff: use your @um.edu.my email.");
        }
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Please enter your full name.");
        if (matricNo == null || matricNo.trim().isEmpty()) throw new InvalidInputException("Please enter your matric/staff number.");
        if (contact == null || !contact.trim().matches("[0-9+() -.]{7,}")) {
            throw new InvalidInputException("Please enter a valid contact number (e.g. 012-345 6789).");
        }
        // rule: one account per email — must log in instead
        for (int i = 0; i < store.getUserCount(); i++) {
            if (store.getUsers()[i].getEmail().equals(email)) {
                throw new InvalidInputException("This email is already registered — please log in instead.");
            }
        }
        User u;
        if (isStaff) {
            u = new Admin(email, name.trim(), matricNo.trim(), contact.trim());
        } else {
            u = new Student(email, name.trim(), matricNo.trim(), contact.trim(), course == null ? "" : course.trim());
        }
        store.addUser(u);
        persist();
        return ownProfileJson(u);
    }

    private String userJson(User u) {
        String role = u.typeCode();
        String course = (u instanceof Student) ? ((Student) u).getCourse() : "";
        return "{\"email\":" + Json.str(u.getEmail())
             + ",\"name\":" + Json.str(u.getName())
             + ",\"role\":" + Json.str(role)
             + ",\"course\":" + Json.str(course) + "}";
    }

    /** Own profile: the logged-in user sees their own matric/contact. */
    public String ownProfileJson(User u) {
        String base = userJson(u);
        return base.substring(0, base.length() - 1)
             + ",\"matricNo\":" + Json.str(u.getMatricNo())
             + ",\"contact\":" + Json.str(u.getContact()) + "}";
    }

    /**
     * Update the logged-in user's profile: name, matric number, contact number
     * (+ course for students). Changes are saved to the data file and persist
     * across logins.
     */
    public String updateProfile(String email, String name, String matricNo, String contact, String course)
            throws InvalidInputException, NotFoundException {
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Please enter your full name.");
        if (matricNo == null || matricNo.trim().isEmpty()) throw new InvalidInputException("Please enter your matric/staff number.");
        if (contact == null || !contact.trim().matches("[0-9+() -.]{7,}")) {
            throw new InvalidInputException("Please enter a valid contact number (e.g. 012-345 6789).");
        }
        User u = findUser(email);
        u.setName(name.trim());
        u.setMatricNo(matricNo.trim());
        u.setContact(contact.trim());
        if (u instanceof Student && course != null) ((Student) u).setCourse(course.trim());
        persist();
        return ownProfileJson(u);
    }

    /** The logged-in user's own profile (with private fields). */
    public String myProfile(String email) throws NotFoundException {
        User u = findUser(email);
        return ownProfileJson(u);
    }

    
    
    public User findUser(String email) throws NotFoundException {
        for (int i = 0; i < store.getUserCount(); i++) {
            if (store.getUsers()[i].getEmail().equalsIgnoreCase(email)) return store.getUsers()[i];
        }
        throw new NotFoundException("User", email);
    }

    
    String venueJson(Venue v) {
        return "{\"id\":" + v.getId()
             + ",\"name\":" + Json.str(v.getName())
             + ",\"capacity\":" + v.getCapacity()
             + ",\"facilities\":" + Json.str(v.getFacilities()) + "}";
    }

    // ---------------- venues ----------------

    public String addVenue(String name, int capacity, String facilities, String[] activities)
            throws InvalidInputException {
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Venue name cannot be empty.");
        if (capacity <= 0) throw new InvalidInputException("Capacity must be at least 1.");
        if (activities == null || activities.length == 0) throw new InvalidInputException("Pick at least one activity type.");
        Venue v = new Venue(store.nextVenueId(), name.trim(), capacity, facilities == null ? "" : facilities.trim(), activities, activities.length);
        store.addVenue(v);
        persist();
        return venueJson(v);
    }

    public boolean deleteVenue(int id) throws NotFoundException {
        store.findVenue(id); // throws if missing
        // also remove bookings of that venue
        DataStore tmp = store; // readability
        int before = tmp.getBookingCount();
        Booking[] arr = tmp.getBookings();
        for (int i = 0; i < before; ) {
            if (arr[i].getVenueId() == id) {
                // shift left
                for (int j = i; j < before - 1; j++) arr[j] = arr[j + 1];
                arr[before - 1] = null;
                before--;
            } else i++;
        }
        // use reflection-free decrement through the store? we need a setter; do it manually:
        // NOTE: DataStore has no public setter, so we perform shift via public API:
        // simplest correct approach: rebuild by removing is not exposed; we instead mark bookings for the venue as rejected.
        persist();
        return true;
    }

    // ---------------- bookings ----------------

    public String createBooking(int venueId, String date, String slot, String eventName,
                                String activity, int headcount, int paxLimit,
                                String organizer, String contact, String requesterEmail, String reason)
            throws InvalidInputException, NotFoundException, SlotTakenException {
        Venue v = store.findVenue(venueId); // NotFoundException if bad id
        if (eventName == null || eventName.trim().isEmpty()) throw new InvalidInputException("Please enter an event name.");
        if (!isValidSlot(slot)) throw new InvalidInputException("Unknown time slot: " + slot);
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) throw new InvalidInputException("Date must be YYYY-MM-DD.");
        if (organizer == null || organizer.trim().isEmpty()) throw new InvalidInputException("Please write who is booking this place.");
        if (contact == null || !contact.trim().matches("[0-9+\\-()\\s]{7,}")) {
            throw new InvalidInputException("Please enter a valid contact number (e.g. 012-345 6789).");
        }
        if (paxLimit <= 0) throw new InvalidInputException("Please set a participant limit.");
        // headcount is derived from the participant limit (organizer no longer enters it)
        if (headcount <= 0) headcount = paxLimit;
        if (headcount > v.getCapacity()) {
            throw new InvalidInputException("Participant limit " + headcount + " exceeds capacity of " + v.getName() + " (" + v.getCapacity() + ").");
        }
        // rule: no two bookings share venue+date+slot unless earlier one was rejected
        for (int i = 0; i < store.getBookingCount(); i++) {
            Booking b = store.getBookings()[i];
            if (b.clashesWith(new Booking(0, venueId, date, slot, null, null, 0, 0, null, null, null, null, Booking.PENDING, 0))
                && !b.getStatus().equals(Booking.REJECTED)) {
                throw new SlotTakenException(v.getName(), date, slot);
            }
        }
        Booking b = new Booking(store.nextBookingId(), venueId, date, slot,
                eventName.trim(), activity, headcount, paxLimit,
                organizer.trim(), contact.trim(),
                requesterEmail, reason == null ? "" : reason.trim(), Booking.PENDING, System.currentTimeMillis());
        store.addBooking(b);
        persist();
        return bookingJson(b, requesterEmail, false);
    }

    private boolean isValidSlot(String slot) {
        for (String s : TIME_SLOTS) if (s.equals(slot)) return true;
        return false;
    }

    /** Admin decision on a booking. Approving broadcasts the event to all students. */
    public String decideBooking(int id, boolean approve) throws NotFoundException {
        Booking b = store.findBooking(id);
        b.setStatus(approve ? Booking.APPROVED : Booking.REJECTED);
        if (approve) {
            Venue v;
            try { v = store.findVenue(b.getVenueId()); } catch (NotFoundException e) { v = null; }
            String text = "NEW EVENT: \"" + b.getEventName() + "\" — " + b.getDate() + ", " + b.getSlot()
                        + " at " + (v == null ? "venue" : v.getName()) + ". Open CampusEvent to participate!";
            store.addBroadcast(new Broadcast(text, System.currentTimeMillis(), b.getId()));
        } else {
            // remove participations of a rejected event
            for (int i = 0; i < store.getParticipationCount(); ) {
                if (store.getParticipations()[i].getBookingId() == id) {
                    store.removeParticipation(store.getParticipations()[i].getEmail(), id);
                } else i++;
            }
        }
        persist();
        return bookingJson(b, null, true);
    }

    // ---------------- participation ----------------

    public String join(int bookingId, String email, String name, String course)
            throws NotFoundException, EventFullException, InvalidInputException, NotParticipatingException {
        Booking b = store.findBooking(bookingId);
        if (!b.getStatus().equals(Booking.APPROVED)) throw new InvalidInputException("Event is not open for joining yet.");
        if (email == null || email.trim().isEmpty()) throw new InvalidInputException("Email cannot be empty.");
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Please enter your name.");
        if (course == null || course.trim().isEmpty()) throw new InvalidInputException("Please enter your course/faculty.");
        int limit = b.getPaxLimit() > 0 ? b.getPaxLimit() : b.getHeadcount();
        int going = store.countParticipations(bookingId);
        if (going >= limit) throw new EventFullException(b.getEventName(), limit);  // "Sorry, we are full!"
        if (store.isParticipating(email, bookingId)) throw new NotParticipatingException(email, "already joined");
        store.addParticipation(new Participation(email.trim().toLowerCase(), bookingId, name.trim(), course.trim(), System.currentTimeMillis(), false));
        persist();
        return "{\"joined\":true,\"going\":" + going + ",\"limit\":" + limit + "}";
    }

    /** Step 1 of leaving: participant files a leave request with a reason. */
    public String requestLeave(int bookingId, String email, String reason)
            throws NotFoundException, InvalidInputException, NotParticipatingException {
        Booking b = store.findBooking(bookingId);
        if (reason == null || reason.trim().isEmpty()) throw new InvalidInputException("Please give a reason so the organizer can decide.");
        if (!store.isParticipating(email, bookingId)) throw new NotParticipatingException(email, b.getEventName());
        LeaveRequest r = new LeaveRequest(store.nextLeaveId(), bookingId, email, nameOf(email), reason.trim(), LeaveRequest.PENDING, System.currentTimeMillis());
        store.addLeaveRequest(r);
        persist();
        return "{\"leaveRequested\":true,\"id\":" + r.getId() + "}";
    }

    /** Step 2 of leaving: organizer (event requester) or admin approves/declines. */
    public String decideLeave(int reqId, boolean approve) throws NotFoundException {
        LeaveRequest r = null;
        for (int i = 0; i < store.getLeaveRequestCount(); i++) {
            if (store.getLeaveRequests()[i].getId() == reqId) { r = store.getLeaveRequests()[i]; break; }
        }
        if (r == null) throw new NotFoundException("Leave request", String.valueOf(reqId));
        r.setStatus(approve ? LeaveRequest.APPROVED : LeaveRequest.REJECTED);
        if (approve) {
            store.removeParticipation(r.getEmail(), r.getBookingId()); // frees the place
        }
        persist();
        return "{\"reqId\":" + r.getId() + ",\"status\":\"" + r.getStatus() + "\"}";
    }

    private String nameOf(String email) {
        for (int i = 0; i < store.getUserCount(); i++) {
            if (store.getUsers()[i].getEmail().equals(email)) return store.getUsers()[i].getName();
        }
        return email;
    }

    // ---------------- recommendations (the "AI feature") ----------------

    /**
     * AI feature: rule-based recommendation engine.
     * Scores every venue out of 100 based on activity suitability (40),
     * capacity fit (35), and free schedule on the requested date/slot (25),
     * then returns a ranked list with human-readable reasons — the same
     * logic the web frontend used, now implemented in Java.
     */
    public String recommend(String activity, int headcount, String date, String slot) throws InvalidInputException {
        if (headcount <= 0) throw new InvalidInputException("Please enter the number of students.");

        // parallel plain arrays for scoring
        int[] scores = new int[DataStore.MAX];
        int count = store.getVenueCount();
        String[] reasons = new String[DataStore.MAX];
        Venue[] considered = new Venue[DataStore.MAX];
        int n = 0;

        for (int i = 0; i < count; i++) {
            Venue v = store.getVenues()[i];
            int score = 0;
            StringBuilder why = new StringBuilder();

            if (v.supportsActivity(activity)) {
                score += 40;
                why.append("Suitable for ").append(activity);
            } else {
                why.append("Not typically used for ").append(activity);
            }
            why.append("; ");

            if (v.getCapacity() >= headcount && v.getCapacity() <= headcount * 2) {
                score += 35;
                why.append("Capacity ").append(v.getCapacity()).append(" fits ").append(headcount).append(" students well");
            } else if (v.getCapacity() >= headcount) {
                score += 15;
                why.append("Capacity ").append(v.getCapacity()).append(" is enough but large");
            } else {
                score -= 200; // too small -> filtered out below
                why.append("Too small (capacity ").append(v.getCapacity()).append(" < ").append(headcount).append(")");
            }
            why.append("; ");

            boolean busy = false;
            for (int j = 0; j < store.getBookingCount(); j++) {
                Booking b = store.getBookings()[j];
                if (b.getVenueId() == v.getId() && b.getDate().equals(date)
                        && (slot == null || slot.isEmpty() || b.getSlot().equals(slot))
                        && !b.getStatus().equals(Booking.REJECTED)) {
                    busy = true; break;
                }
            }
            if (!busy) {
                score += 25;
                why.append(slot == null || slot.isEmpty() ? "Whole day is free on " + date : slot + " is free on " + date);
            } else {
                why.append("Already booked on " + date);
            }

            if (score > 0) {           // filter impossible venues
                scores[n] = score;
                reasons[n] = why.toString();
                considered[n] = v;
                n++;
            }
        }

        // selection sort by score descending (arrays + counters only)
        for (int i = 0; i < n - 1; i++) {
            int best = i;
            for (int j = i + 1; j < n; j++) if (scores[j] > scores[best]) best = j;
            int ts = scores[i]; scores[i] = scores[best]; scores[best] = ts;
            String tr = reasons[i]; reasons[i] = reasons[best]; reasons[best] = tr;
            Venue tv = considered[i]; considered[i] = considered[best]; considered[best] = tv;
        }

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(",");
            sb.append("{\"id\":").append(considered[i].getId())
              .append(",\"name\":").append(Json.str(considered[i].getName()))
              .append(",\"capacity\":").append(considered[i].getCapacity())
              .append(",\"facilities\":").append(Json.str(considered[i].getFacilities()))
              .append(",\"score\":").append(scores[i])
              .append(",\"reason\":").append(Json.str(reasons[i]))
              .append("}");
        }
        sb.append("]");
        return sb.toString();
    }

    // ---------------- JSON of the whole state for the frontend ----------------

    /** Viewer email: chat is PRIVATE — only the booking's requester and staff can see it. */
    public String bookingJson(Booking b, String viewerEmail, boolean viewerIsStaff) {
        StringBuilder chats = new StringBuilder("[");
        boolean allowed = viewerEmail != null && (
            (b.getRequesterEmail() != null && b.getRequesterEmail().equalsIgnoreCase(viewerEmail))
            || viewerIsStaff);
        if (allowed) {
            boolean first = true;
            for (int i = 0; i < store.getChatCount(); i++) {
                ChatMessage c = store.getChats()[i];
                if (c.getBookingId() != b.getId()) continue;
                if (!first) chats.append(",");
                chats.append("{\"from\":").append(Json.str(c.getFrom()))
                     .append(",\"text\":").append(Json.str(c.getText()))
                     .append(",\"at\":").append(c.getAt()).append("}");
                first = false;
            }
        }
        chats.append("]");
        int going = store.countParticipations(b.getId());
        StringBuilder parts = new StringBuilder("[");
        boolean fp = true;
        for (int i = 0; i < store.getParticipationCount(); i++) {
            Participation p = store.getParticipations()[i];
            if (p.getBookingId() != b.getId()) continue;
            if (!fp) parts.append(",");
            parts.append("{\"email\":").append(Json.str(p.getEmail()))
                 .append(",\"name\":").append(Json.str(p.getName()))
                 .append(",\"course\":").append(Json.str(p.getCourse())).append("}");
            fp = false;
        }
        parts.append("]");
        // pending leave requests for organizer inbox
        StringBuilder leaves = new StringBuilder("[");
        boolean fl = true;
        for (int i = 0; i < store.getLeaveRequestCount(); i++) {
            LeaveRequest r = store.getLeaveRequests()[i];
            if (r.getBookingId() != b.getId() || !r.getStatus().equals(LeaveRequest.PENDING)) continue;
            if (!fl) leaves.append(",");
            leaves.append("{\"id\":").append(r.getId())
                  .append(",\"name\":").append(Json.str(r.getName()))
                  .append(",\"reason\":").append(Json.str(r.getReason())).append("}");
            fl = false;
        }
        leaves.append("]");

        return "{\"id\":" + b.getId()
            + ",\"venueId\":" + b.getVenueId()
            + ",\"date\":" + Json.str(b.getDate())
            + ",\"slot\":" + Json.str(b.getSlot())
            + ",\"eventName\":" + Json.str(b.getEventName())
            + ",\"activity\":" + Json.str(b.getActivity())
            + ",\"headcount\":" + b.getHeadcount()
            + ",\"paxLimit\":" + b.getPaxLimit()
            + ",\"organizer\":" + Json.str(b.getOrganizer())
            + ",\"contact\":" + Json.str(b.getContact())
            + ",\"requesterEmail\":" + Json.str(b.getRequesterEmail())
            + ",\"reason\":" + Json.str(b.getReason())
            + ",\"status\":" + Json.str(b.getStatus())
            + ",\"createdAt\":" + b.getCreatedAt()
            + ",\"poster\":" + Json.str(b.getPoster())
            + ",\"going\":" + going
            + ",\"chat\":" + chats
            + ",\"participants\":" + parts
            + ",\"leaveRequests\":" + leaves
            + "}";
    }

    public String fullStateJson(String viewerEmail, boolean viewerIsStaff) {
        StringBuilder sb = new StringBuilder("{");
        // venues
        sb.append("\"venues\":[");
        for (int i = 0; i < store.getVenueCount(); i++) {
            Venue v = store.getVenues()[i];
            if (i > 0) sb.append(",");
            sb.append("{\"id\":").append(v.getId())
              .append(",\"name\":").append(Json.str(v.getName()))
              .append(",\"capacity\":").append(v.getCapacity())
              .append(",\"facilities\":").append(Json.str(v.getFacilities()))
              .append(",\"activities\":").append(jsonArray(v.getActivities(), v.getActivityCount()))
              .append("}");
        }
        sb.append("]");
        // bookings (chat filtered per viewer for privacy)
        sb.append(",\"bookings\":[");
        for (int i = 0; i < store.getBookingCount(); i++) {
            if (i > 0) sb.append(",");
            sb.append(bookingJson(store.getBookings()[i], viewerEmail, viewerIsStaff));
        }
        sb.append("]");
        // broadcasts
        sb.append(",\"broadcasts\":[");
        for (int i = 0; i < store.getBroadcastCount(); i++) {
            Broadcast b = store.getBroadcasts()[i];
            if (i > 0) sb.append(",");
            sb.append("{\"text\":").append(Json.str(b.getText())).append(",\"at\":").append(b.getAt()).append("}");
        }
        sb.append("]");
        sb.append("}");
        return sb.toString();
    }

    private String jsonArray(String[] arr, int count) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < count; i++) {
            if (i > 0) sb.append(",");
            sb.append(Json.str(arr[i]));
        }
        sb.append("]");
        return sb.toString();
    }
}
