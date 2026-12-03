package campusevent;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Saves every record to plain text files and reloads them on startup.
 * Single file "campusevent.txt", one record per line, TYPE as first field.
 */
public class FileManager {
    private final String filePath;

    public FileManager(String filePath) {
        this.filePath = filePath;
    }

    public void save(DataStore store) throws IOException {
        BufferedWriter w = new BufferedWriter(new FileWriter(filePath));
        try {
            // users
            for (int i = 0; i < store.getUserCount(); i++) {
                w.write(store.getUsers()[i].toFileString());
                w.newLine();
            }
            // venues
            for (int i = 0; i < store.getVenueCount(); i++) {
                w.write(store.getVenues()[i].toFileString());
                w.newLine();
            }
            // bookings
            for (int i = 0; i < store.getBookingCount(); i++) {
                w.write(store.getBookings()[i].toFileString());
                w.newLine();
            }
            // participations
            for (int i = 0; i < store.getParticipationCount(); i++) {
                w.write(store.getParticipations()[i].toFileString());
                w.newLine();
            }
            // leave requests
            for (int i = 0; i < store.getLeaveRequestCount(); i++) {
                w.write(store.getLeaveRequests()[i].toFileString());
                w.newLine();
            }
            // chats
            for (int i = 0; i < store.getChatCount(); i++) {
                w.write(store.getChats()[i].toFileString());
                w.newLine();
            }
            // broadcasts
            for (int i = 0; i < store.getBroadcastCount(); i++) {
                w.write(store.getBroadcasts()[i].toFileString());
                w.newLine();
            }
            // teams
            for (int i = 0; i < store.getTeamCount(); i++) {
                w.write(store.getTeams()[i].toFileString());
                w.newLine();
            }
            // team members (stored as Participation with negative bookingId = -teamId)
            for (int i = 0; i < store.getTeamMemberCount(); i++) {
                w.write(store.getTeamMembers()[i].toFileString());
                w.newLine();
            }
        } finally {
            w.close();
        }
    }

