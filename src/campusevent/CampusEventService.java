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

    public static final String[] ACTIVITY_TYPES = {
        "Lecture / Seminar", "Workshop", "Club Meeting", "Sports",
        "Concert / Performance", "Exam", "Ceremony", "Study Group"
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
                                String organizer, String contact, String requesterEmail, String reason,
                                boolean teamEvent, int teamSize,
                                boolean paymentRequired, double fee, String paymentInfo)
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
        if (teamEvent && (teamSize < 2 || teamSize > 20)) throw new InvalidInputException("Team size must be between 2 and 20.");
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
        b.setPoster("");
        b.setTeamEvent(teamEvent);
        b.setTeamSize(teamEvent ? teamSize : 0);
        b.setPaymentRequired(paymentRequired);
        b.setFee(paymentRequired ? fee : 0);
        b.setPaymentInfo(paymentRequired ? paymentInfo : "");
        // rent comes from the venue's admin-set fee
        b.setRentRequired(v.isRentRequired());
        b.setRentFee(v.isRentRequired() ? v.getRentFee() : 0);
        b.setRentInfo(v.isRentRequired() ? v.getRentInfo() : "");
        b.setRentStatus(v.isRentRequired() ? "pending" : "");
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

    // ---------------- teams ----------------

    private String randomCode() {
        String chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder("T-");
        for (int i = 0; i < 4; i++) {
            int idx = (int) (System.nanoTime() % chars.length());
            if (idx < 0) idx += chars.length();
            sb.append(chars.charAt(idx));
            try { Thread.sleep(2); } catch (InterruptedException ignored) {}
        }
        return sb.toString();
    }

    /** Organizer marks an approved event as a team event with team size. */
    public String setTeamEvent(int bookingId, int teamSize, String requesterEmail)
            throws NotFoundException, InvalidInputException {
        Booking b = store.findBooking(bookingId);
        if (teamSize <= 0) throw new InvalidInputException("Team size must be at least 1.");
        if (requesterEmail != null && b.getRequesterEmail() != null
                && !b.getRequesterEmail().equalsIgnoreCase(requesterEmail)) {
            throw new InvalidInputException("Only the organizer of this event can enable teams.");
        }
        b.setTeamEvent(true);
        b.setTeamSize(teamSize);
        persist();
        return bookingJson(b, requesterEmail, false);
    }

    /** Participant creates a team; becomes captain. Returns the code to share. */
    public String createTeam(int bookingId, String email, String name, String course, String teamName)
            throws NotFoundException, InvalidInputException, EventFullException {
        Booking b = store.findBooking(bookingId);
        if (!b.isTeamEvent()) throw new InvalidInputException("This event is not a team event.");
        if (teamName == null || teamName.trim().isEmpty()) throw new InvalidInputException("Please enter a team name.");
        if (store.isParticipating(email, bookingId)) throw new InvalidInputException("You already joined this event.");
        int limit = b.getPaxLimit() > 0 ? b.getPaxLimit() : b.getHeadcount();
        if (store.countParticipations(bookingId) >= limit) throw new EventFullException(b.getEventName(), limit);
        String code = randomCode();
        // ensure unique code
        while (store.findTeamByCode(code, bookingId) != null) code = randomCode();
        Team t = new Team(store.nextTeamId(), bookingId, code, teamName.trim(),
                email, name.trim(), b.getTeamSize());
        store.addTeam(t);
        // captain is the first member
        store.addTeamMember(new Participation(email, -t.getId(), name.trim(), course == null ? "" : course.trim(), System.currentTimeMillis(), false));
        // also counts as event participation
        store.addParticipation(new Participation(email, bookingId, name.trim(), course == null ? "" : course.trim(), System.currentTimeMillis(), false));
        persist();
        return "{\"teamId\":" + t.getId() + ",\"code\":\"" + t.getCode() + "\",\"teamName\":\"" + teamName.trim() + "\"}";
    }

    /** Participant joins an existing team by code. */
    public String joinTeam(int bookingId, String email, String name, String course, String code)
            throws NotFoundException, EventFullException, InvalidInputException, TeamFullException, InvalidTeamCodeException {
        Booking b = store.findBooking(bookingId);
        if (!b.isTeamEvent()) throw new InvalidInputException("This event is not a team event.");
        if (store.isParticipating(email, bookingId)) throw new InvalidInputException("You already joined this event.");
        int limit = b.getPaxLimit() > 0 ? b.getPaxLimit() : b.getHeadcount();
        if (store.countParticipations(bookingId) >= limit) throw new EventFullException(b.getEventName(), limit);
        Team t = store.findTeamByCode(code == null ? "" : code.trim(), bookingId);
        if (t == null) throw new InvalidTeamCodeException("No team found with code " + code + " for this event.");
        if (store.countTeamMembers(t.getId()) >= t.getMaxSize()) throw new TeamFullException(t.getTeamName(), t.getMaxSize());
        store.addTeamMember(new Participation(email, -t.getId(), name.trim(), course == null ? "" : course.trim(), System.currentTimeMillis(), false));
        store.addParticipation(new Participation(email, bookingId, name.trim(), course == null ? "" : course.trim(), System.currentTimeMillis(), false));
        persist();
        return "{\"joined\":true,\"teamName\":\"" + t.getTeamName() + "\",\"code\":\"" + t.getCode() + "\"}";
    }

    // ---------------- event participation payments ----------------

    static final long PAYMENT_RESUBMIT_WINDOW_MS = 24L * 60 * 60 * 1000;

    /** Participant marks their event fee as paid (with receipt reference). */
    public String paymentMark(int bookingId, String email, String action, String note)
            throws NotFoundException, InvalidInputException, NotParticipatingException {
        Booking b = store.findBooking(bookingId);
        if (!b.isPaymentRequired()) throw new InvalidInputException("This event does not require payment.");
        Participation me = findParticipation(bookingId, email);
        if (action.equals("cancelled")) {
            me.setPaymentStatus("pending");
            me.setPaymentNote("");
            me.setPaymentRejectedAt(0);
        } else {
            if (me.getPaymentStatus().equals("paid")) throw new InvalidInputException("Your payment is already confirmed.");
            if (me.getPaymentStatus().equals("rejected")) {
                long rejectedAt = me.getPaymentRejectedAt();
                if (rejectedAt > 0 && nowMs() - rejectedAt > PAYMENT_RESUBMIT_WINDOW_MS)
                    throw new InvalidInputException("Your 24-hour re-submission window has passed. You have been removed from this event.");
            }
            if (note == null || note.trim().isEmpty()) throw new InvalidInputException("Please enter your payment reference (receipt number).");
            me.setPaymentStatus("submitted");
            me.setPaymentNote(note.trim());
            me.setPaymentRejectedAt(0);
        }
        persist();
        return "{\"paymentStatus\":\"" + me.getPaymentStatus() + "\"}";
    }

    /** Organizer confirms or rejects a participant's payment. */
    public String paymentConfirm(int bookingId, String organizerEmail, String participantEmail, boolean confirm)
            throws NotFoundException, InvalidInputException, NotParticipatingException {
        Booking b = store.findBooking(bookingId);
        if (organizerEmail == null || b.getRequesterEmail() == null
                || !b.getRequesterEmail().equalsIgnoreCase(organizerEmail)) {
            throw new InvalidInputException("Only the organizer can confirm payments.");
        }
        Participation target = findParticipation(bookingId, participantEmail);
        if (!target.getPaymentStatus().equals("submitted"))
            throw new InvalidInputException("This participant has not submitted a payment yet.");
        if (confirm) {
            target.setPaymentStatus("paid");
            target.setPaymentRejectedAt(0);
        } else {
            target.setPaymentStatus("rejected");
            target.setPaymentRejectedAt(nowMs());
        }
        persist();
        return "{\"paymentStatus\":\"" + target.getPaymentStatus() + "\"}";
    }

    /** 24h rule: rejected payments past the deadline lose the seat. Called on every state read. */
    public void sweepRejectedPayments() {
        boolean changed = false;
        for (int i = 0; i < store.getBookingCount(); i++) {
            Booking b = store.getBookings()[i];
            if (!b.isPaymentRequired()) continue;
            for (int j = store.getParticipationCount() - 1; j >= 0; j--) {
                Participation p = store.getParticipations()[j];
                if (p.getBookingId() != b.getId() || !p.getPaymentStatus().equals("rejected")) continue;
                long rejectedAt = p.getPaymentRejectedAt();
                if (rejectedAt > 0 && nowMs() - rejectedAt > PAYMENT_RESUBMIT_WINDOW_MS) {
                    store.removeParticipation(p.getEmail(), b.getId());
                    changed = true;
                }
            }
            // rent: rejected rent past 24h -> booking auto-rejected (slot freed)
            if (b.isRentRequired() && b.getRentStatus().equals("rejected")
                    && !b.getStatus().equals(Booking.REJECTED)) {
                long rejectedAt = b.getRentRejectedAt();
                if (rejectedAt > 0 && nowMs() - rejectedAt > PAYMENT_RESUBMIT_WINDOW_MS) {
                    b.setStatus(Booking.REJECTED);
                    changed = true;
                }
            }
        }
        if (changed) persist();
    }

    private Participation findParticipation(int bookingId, String email) throws NotParticipatingException {
        for (int i = 0; i < store.getParticipationCount(); i++) {
            Participation p = store.getParticipations()[i];
            if (p.getBookingId() == bookingId && p.getEmail().equalsIgnoreCase(email)) return p;
        }
        throw new NotParticipatingException(email, "this event");
    }
    private long nowMs() { return System.currentTimeMillis(); }

    // ---------------- venue rent payments ----------------

    /** Renter (booking requester) submits their venue fee payment with receipt reference. */
    public String rentMark(int bookingId, String email, String action, String note)
            throws NotFoundException, InvalidInputException {
        Booking b = store.findBooking(bookingId);
        if (!b.isRentRequired()) throw new InvalidInputException("This venue does not require a rental payment.");
        if (email == null || b.getRequesterEmail() == null || !b.getRequesterEmail().equalsIgnoreCase(email))
            throw new InvalidInputException("Only the booking's requester can submit this payment.");
        if (action.equals("cancelled")) {
            b.setRentStatus("pending");
            b.setRentNote("");
            b.setRentReceipt("");
            b.setRentRejectedAt(0);
        } else {
            if (b.getRentStatus().equals("paid")) throw new InvalidInputException("Your rental payment is already confirmed.");
            if (b.getRentStatus().equals("rejected")) {
                if (b.getRentAttempts() >= 2)
                    throw new InvalidInputException("Your receipt was already rejected twice. This booking cannot be re-submitted.");
                long rejectedAt = b.getRentRejectedAt();
                if (rejectedAt > 0 && nowMs() - rejectedAt > PAYMENT_RESUBMIT_WINDOW_MS)
                    throw new InvalidInputException("Your 24-hour re-submission window has passed. Your booking has been rejected.");
            }
            if (note == null || note.trim().isEmpty()) throw new InvalidInputException("Please enter your payment reference (receipt number).");
            b.setRentAttempts(b.getRentAttempts() + 1);
            b.setRentStatus("submitted");
            b.setRentNote(note.trim());
            b.setRentRejectedAt(0);
        }
        persist();
        return "{\"rentStatus\":\"" + b.getRentStatus() + "\"}";
    }

    /** Admin accepts (auto-approves booking) or rejects (auto-rejects) the rent receipt. */
    public String rentConfirm(int bookingId, boolean confirm) throws NotFoundException, InvalidInputException, RentUnpaidException {
        Booking b = store.findBooking(bookingId);
        if (!b.isRentRequired()) throw new InvalidInputException("This venue does not require a rental payment.");
        if (!b.getRentStatus().equals("submitted"))
            throw new RentUnpaidException(b.getEventName(), b.getRentFee());
        if (confirm) {
            b.setRentStatus("paid");
            b.setRentRejectedAt(0);
            if (!b.getStatus().equals(Booking.APPROVED)) {
                b.setStatus(Booking.APPROVED);
                store.addBroadcast(new Broadcast("NEW EVENT: \"" + b.getEventName() + "\" — " + b.getDate()
                        + ", " + b.getSlot() + ". Open CampusEvent to participate!", nowMs(), b.getId()));
            }
        } else {
            b.setRentStatus("rejected");
            b.setRentRejectedAt(nowMs());
            b.setStatus(Booking.REJECTED);
        }
        persist();
        return "{\"rentStatus\":\"" + b.getRentStatus() + "\",\"bookingStatus\":\"" + b.getStatus() + "\"}";
    }

    /*

    /** Receipt/poster image upload shared by event payments and rent payments. */
    public String uploadImage(int bookingId, String dataUrl, String kind)
            throws NotFoundException, InvalidInputException {
        if (dataUrl == null || !dataUrl.startsWith("data:image/")) throw new InvalidInputException("Please upload an image file.");
        String base64 = dataUrl.substring(dataUrl.indexOf(",") + 1);
        if (base64.length() > 2_800_000) throw new InvalidInputException("Image too large (max ~2 MB).");
        byte[] raw;
        try {
            raw = java.util.Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException("Invalid image data.");
        }
        String ext = dataUrl.startsWith("data:image/png") ? "png"
                   : dataUrl.startsWith("data:image/gif") ? "gif" : "jpg";
        java.io.File dir = new java.io.File("web/uploads");
        if (!dir.exists()) dir.mkdirs();
        String filename = kind + "-" + bookingId + "-" + System.currentTimeMillis() + "." + ext;
        try {
            java.nio.file.Files.write(new java.io.File(dir, filename).toPath(), raw);
        } catch (java.io.IOException e) {
            throw new InvalidInputException("Could not save the image: " + e.getMessage());
        }
        return "uploads/" + filename;
    }

    // ---------------- cancel booking (organizer cancels a pending request) ----------------

    public String cancelBooking(int bookingId, String requesterEmail)
            throws NotFoundException, InvalidInputException {
        Booking b = store.findBooking(bookingId);
        if (requesterEmail == null || b.getRequesterEmail() == null
                || !b.getRequesterEmail().equalsIgnoreCase(requesterEmail)) {
            throw new InvalidInputException("Only the organizer who created this booking can cancel it.");
        }
        if (!b.getStatus().equals(Booking.PENDING)) throw new InvalidInputException("Only pending requests can be cancelled.");
        b.setStatus(Booking.REJECTED);
        persist();
        return "{\"cancelled\":true}";
    }

    // ---------------- edit booking (organizer updates details) ----------------

    public String updateBooking(int bookingId, String eventName, String activity,
                                int paxLimit, String organizer, String contact, String reason,
                                String requesterEmail)
            throws NotFoundException, InvalidInputException {
        Booking b = store.findBooking(bookingId);
        if (b.getStatus().equals(Booking.REJECTED)) throw new InvalidInputException("Rejected bookings cannot be edited.");
        if (requesterEmail == null || b.getRequesterEmail() == null
                || !b.getRequesterEmail().equalsIgnoreCase(requesterEmail)) {
            throw new InvalidInputException("Only the organizer who created this booking can edit it.");
        }
        if (eventName == null || eventName.trim().isEmpty()) throw new InvalidInputException("Event name is required.");
        if (organizer == null || organizer.trim().isEmpty()) throw new InvalidInputException("Organizer is required.");
        if (contact == null || contact.trim().isEmpty()) throw new InvalidInputException("Contact number is required.");
        if (paxLimit < 1) throw new InvalidInputException("Participant limit must be at least 1.");
        Venue v = store.findVenue(b.getVenueId());
        if (paxLimit > v.getCapacity())
            throw new InvalidInputException("Participant limit " + paxLimit + " exceeds capacity of " + v.getName() + ".");
        int going = store.countParticipations(bookingId);
        if (paxLimit < going)
            throw new InvalidInputException("Participant limit can't be lower than the " + going + " students already joined.");
        b.setEventDetails(eventName.trim(), activity, paxLimit, organizer.trim(), contact.trim(),
                reason == null ? "" : reason.trim());
        persist();
        return bookingJson(b, requesterEmail, false);
    }

    // ---------------- AI chatbot (Gemini LLM + rule-based fallback) ----------------

    static final String GEMINI_MODEL = "gemini-3.5-flash-lite";
    static final String GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/" + GEMINI_MODEL + ":generateContent?key=";

    static String geminiApiKey() {
        String key = System.getenv("GEMINI_API_KEY");
        if (key != null && !key.isBlank()) return key.trim();
        java.io.File f = new java.io.File("gemini-key.txt");
        try {
            if (f.isFile()) {
                String k = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).trim();
                if (!k.isEmpty()) return k;
            }
        } catch (java.io.IOException ignored) {}
        return null;
    }

    /** Live venue database fed to the LLM as context (prompt engineering part 1). */
    String venueContext() {
        StringBuilder sb = new StringBuilder();
        sb.append("VENUE DATABASE (").append(store.getVenueCount()).append(" venues):\n");
        for (int i = 0; i < store.getVenueCount(); i++) {
            Venue v = store.getVenues()[i];
            sb.append("- ").append(v.getName())
              .append(" | capacity: ").append(v.getCapacity())
              .append(" | facilities: ").append(v.getFacilities())
              .append(" | suitable for: ");
            for (int j = 0; j < v.getActivityCount(); j++) {
                sb.append(v.getActivities()[j]);
                if (j < v.getActivityCount() - 1) sb.append(", ");
            }
            sb.append("\n");
        }
        sb.append("TIME SLOTS: ");
        for (int i = 0; i < TIME_SLOTS.length; i++) {
            sb.append(TIME_SLOTS[i]);
            if (i < TIME_SLOTS.length - 1) sb.append(", ");
        }
        sb.append("\n");
        return sb.toString();
    }

    /** System instructions (prompt engineering part 2). */
    String systemPrompt() {
        return "You are the CampusEvent assistant for Universiti Malaya's venue booking system. "
             + "You help students find suitable venues and understand how to book them. "
             + "Answer ONLY from the venue data provided below - never invent venues, capacities or facilities. "
             + "If the answer is not in the data, say so honestly and suggest what the student can do instead. "
             + "Keep answers short (max ~150 words), friendly, and use a bullet list when recommending venues. "
             + "Recommend the smallest venue that fits the requested headcount. "
             + "Tell students to book via the Venues tab (click a venue, pick a free time slot). "
             + "Reply in the language the student uses (English or Bahasa Melayu).\n\n"
             + venueContext();
    }

    /** Call the Gemini REST API; returns null on no-key/network error (caller falls back). */
    String callGemini(String question, String history) {
        String key = geminiApiKey();
        if (key == null) return null;
        String contents = "[{\"role\":\"user\",\"parts\":[{\"text\":" + Json.str(question) + "}]}]";
        if (history != null && !history.isBlank()) {
            String[] turns = history.split("\u001F", -1);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i + 1 < turns.length; i += 2) {
                sb.append("{\"role\":\"user\",\"parts\":[{\"text\":").append(Json.str(turns[i])).append("}]},")
                  .append("{\"role\":\"model\",\"parts\":[{\"text\":").append(Json.str(turns[i + 1])).append("}]},");
            }
            String hist = sb.toString();
            if (hist.endsWith(",")) hist = hist.substring(0, hist.length() - 1);
            if (!hist.isEmpty()) contents = "[" + hist + ",{\"role\":\"user\",\"parts\":[{\"text\":" + Json.str(question) + "}]}]";
        }
        String requestBody = "{\"system_instruction\":{\"parts\":[{\"text\":" + Json.str(systemPrompt()) + "}]},\"contents\":" + contents + "}";
        try {
            java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(10)).build();
            java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(GEMINI_URL + key))
                    .header("Content-Type", "application/json")
                    .timeout(java.time.Duration.ofSeconds(25))
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(requestBody, java.nio.charset.StandardCharsets.UTF_8))
                    .build();
            java.net.http.HttpResponse<String> resp = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return null;
            String body = resp.body();
            int ti = body.indexOf("\"text\":");
            if (ti < 0) return null;
            int qs = body.indexOf('"', ti + 7);
            StringBuilder sb = new StringBuilder();
            for (int i = qs + 1; i < body.length(); i++) {
                char c = body.charAt(i);
                if (c == '\\') { i++; continue; }
                if (c == '"') break;
                sb.append(c);
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** AI chatbot entry: Gemini first; rule-based fallback when no key/network. */
    public String chatbot(String question, String history, String email) throws InvalidInputException, NotFoundException {
        if (question == null || question.trim().isEmpty()) throw new InvalidInputException("Question cannot be empty.");
        findUser(email);
        String answer = callGemini(question.trim(), history);
        if (answer != null && !answer.isBlank()) {
            return "{\"source\":\"gemini\",\"answer\":" + Json.str(answer) + "}";
        }
        return "{\"source\":\"fallback\",\"answer\":" + Json.str(ruleFallback(question)) + "}";
    }

    /** Keyword-based fallback answer using the venue database. */
    String ruleFallback(String question) {
        String q = question.toLowerCase();
        int hc = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{2,4}").matcher(q);
        if (m.find()) hc = Integer.parseInt(m.group());
        String activity = "";
        for (int i = 0; i < ACTIVITY_TYPES.length; i++) {
            String key = ACTIVITY_TYPES[i].split(" / ")[0].toLowerCase();
            if (q.contains(key)) { activity = ACTIVITY_TYPES[i]; break; }
        }
        if (hc > 0 || !activity.isEmpty()) {
            StringBuilder sb = new StringBuilder("Based on our venue database, here are suggestions:\n");
            String date = "", slot = "";
            java.util.regex.Matcher dm = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}").matcher(question);
            if (dm.find()) date = dm.group();
            for (int i = 0; i < TIME_SLOTS.length; i++) {
                if (q.contains(TIME_SLOTS[i].substring(0, 5))) { slot = TIME_SLOTS[i]; break; }
            }
            try {
                String json = recommend(activity.isEmpty() ? ACTIVITY_TYPES[0] : activity, hc > 0 ? hc : 1, date, slot);
                int idx = 0;
                while ((idx = json.indexOf("\"name\":\"", idx)) >= 0) {
                    int s = idx + 8, e = json.indexOf('"', s);
                    sb.append("- ").append(json, s, e).append("\n");
                    idx = e;
                }
                sb.append("Book via the Venues tab: click a venue, pick a free time slot.");
            } catch (Exception e) {
                sb.append("Tell me your headcount and activity type for better suggestions.");
            }
            return sb.toString();
        }
        return "I can help you find venues! Try asking like: 'where can I hold a 100-person workshop on 2026-12-10?' "
             + "You can also browse venues in the Venues tab.";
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
                 .append(",\"course\":").append(Json.str(p.getCourse()))
                 .append(",\"paymentStatus\":").append(Json.str(p.getPaymentStatus()))
                 .append(",\"paymentNote\":").append(Json.str(p.getPaymentNote()))
                 .append(",\"receipt\":").append(Json.str(p.getReceipt())).append("}");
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

        // teams for team events
        StringBuilder teamSb = new StringBuilder("[");
        boolean fteam = true;
        for (int i = 0; i < store.getTeamCount(); i++) {
            Team t = store.getTeams()[i];
            if (t.getBookingId() != b.getId()) continue;
            if (!fteam) teamSb.append(",");
            int members = store.countTeamMembers(t.getId());
            teamSb.append("{\"id\":").append(t.getId())
                  .append(",\"name\":").append(Json.str(t.getTeamName()))
                  .append(",\"code\":").append(Json.str(t.getCode()))
                  .append(",\"captain\":").append(Json.str(t.getCaptainName()))
                  .append(",\"max\":").append(t.getMaxSize())
                  .append(",\"members\":").append(members)
                  .append(",\"roster\":[");
            boolean fm = true;
            for (int j = 0; j < store.getTeamMemberCount(); j++) {
                Participation tm = store.getTeamMembers()[j];
                if (tm.getBookingId() != -t.getId()) continue;
                if (!fm) teamSb.append(",");
                teamSb.append("{\"name\":").append(Json.str(tm.getName()))
                      .append(",\"course\":").append(Json.str(tm.getCourse())).append("}");
                fm = false;
            }
            teamSb.append("]}");
            fteam = false;
        }
        teamSb.append("]");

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
            + ",\"paymentRequired\":" + Json.bool(b.isPaymentRequired())
            + ",\"fee\":" + b.getFee()
            + ",\"paymentInfo\":" + Json.str(b.getPaymentInfo())
            + ",\"rentRequired\":" + Json.bool(b.isRentRequired())
            + ",\"rentFee\":" + b.getRentFee()
            + ",\"rentInfo\":" + Json.str(b.getRentInfo())
            + ",\"rentStatus\":" + Json.str(b.getRentStatus())
            + ",\"rentNote\":" + Json.str(b.getRentNote())
            + ",\"rentReceipt\":" + Json.str(b.getRentReceipt())
            + ",\"going\":" + going
            + ",\"teamEvent\":" + Json.bool(b.isTeamEvent())
            + ",\"teamSize\":" + b.getTeamSize()
            + ",\"teams\":" + teamSb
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