    public void load(DataStore store) throws IOException {
        BufferedReader r = new BufferedReader(new FileReader(filePath));
        try {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                String[] f = line.split(",", -1);
                try {
                    switch (f[0]) {
                        case "STUDENT":
                            // save order: STUDENT,email,name,matricNo,contact,course,organizerStatus
                            Student st = new Student(f[1], f[2],
                                    f.length > 3 ? f[3] : "", f.length > 4 ? f[4] : "",
                                    f.length > 5 ? f[5] : "");
                            if (f.length > 6) st.setOrganizerStatus(f[6]);
                            store.addUser(st);
                            break;
                        case "ADMIN":
                            Admin ad = new Admin(f[1], f[2],
                                    f.length > 3 ? f[3] : "", f.length > 4 ? f[4] : "");
                            store.addUser(ad);
                            break;
                        case "VENUE": {
                            // VENUE,id,name,capacity,facilities,acts[,slots,rentRequired,rentFee,rentInfo]
                            String[] acts = f[5].split("\\|");
                            Venue vn = new Venue(Integer.parseInt(f[1]), f[2],
                                    Integer.parseInt(f[3]), f[4], acts, acts.length);
                            if (f.length > 6 && !f[6].isEmpty()) vn.setSlots(f[6].split("\\|"));
                            if (f.length > 9) vn.setRent(Boolean.parseBoolean(f[7]),
                                    Double.parseDouble(f[8]), f[9]);
                            store.addVenue(vn);
                            break;
                        }
                        case "BOOKING":
                            // ... ,poster,teamEvent,teamSize[,paymentRequired,fee,paymentInfo,rentRequired,rentFee,rentInfo,rentStatus,rentNote,rentReceipt,rentRejectedAt,rentAttempts]
                            Booking nb = new Booking(Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                                    f[3], f[4], f[5], f[6], Integer.parseInt(f[7]), Integer.parseInt(f[8]),
                                    f[9], f[10], f[11], f[12], f[13], Long.parseLong(f[14]));
                            if (f.length > 15 && !f[15].isEmpty()) nb.setPoster(f[15]);
                            if (f.length > 17) { nb.setTeamEvent(Boolean.parseBoolean(f[16])); nb.setTeamSize(Integer.parseInt(f[17])); }
                            if (f.length > 28) {
                                nb.setPaymentRequired(Boolean.parseBoolean(f[18]));
                                nb.setFee(Double.parseDouble(f[19]));
                                nb.setPaymentInfo(f[20]);
                                nb.setRentRequired(Boolean.parseBoolean(f[21]));
                                nb.setRentFee(Double.parseDouble(f[22]));
                                nb.setRentInfo(f[23]);
                                nb.setRentStatus(f[24]);
                                nb.setRentNote(f[25]);
                                nb.setRentReceipt(f[26]);
                                nb.setRentRejectedAt(Long.parseLong(f[27]));
                                nb.setRentAttempts(Integer.parseInt(f[28]));
                            }
                            store.addBooking(nb);
                            break;
                        case "TEAM":
                            store.addTeam(new Team(Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                                    f[3], f[4], f[5], f[6], Integer.parseInt(f[7])));
                            break;
                        case "PARTICIPATION":
                            // ,reminded[,paymentStatus,paymentNote,receipt,paymentRejectedAt]
                            // negative bookingId = team member (teamId = -bookingId)
                            Participation pp = new Participation(f[1], Integer.parseInt(f[2]),
                                    f[3], f[4], Long.parseLong(f[5]), Boolean.parseBoolean(f[6]));
                            if (f.length > 7) pp.setPaymentStatus(f[7]);
                            if (f.length > 8) pp.setPaymentNote(f[8]);
                            if (f.length > 9) pp.setReceipt(f[9]);
                            if (f.length > 10) pp.setPaymentRejectedAt(Long.parseLong(f[10]));
                            if (pp.getBookingId() < 0) store.addTeamMember(pp);
                            else store.addParticipation(pp);
                            break;
                        case "LEAVEREQ":
                            store.addLeaveRequest(new LeaveRequest(Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                                    f[3], f[4], f[5], f[6], Long.parseLong(f[7])));
                            break;
                        case "CHAT":
                            store.addChat(new ChatMessage(Integer.parseInt(f[1]), f[2], f[3], Long.parseLong(f[4])));
                            break;
                        case "BROADCAST":
                            store.addBroadcast(new Broadcast(f[1], Long.parseLong(f[2]), Integer.parseInt(f[3])));
                            break;
                        default:
                            // unknown line type — skip silently so a corrupt line never crashes startup
                            System.out.println("[FileManager] Skipping unknown line: " + f[0]);
                    }
                } catch (Exception badLine) {
                    // custom-ish guard: one malformed line must not stop the whole load
                    System.out.println("[FileManager] Skipping malformed line: " + line);
                }
            }
        } finally {
            r.close();
        }
    }

    /** Creates the data file with seed data if it does not exist yet. */
    public void createSeedIfMissing(DataStore store) throws IOException {
        java.io.File file = new java.io.File(filePath);
        if (file.exists()) return;
        seed(store);
        save(store);
    }

    private void seed(DataStore store) {
        // --- Universiti Malaya venues ---
        store.addVenue(new Venue(1, "Dewan Tunku Canselor (DTC)", 2300, "stage lighting, dual projectors, LED wall", new String[]{"Concert / Performance","Ceremony","Lecture / Seminar","Exam"}, 4));
        store.addVenue(new Venue(2, "Perdanasiswa Auditorium", 500, "PA system, A/V equipment, projector", new String[]{"Concert / Performance","Ceremony","Lecture / Seminar"}, 3));
        store.addVenue(new Venue(3, "Perdanasiswa Lecture Hall", 150, "projector, PA system, AC", new String[]{"Lecture / Seminar","Exam","Workshop"}, 3));
        store.addVenue(new Venue(4, "Perdanasiswa Meeting Room", 30, "projector, whiteboard, AC", new String[]{"Club Meeting","Study Group","Lecture / Seminar"}, 3));
        store.addVenue(new Venue(5, "Cube Room", 25, "whiteboard, discussion seating", new String[]{"Study Group","Club Meeting","Lecture / Seminar"}, 3));
        store.addVenue(new Venue(6, "Seminar Room (Faculty)", 40, "projector, whiteboard, AC", new String[]{"Lecture / Seminar","Workshop","Study Group","Club Meeting"}, 4));
        store.addVenue(new Venue(7, "Dewan Senduduk", 200, "projector, sound system, AC", new String[]{"Lecture / Seminar","Exam","Ceremony","Workshop"}, 4));
        store.addVenue(new Venue(8, "Makerspace@UM", 20, "3D printers, tools, workbenches", new String[]{"Workshop","Study Group","Club Meeting"}, 3));
        store.addVenue(new Venue(9, "UM Arena Stadium", 2000, "running track, football field, floodlights", new String[]{"Sports","Ceremony"}, 2));
        store.addVenue(new Venue(10, "UM Field", 800, "open field, stage setup available", new String[]{"Sports","Concert / Performance","Ceremony"}, 3));
        store.addVenue(new Venue(11, "Sports Complex - Futsal Court", 40, "indoor futsal court, floodlights", new String[]{"Sports"}, 1));
        store.addVenue(new Venue(12, "Sports Complex - Basketball Court", 40, "outdoor court, floodlights", new String[]{"Sports"}, 1));
        store.addVenue(new Venue(13, "UM Swimming Pool", 60, "olympic-size pool, changing rooms", new String[]{"Sports"}, 1));
        store.addVenue(new Venue(14, "Rumah Universiti", 120, "seminar space, catering available", new String[]{"Ceremony","Club Meeting","Lecture / Seminar","Workshop"}, 4));
        store.addVenue(new Venue(15, "Faculty of Creative Arts Theatre", 180, "stage, lighting, sound system", new String[]{"Concert / Performance","Ceremony","Lecture / Seminar"}, 3));

        // --- default admin ---
        store.addUser(new Admin("admin@um.edu.my", "System Admin", "STA001", "03-7967 5000"));
    }
}
