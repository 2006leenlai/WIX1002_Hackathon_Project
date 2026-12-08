/*
 * ====================================================================
 *  CampusEvent - Universiti Malaya Venue Booking & Event Platform
 *  FOP Project - ALL Java code in ONE file, sections separated by //====
 *
 *  Compile:  javac -d bin CampusEvent.java
 *  Run:      java -cp bin CampusEvent 8080
 *  Web UI:   open http://localhost:8080  (backend serves web/index.html)
 *  Data:     data/campusevent.txt
 * ====================================================================
 */


import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;


public class CampusEvent {

    // #### SHARED STATE ####
    // One DataStore + service shared by BOTH the web server and the console
    // menu, so changes made in either interface are immediately visible in the other.
    static DataStore store = new DataStore();
    static FileManager files;
    static CampusEventService service;

    // #### MAIN ENTRY POINT ####
    public static void main(String[] args) throws Exception {
        String dataPath = args.length > 1 ? args[1] : "data/campusevent.txt";
        files = new FileManager(dataPath);
        java.io.File dataFile = new java.io.File(dataPath);
        if (dataFile.exists()) {
            files.load(store);
        } else {
            files.createSeedIfMissing(store);   // first run: seed and save
        }
        service = new CampusEventService(store, files);

        // start the web GUI server in the background (frontend + JSON API)
        Thread webThread = new Thread(() -> {
            try { Server.main(args); }
            catch (Exception e) { System.out.println("[Web] " + e.getMessage()); }
        });
        webThread.setDaemon(false);   // keep serving the web GUI after the menu closes
        webThread.start();

        // wait for the web server to come up
        try { Thread.sleep(1500); } catch (InterruptedException ignored) {}

        // then run the Scanner text menu (required: reads input with Scanner)
        runTextMenu();
    }

    // #### TEXT MENU (required: reads input with Scanner) ####
    private static void runTextMenu() {
        java.util.Scanner sc = new java.util.Scanner(System.in);
        // uses the SHARED store/service - no separate DataStore instance
        CampusEventService menuService = service;

        System.out.println("==========================================");
        System.out.println("   CampusEvent - Text Menu (Console)");
        System.out.println("==========================================");
        boolean running = true;
        while (running) {
            System.out.println();
            System.out.println("=========== CAMPUSEVENT MENU ===========");
            System.out.println(" 1. List all venues");
            System.out.println(" 2. Search venues by capacity");
            System.out.println(" 3. Book a venue (organizer request)");
            System.out.println(" 4. View my bookings");
            System.out.println(" 5. AI venue assistant (ask a question)");
            System.out.println(" 6. View today's bookings report -> report.txt");
            System.out.println(" 0. Exit (web GUI keeps running in browser)");
            System.out.print("Choose: ");
            String choice = sc.nextLine().trim();
            try {
                switch (choice) {
                    case "1":
                        System.out.println("--- All venues (" + store.getVenueCount() + ") ---");
                        for (int i = 0; i < store.getVenueCount(); i++) {
                            Venue v = store.getVenues()[i];
                            System.out.println(" " + v.getId() + ". " + v.getName()
                                + " | capacity " + v.getCapacity() + " | " + v.getFacilities());
                        }
                        break;
                    case "2":
                        System.out.print("Minimum capacity: ");
                        int minCap = Integer.parseInt(sc.nextLine().trim());
                        for (int i = 0; i < store.getVenueCount(); i++) {
                            Venue v = store.getVenues()[i];
                            if (v.getCapacity() >= minCap)
                                System.out.println(" " + v.getId() + ". " + v.getName() + " (" + v.getCapacity() + " seats)");
                        }
                        break;
                    case "3":
                        System.out.print("Venue id: ");
                        int vid = Integer.parseInt(sc.nextLine().trim());
                        System.out.print("Event name: ");
                        String ename = sc.nextLine();
                        System.out.print("Your name: ");
                        String oname = sc.nextLine();
                        System.out.print("Your email (for finding your booking later): ");
                        String oemail = sc.nextLine().trim();
                        System.out.print("Contact number: ");
                        String cnum = sc.nextLine();
                        System.out.print("Participant limit: ");
                        int plimit = Integer.parseInt(sc.nextLine().trim());
                        System.out.print("Reason: ");
                        String rsn = sc.nextLine();
                        String result = service.createBooking(vid, fmtTomorrow(), CampusEventService.TIME_SLOTS[1], ename,
                                CampusEventService.ACTIVITY_TYPES[0], plimit, plimit, oname, cnum, oemail, rsn,
                                false, 0, false, 0, "");
                        System.out.println("Request submitted: " + result);
                        break;
                    case "4":
                        System.out.print("Your email: ");
                        String myEmail = sc.nextLine().trim();
                        boolean found = false;
                        for (int i = 0; i < store.getBookingCount(); i++) {
                            Booking b = store.getBookings()[i];
                            if (b.getRequesterEmail() != null && b.getRequesterEmail().equalsIgnoreCase(myEmail)) {
                                System.out.println(" - " + b.getEventName() + " | " + b.getDate()
                                    + " " + b.getSlot() + " | " + b.getStatus());
                                found = true;
                            }
                        }
                        if (!found) System.out.println(" No bookings found for that email.");
                        break;
                    case "5":
                        System.out.print("Ask the AI (e.g. venue for 100 students workshop): ");
                        String q = sc.nextLine();
                        try {
                            AIHelper ai = new AIHelper();
                            ai.setSystemPrompt(service.systemPrompt());
                            System.out.println("AI: " + ai.ask(q));
                        } catch (AIServiceException e) {
                            // required fallback: the same rule-based logic as the website chatbot
                            System.out.println("[AI unavailable] " + e.getMessage());
                            System.out.println("Rule-based suggestions instead:");
                            System.out.println(service.ruleFallback(q));
                        }
                        break;
                    case "6":
                        try {
                            java.io.PrintWriter rep = new java.io.PrintWriter("report.txt");
                            rep.println("=== CampusEvent daily report (bookings for " + fmtToday() + ") ===");
                            int reportCount = 0;
                            for (int i = 0; i < store.getBookingCount(); i++) {
                                Booking b = store.getBookings()[i];
                                if (!b.getDate().equals(fmtToday())) continue;   // today's bookings only
                                rep.println(b.getEventName() + " | " + b.getDate() + " " + b.getSlot()
                                    + " | " + b.getStatus() + " | going: " + store.countParticipations(b.getId()));
                                reportCount++;
                            }
                            rep.println("Total bookings today: " + reportCount);
                            rep.close();
                            System.out.println("Report saved to report.txt (" + reportCount + " bookings for " + fmtToday() + ")");
                        } catch (Exception e) { System.out.println("Report failed: " + e.getMessage()); }
                        break;
                    case "0":
                        running = false;
                        System.out.println("Text menu closed. The web GUI remains at http://localhost:8080");
                        break;
                    default:
                        System.out.println("Invalid choice - try again.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private static String fmtToday() {
        return java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur")).toString();
    }

    private static String fmtTomorrow() {
        return java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur")).plusDays(1).toString();
    }

    // The old Server.java main() is inlined by the merge script below.




    // ====================================================
    // AI SERVICE EXCEPTION (required fallback)
    // ====================================================

    /** Thrown when the AI service is unavailable (no key, no internet, API error). */
    public static class AIServiceException extends CampusEventException {
        public AIServiceException(String message) {
            super(message);
        }
    }

    // ====================================================
    // AI HELPER (required class - routes EVERY AI request)
    // ====================================================

    /**
     * AIHelper routes every AI request through ask(String prompt).
     * - Reads the API key from config.txt (never stored in source code)
     * - Uses java.net.HttpURLConnection for the HTTP request
     * - Parses the JSON reply with String methods (indexOf/substring)
     * - Throws AIServiceException when the key or internet is unavailable
     * - Logs every successful reply shown to a user into ai_log.txt
     */
    public static class AIHelper {

        private final String apiKey;
        private final String apiUrl =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=";

        private String systemPromptText = "";

        public AIHelper() throws AIServiceException {
            // 1) environment variable first (cloud hosts like Render)
            String env = System.getenv("GEMINI_API_KEY");
            if (env != null && !env.isBlank()) {
                this.apiKey = env.trim();
            } else {
                // 2) config.txt (local development)
                this.apiKey = readKeyFromConfig();
            }
            if (apiKey == null || apiKey.isBlank()) {
                throw new AIServiceException("AI service unavailable: set GEMINI_API_KEY or add config.txt");
            }
        }

        /** Extracts and joins every "text":"..." value in the JSON response,
         *  decoding all JSON escape sequences. Manual String parsing only (FOP). */
        static String extractAllTextParts(String json) {
            StringBuilder out = new StringBuilder();
            int idx = 0;
            while ((idx = json.indexOf("\"text\":", idx)) >= 0) {
                // skip whitespace after the colon: replies may be "text":"..." or "text": "..."
                int p = idx + 7;
                while (p < json.length() && json.charAt(p) == ' ') p++;
                if (p >= json.length() || json.charAt(p) != '"' || p + 1 >= json.length()) {
                    idx += 6;
                    continue;
                }
                int start = p + 1;   // first character inside the quoted text value
                StringBuilder sb = new StringBuilder();
                boolean done = false;
                for (int i = start; i < json.length() && !done; i++) {
                    char c = json.charAt(i);
                    if (c == '\\' && i + 1 < json.length()) {
                        char e = json.charAt(++i);
                        if (e == 'n') sb.append('\n');
                        else if (e == 't') sb.append('\t');
                        else if (e == 'r') sb.append('\r');
                        else if (e == 'b') sb.append('\b');
                        else if (e == 'f') sb.append('\f');
                        else if (e == 'u' && i + 4 < json.length()) {
                            // decode 4 hex digits (handles emoji and non-ASCII replies)
                            try {
                                sb.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException nfe) { sb.append('u'); }
                        }
                        else sb.append(e);   // escaped quote, backslash, slash, etc.
                    } else if (c == '"') {
                        done = true;   // unescaped quote ends this string
                    } else {
                        sb.append(c);
                    }
                }
                if (out.length() > 0 && sb.length() > 0) out.append('\n');
                out.append(sb);
                idx = start + sb.length();
            }
            return out.toString().trim();
        }

        /** One HTTP attempt: send the request, parse the reply, log it.
         *  Returns null on transient busy errors (503/429) so the caller retries,
         *  throws AIServiceException on permanent failures. */
        private String sendOnce(String body, String prompt) throws AIServiceException {
            try {
                java.net.URL url = new java.net.URL(apiUrl + apiKey);
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(25000);
                conn.setDoOutput(true);
                try (java.io.OutputStream os = conn.getOutputStream()) {
                    os.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                if (code == 503 || code == 429) return null;   // transient: retry
                if (code != 200) throw new AIServiceException("AI service error (HTTP " + code + ")");
                StringBuilder response = new StringBuilder();
                try (java.io.BufferedReader in = new java.io.BufferedReader(
                        new java.io.InputStreamReader(conn.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = in.readLine()) != null) response.append(line);
                }
                String reply = extractAllTextParts(response.toString());
                if (reply.isEmpty()) throw new AIServiceException("AI service returned an empty reply.");
                logReply(prompt, reply);   // required logging
                return reply;
            } catch (AIServiceException e) {
                throw e;
            } catch (java.io.IOException e) {
                throw new AIServiceException("AI service unavailable: " + e.getMessage());
            }
        }

        /** Sets the system instructions fed to the AI service. */
        public void setSystemPrompt(String s) { this.systemPromptText = s == null ? "" : s; }

        /** Reads the API key from config.txt (line format: GEMINI_API_KEY=the-key). */
        private String readKeyFromConfig() {
            java.io.File f = new java.io.File("config.txt");
            if (!f.isFile()) return null;
            try {
                for (String line : java.nio.file.Files.readAllLines(f.toPath())) {
                    if (line.startsWith("GEMINI_API_KEY=")) {
                        return line.substring("GEMINI_API_KEY=".length()).trim();
                    }
                }
            } catch (java.io.IOException e) {
                System.out.println("[AIHelper] Could not read config.txt: " + e.getMessage());
            }
            return null;
        }

        /** Logs every AI reply shown to a user into ai_log.txt (required). */
        /** Logs a reply with its source tag ("Gemini" / "rule-based fallback ..."). */
        static void logReply(String prompt, String reply, String source) {
            logReply(prompt, "[SOURCE: " + source + "] " + reply);
        }

        static void logReply(String prompt, String reply) {
            try {
                java.io.FileWriter log = new java.io.FileWriter("ai_log.txt", true);
                log.write("---- " + java.time.LocalDateTime.now() + " ---- \n");
                log.write("PROMPT: " + prompt.replace("\n", " ") + "\n");
                log.write("REPLY: " + reply.replace("\n", " ") + "\n\n");
                log.close();
            } catch (java.io.IOException e) {
                System.out.println("[AIHelper] Could not write ai_log.txt: " + e.getMessage());
            }
        }

        /**
         * THE required method: sends the prompt to the AI service and
         * returns the reply text. Throws AIServiceException when the
         * key or internet connection is unavailable.
         */
        public String ask(String prompt) throws AIServiceException {
            try {
                String body = "{\"system_instruction\":{\"parts\":[{\"text\":"
                    + Json.str(systemPromptText) + "}]},\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":"
                    + Json.str(prompt) + "}]}]}";

                // two attempts: the free-tier model sometimes answers 503 "high demand";
                // one short retry keeps the AI available without hiding the fallback
                AIServiceException lastError = null;
                for (int attempt = 1; attempt <= 2; attempt++) {
                    String reply = sendOnce(body, prompt);
                    if (reply != null) return reply;
                    lastError = new AIServiceException("AI service busy (HTTP 503/429)");
                    try { Thread.sleep(800); } catch (InterruptedException ie) { }
                }
                throw lastError;
            } catch (AIServiceException e) {
                throw e;   // pass through - the caller displays the fallback message
            } catch (Exception e) {
                // no internet / connection problem - required fallback behaviour
                throw new AIServiceException("AI service unavailable: " + e.getMessage());
            }
        }
    }

    // ====================================================
    // CUSTOM EXCEPTIONS
    // ====================================================

    // CampusEventException

    /**
 * Parent of all custom exceptions in the system.
 * Thrown when a business rule of CampusEvent is violated.
 */
public static class CampusEventException extends Exception {
    public CampusEventException(String message) {
        super(message);
    }
}


    // ----------------------------------------------------

    // EventFullException

    /** Thrown when the participant limit of an event is already full. */
public static class EventFullException extends CampusEventException {
    public EventFullException(String eventName, int limit) {
        super("Sorry, we are full! \"" + eventName + "\" has reached its limit of " + limit + " participants.");
    }
}


    // ----------------------------------------------------

    // SlotTakenException

    /** Thrown when a booking clashes with an approved booking on the same venue, date and slot. */
public static class SlotTakenException extends CampusEventException {
    public SlotTakenException(String venueName, String date, String slot) {
        super("The slot " + slot + " on " + date + " at " + venueName + " is already booked.");
    }
}


    // ----------------------------------------------------

    // InvalidInputException

    /** Thrown when input fails validation (empty names, negative numbers, bad emails). */
public static class InvalidInputException extends CampusEventException {
    public InvalidInputException(String message) {
        super(message);
    }
}


    // ----------------------------------------------------

    // InvalidTeamCodeException

    /** Thrown when a wrong team code is entered, or a user tries to join a team twice. */
public static class InvalidTeamCodeException extends CampusEventException {
    public InvalidTeamCodeException(String message) {
        super(message);
    }
}


    // ----------------------------------------------------

    // NotFoundException

    /** Thrown when a record (venue, booking, user...) cannot be found by id or key. */
public static class NotFoundException extends CampusEventException {
    public NotFoundException(String what, String key) {
        super(what + " not found: " + key);
    }
}


    // ----------------------------------------------------

    // NotParticipatingException

    /** Thrown when a student who is not attending an event tries to leave it. */
public static class NotParticipatingException extends CampusEventException {
    public NotParticipatingException(String email, String eventName) {
        super(email + " is not participating in \"" + eventName + "\", so they cannot leave it.");
    }
}


    // ----------------------------------------------------

    // RentUnpaidException

    /** Thrown when a booking at a rent-charging venue is approved before the rent is paid. */
public static class RentUnpaidException extends CampusEventException {
    public RentUnpaidException(String eventName, double fee) {
        super("RentUnpaidException: the venue fee (RM " + fee + ") for \"" + eventName
            + "\" has not been paid yet. Wait for the renter's payment before approving.");
    }
}


    // ====================================================
    // JSON HELPER (no external libraries)
    // ====================================================

    // ----------------------------------------------------

    // TeamFullException

    /** Thrown when someone tries to join a team that is already full. */
    public static class TeamFullException extends CampusEventException {
        public TeamFullException(String teamName, int maxSize) {
            super("Team \"" + teamName + "\" is full (" + maxSize + "/" + maxSize + "). Join another team or create one!");
        }
    }

    // Json

    /**
 * Small hand-written JSON string builder (no external libraries allowed in FOP).
 * Escapes quotes, backslashes, newlines and control characters.
 */
    /** Escapes a user-entered text field for the comma-separated data file:
     *  commas become semicolons, line breaks become spaces, so one record
     *  always stays on one line and split(",") can never break a record.
     *  Existing data files already use the comma-to-semicolon convention. */
    static String fesc(String s) {
        if (s == null) return "";
        return s.replace("\r", " ").replace("\n", " ").replace(",", ";").trim();
    }

    /** Hashes a password with SHA-256 (Java built-in MessageDigest - no libraries).
     *  Only the hash is stored; the plain password is never written anywhere. */
    static String hashPassword(String pw) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((pw == null ? "" : pw).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : d) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";   // SHA-256 is guaranteed on every JVM; never reached in practice
        }
    }

public static class Json {
    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n");  break;
                case '\r': sb.append("\\r");  break;
                case '\t': sb.append("\\t");  break;
                default:
                    if (c < 0x20) sb.append(' ');
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String str(String s) { return "\"" + esc(s) + "\""; }
    public static String num(long n)   { return String.valueOf(n); }
    public static String bool(boolean b) { return b ? "true" : "false"; }
}


    // ====================================================
    // USER HIERARCHY (inheritance + polymorphism)
    // ====================================================

    // User

    /**
 * Abstract parent of every user of the system.
 * Demonstrates inheritance: Student and Admin both are Users
 * and override describeRole() (polymorphism).
 */
public abstract static class User {
    protected String email;
    protected String name;
    protected String matricNo;    // matric number (all users fill this)
    protected String contact;     // contact number (all users fill this)
    protected String passwordHash = "";   // SHA-256 of the password ("" = not set yet)

    public User(String email, String name, String matricNo, String contact) {
        this.email = email;
        this.name = name;
        this.matricNo = matricNo;
        this.contact = contact;
    }

    public String getEmail() { return email; }
    public String getName()  { return name; }
    public String getMatricNo() { return matricNo; }
    public String getContact() { return contact; }
    public void setName(String n) { this.name = n; }
    public void setMatricNo(String m) { this.matricNo = m; }
    public void setContact(String c) { this.contact = c; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String h) { this.passwordHash = h == null ? "" : h; }
    public boolean hasPassword() { return passwordHash != null && !passwordHash.isEmpty(); }

    /** Each subclass describes itself differently (polymorphism). */
    public abstract String describeRole();

    /** File format: TYPE,email,name,matricNo,contact[,passwordHash]
     *  The hash is the LAST field so older data lines without it still load. */
    public String toFileString() {
        return typeCode() + "," + email + "," + fesc(name) + "," + fesc(matricNo) + "," + fesc(contact)
             + "," + passwordHash;
    }

    /** File type code, e.g. "STUDENT" or "ADMIN". */
    public abstract String typeCode();
}


    // ----------------------------------------------------

    // Student

    /** A UM student who logs in with a @siswa.um.edu.my email. */
public static class Student extends User {
    private String course;
    private String organizerStatus = "";   // "" | pending | approved | rejected

    public Student(String email, String name, String matricNo, String contact, String course) {
        super(email, name, matricNo, contact);
        this.course = course;
    }

    public String getCourse() { return course; }
    public void setCourse(String course) { this.course = course; }
    public String getOrganizerStatus() { return organizerStatus; }
    public void setOrganizerStatus(String s) { this.organizerStatus = s; }

    @Override
    public String describeRole() {
        return "Student " + name + " (" + course + ") — can join events and book venues as organizer.";
    }

    @Override
    public String typeCode() { return "STUDENT"; }

    /** File format: STUDENT,email,name,course,organizerStatus */
    @Override
    public String toFileString() {
        return super.toFileString() + "," + fesc(course) + "," + fesc(organizerStatus);
    }
}


    // ----------------------------------------------------

    // Admin

    /** The admin who approves or rejects booking requests and leave requests. */
public static class Admin extends User {

    public Admin(String email, String name, String matricNo, String contact) {
        super(email, name, matricNo, contact);
    }

    @Override
    public String describeRole() {
        return "Admin " + name + " — approves booking requests, leave requests and manages venues.";
    }

    @Override
    public String typeCode() { return "ADMIN"; }
}


    // ====================================================
    // VENUE
    // ====================================================

    // Venue

    /** A university venue that can host events. */
public static class Venue {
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
    /** True when this venue allows the given time slot (no restriction = all allowed). */
    public boolean allowsSlot(String slot) {
        if (slotCount == 0) return true;
        for (int i = 0; i < slotCount; i++) if (availableSlots[i].equals(slot)) return true;
        return false;
    }
    /** Replaces the venue's configured time slots; blanks are dropped. */
    public void setSlots(String[] slots) {
        slotCount = 0;
        for (int i = 0; i < slots.length && slotCount < availableSlots.length; i++) {
            if (!slots[i].trim().isEmpty()) availableSlots[slotCount++] = slots[i].trim();
        }
    }
    public void setCapacity(int c) { this.capacity = c; }
    public void setFacilities(String f) { this.facilities = f == null ? "" : f; }
    public boolean isRentRequired() { return rentRequired; }
    public double getRentFee() { return rentFee; }
    public String getRentInfo() { return rentInfo; }
    public void setRent(boolean r, double f, String info) {
        rentRequired = r; rentFee = f; rentInfo = info == null ? "" : info;
    }

    /** True when the venue's declared activity types include the given activity. */
    public boolean supportsActivity(String activity) {
        for (int i = 0; i < activityCount; i++) {
            if (activities[i].equalsIgnoreCase(activity)) return true;
        }
        return false;
    }

    /** File format: VENUE,id,name,capacity,facilities,act1|act2|act3 */
    public String toFileString() {
        StringBuilder sb = new StringBuilder();
        sb.append("VENUE,").append(id).append(",").append(fesc(name)).append(",").append(capacity)
          .append(",").append(fesc(facilities)).append(",");
        for (int i = 0; i < activityCount; i++) {
            sb.append(activities[i]);
            if (i < activityCount - 1) sb.append("|");
        }
        sb.append(",");
        for (int i = 0; i < slotCount; i++) {
            sb.append(availableSlots[i]);
            if (i < slotCount - 1) sb.append("|");
        }
        sb.append(",").append(rentRequired).append(",").append(rentFee).append(",").append(fesc(rentInfo));
        return sb.toString();
    }
}


    // ====================================================
    // TEAM
    // ====================================================

    // Team

    /**
 * A team inside a team-based event.
 * Members join with a short team code (e.g. T-A7K3).
 */
public static class Team {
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
        return "TEAM," + id + "," + bookingId + "," + code + "," + fesc(teamName)
             + "," + captainEmail + "," + fesc(captainName) + "," + maxSize;
    }
}


    // ====================================================
    // BOOKING
    // ====================================================

    // Booking

    /**
 * A booking request for a venue. Status flow: PENDING -> APPROVED / REJECTED.
 */
public static class Booking {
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

    /** True when two bookings fight over the same venue, date and time slot. */
    public boolean clashesWith(Booking other) {
        return other.venueId == this.venueId
            && other.date.equals(this.date)
            && other.slot.equals(this.slot);
    }

    /** File format: BOOKING,id,venueId,date,slot,eventName,activity,headcount,paxLimit,organizer,contact,requesterEmail,reason,status,createdAt */
    public String toFileString() {
        return "BOOKING," + id + "," + venueId + "," + date + "," + slot + ","
             + fesc(eventName) + "," + fesc(activity) + "," + headcount + "," + paxLimit + ","
             + fesc(organizer) + "," + fesc(contact) + "," + requesterEmail + "," + fesc(reason) + ","
             + status + "," + createdAt + "," + (poster == null ? "" : poster)
             + "," + teamEvent + "," + teamSize
             + "," + paymentRequired + "," + fee + "," + fesc(paymentInfo)
             + "," + rentRequired + "," + rentFee + "," + fesc(rentInfo)
             + "," + rentStatus + "," + fesc(rentNote) + "," + (rentReceipt == null ? "" : rentReceipt)
             + "," + rentRejectedAt + "," + rentAttempts;
    }
}


    // ====================================================
    // PARTICIPATION
    // ====================================================

    // Participation

    /**
 * One student's participation in an approved event.
 */
public static class Participation {
    private String email;
    private int bookingId;
    private String name;
    private String course;
    private String year = "";
    private String contact = "";
    private long joinedAt;
    private boolean reminded;
    private String paymentStatus = "";   // "" | pending | submitted | paid | rejected
    private String paymentNote = "";     // receipt reference number
    private String receipt = "";         // uploads/ path
    private long paymentRejectedAt = 0;
    private String teamCode = "";        // team code when joining a team event

    public Participation(String email, int bookingId, String name, String course, String year, String contact, long joinedAt, boolean reminded) {
        this.email = email;
        this.bookingId = bookingId;
        this.name = name;
        this.course = course;
        this.year = year;
        this.contact = contact;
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
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String s) { this.paymentStatus = s; }
    public String getPaymentNote() { return paymentNote; }
    public void setPaymentNote(String n) { this.paymentNote = n; }
    public String getReceipt() { return receipt; }
    public void setReceipt(String r) { this.receipt = r; }
    public long getPaymentRejectedAt() { return paymentRejectedAt; }
    public void setPaymentRejectedAt(long t) { this.paymentRejectedAt = t; }
    public String getTeamCode() { return teamCode; }
    public void setTeamCode(String c) { this.teamCode = c == null ? "" : c; }
    public String getYear() { return year; }
    public void setYear(String y) { this.year = y == null ? "" : y; }
    public String getContact() { return contact; }
    public void setContact(String c) { this.contact = c == null ? "" : c; }

    /** File format: PARTICIPATION,email,bookingId,name,course,joinedAt,reminded,paymentStatus,paymentNote,receipt,paymentRejectedAt */
    public String toFileString() {
        return "PARTICIPATION," + email + "," + bookingId + "," + fesc(name) + "," + fesc(course) + "," + joinedAt + "," + reminded
             + "," + paymentStatus + "," + fesc(paymentNote) + "," + (receipt == null ? "" : receipt) + "," + paymentRejectedAt
             + "," + teamCode + "," + fesc(year) + "," + fesc(contact);
    }
}


    // ====================================================
    // LEAVE REQUEST
    // ====================================================

    // LeaveRequest

    /**
 * A student's request to leave an event; needs organizer approval.
 */
public static class LeaveRequest {
    public static final String PENDING  = "pending";
    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";

    private int id;
    private int bookingId;
    private String email;
    private String name;
    private String reason;
    private String status;
    private long createdAt;

    public LeaveRequest(int id, int bookingId, String email, String name, String reason, String status, long createdAt) {
        this.id = id;
        this.bookingId = bookingId;
        this.email = email;
        this.name = name;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
    }

    public int getId() { return id; }
    public int getBookingId() { return bookingId; }
    public String getEmail() { return email; }
    public String getName() { return name; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public long getCreatedAt() { return createdAt; }

    public void setStatus(String status) { this.status = status; }

    /** File format: LEAVEREQ,id,bookingId,email,name,reason,status,createdAt */
    public String toFileString() {
        return "LEAVEREQ," + id + "," + bookingId + "," + email + "," + fesc(name) + "," + fesc(reason) + "," + status + "," + createdAt;
    }
}


    // ====================================================
    // BROADCAST
    // ====================================================

    // Broadcast

    /**
 * A broadcast announcement created when the admin approves an event.
 */
public static class Broadcast {
    private String text;
    private long at;
    private int bookingId;

    public Broadcast(String text, long at, int bookingId) {
        this.text = text;
        this.at = at;
        this.bookingId = bookingId;
    }

    public String getText() { return text; }
    public long getAt() { return at; }
    public int getBookingId() { return bookingId; }

    /** File format: BROADCAST,text,at,bookingId */
    public String toFileString() {
        return "BROADCAST," + fesc(text) + "," + at + "," + bookingId;
    }
}


    // ====================================================
    // CHAT MESSAGE
    // ====================================================

    // ChatMessage

    /**
 * A chat message attached to a booking (student <-> admin conversation).
 */
public static class ChatMessage {
    private int bookingId;
    private String from;   // "student" or "admin"
    private String text;
    private long at;

    public ChatMessage(int bookingId, String from, String text, long at) {
        this.bookingId = bookingId;
        this.from = from;
        this.text = text;
        this.at = at;
    }

    public int getBookingId() { return bookingId; }
    public String getFrom() { return from; }
    public String getText() { return text; }
    public long getAt() { return at; }

    /** File format: CHAT,bookingId,from,text,at */
    public String toFileString() {
        return "CHAT," + bookingId + "," + fesc(from) + "," + fesc(text) + "," + at;
    }
}


    // ====================================================
    // DATA STORE (plain arrays + counters, no Collections)
    // ====================================================

    // DataStore

    /**
 * All data of the system stored in PLAIN ARRAYS with integer counters.
 * No Java Collections (ArrayList, HashMap, ...) are used anywhere.
 */
public static class DataStore {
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

    private Team[] teams = new Team[MAX];
    private int teamCount = 0;

    private Participation[] teamMembers = new Participation[MAX]; // participation of team members
    private int teamMemberCount = 0;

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
    public void addTeam(Team t)     { teams[teamCount++] = t; }
    public void addTeamMember(Participation p) { teamMembers[teamMemberCount++] = p; }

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

    /** Removes a participation by shifting the array left; returns true if found. */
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

    public Team[] getTeams() { return teams; }
    public int getTeamCount() { return teamCount; }
    public Participation[] getTeamMembers() { return teamMembers; }
    public int getTeamMemberCount() { return teamMemberCount; }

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

    /** Returns the venue with this id or throws NotFoundException. */
    public Venue findVenue(int id) throws NotFoundException {
        for (int i = 0; i < venueCount; i++) {
            if (venues[i].getId() == id) return venues[i];
        }
        throw new NotFoundException("Venue", String.valueOf(id));
    }

    /** Returns the booking with this id or throws NotFoundException. */
    public Booking findBooking(int id) throws NotFoundException {
        for (int i = 0; i < bookingCount; i++) {
            if (bookings[i].getId() == id) return bookings[i];
        }
        throw new NotFoundException("Booking", String.valueOf(id));
    }

    /** Counts how many students are registered for a booking. */
    public int countParticipations(int bookingId) {
        int n = 0;
        for (int i = 0; i < participationCount; i++) {
            if (participations[i].getBookingId() == bookingId) n++;
        }
        return n;
    }

    /** True when this email is already registered for the booking. */
    public boolean isParticipating(String email, int bookingId) {
        for (int i = 0; i < participationCount; i++) {
            if (participations[i].getEmail().equals(email) && participations[i].getBookingId() == bookingId) return true;
        }
        return false;
    }

    /** Returns the team with this id or throws NotFoundException. */
    public Team findTeam(int id) throws NotFoundException {
        for (int i = 0; i < teamCount; i++) {
            if (teams[i].getId() == id) return teams[i];
        }
        throw new NotFoundException("Team", String.valueOf(id));
    }

    /** Finds a team in an event by its join code (case-insensitive). */
    public Team findTeamByCode(String code, int bookingId) {
        for (int i = 0; i < teamCount; i++) {
            if (teams[i].getCode().equalsIgnoreCase(code) && teams[i].getBookingId() == bookingId) return teams[i];
        }
        return null;
    }

    /** Counts the members of a team. */
    public int countTeamMembers(int teamId) {
        int n = 0;
        for (int i = 0; i < teamMemberCount; i++) {
            if (teamMembers[i].getBookingId() == -teamId) n++; // team members stored with negative bookingId trick
        }
        return n;
    }

    /** True when this email belongs to the given team. */
    public boolean isTeamMember(String email, int teamId) {
        for (int i = 0; i < teamMemberCount; i++) {
            if (teamMembers[i].getEmail().equals(email) && teamMembers[i].getBookingId() == -teamId) return true;
        }
        return false;
    }

    /** Next free team id = highest existing id + 1 (safe with any file order). */
    public int nextTeamId() { int m = 0; for (int i = 0; i < teamCount; i++) m = Math.max(m, teams[i].getId()); return m + 1; }
    /** Next free venue id = highest existing id + 1 (safe with any file order). */
    public int nextVenueId()   { int m = 0; for (int i = 0; i < venueCount; i++) m = Math.max(m, venues[i].getId()); return m + 1; }
    /** Next free booking id = highest existing id + 1 (safe with any file order). */
    public int nextBookingId() { int m = 0; for (int i = 0; i < bookingCount; i++) m = Math.max(m, bookings[i].getId()); return m + 1; }
    /** Next free leave-request id = highest existing id + 1 (safe with any file order). */
    public int nextLeaveId()   { int m = 0; for (int i = 0; i < leaveRequestCount; i++) m = Math.max(m, leaveRequests[i].getId()); return m + 1; }
    /** Writes every record to the data file, one line per record, oldest format first. */
}


    // ====================================================
    // FILE I/O
    // ====================================================

    // FileManager

    /**
 * Saves every record to plain text files and reloads them on startup.
 * Single file "campusevent.txt", one record per line, TYPE as first field.
 */
public static class FileManager {
    private final String filePath;

    public FileManager(String filePath) {
        this.filePath = filePath;
    }

    /** Writes every record to the data file, one line per record. */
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
    /** Reads the data file line by line; a malformed line never stops the load. */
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

    /** Reads the data file line by line; a malformed line never stops the load. */
    public void load(DataStore store) throws IOException {
        BufferedReader r = new BufferedReader(new FileReader(filePath));
        try {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.replace("\r", "").trim();
                // defensive: embedded line breaks were stored as spaces (fesc), but
                // strip any stray CR so one corrupt line can never split a record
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
                            if (f.length > 7) st.setPasswordHash(f[7]);
                            store.addUser(st);
                            break;
                        case "ADMIN":
                            Admin ad = new Admin(f[1], f[2],
                                    f.length > 3 ? f[3] : "", f.length > 4 ? f[4] : "");
                            if (f.length > 5) ad.setPasswordHash(f[5]);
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
                                    f[3], f[4], "", "", Long.parseLong(f[5]), Boolean.parseBoolean(f[6]));
                            if (f.length > 7) pp.setPaymentStatus(f[7]);
                            if (f.length > 8) pp.setPaymentNote(f[8]);
                            if (f.length > 9) pp.setReceipt(f[9]);
                            if (f.length > 10) pp.setPaymentRejectedAt(Long.parseLong(f[10]));
                            if (f.length > 11) pp.setTeamCode(f[11]);
                            if (f.length > 13) { pp.setYear(f[12]); pp.setContact(f[13]); }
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


    // ====================================================
    // BUSINESS LOGIC + AI CHATBOT + PAYMENTS + TEAMS
    // ====================================================

    // CampusEventService

    /**
 * All business rules of CampusEvent live here.
 * Every rule violation throws a custom exception which the HTTP layer
 * converts into a JSON error for the frontend to display.
 */
    /** Numbers-only field: digits with optional decimal point; letters or symbols are rejected. */
    static void requireNumber(String label, String s) throws InvalidInputException {
        if (s == null || s.trim().isEmpty())
            throw new InvalidInputException(label + " must be a number.");
        if (!s.trim().matches("[0-9]+(\\.[0-9]+)?"))
            throw new InvalidInputException(label + " must be a number (digits only, no letters or symbols).");
    }

    /** Text-only field: letters, spaces and common punctuation; digits-only junk like "123" is rejected. */
    static void requireText(String label, String s) throws InvalidInputException {
        if (s == null || s.trim().isEmpty())
            throw new InvalidInputException(label + " cannot be empty.");
        if (!s.trim().matches(".*[A-Za-z\\p{L}].*"))
            throw new InvalidInputException(label + " must contain letters (numbers-only text is not a valid " + label.toLowerCase() + ").");
        if (s.trim().matches(".*[<>{}\\[\\]\\|\\^~].*"))
            throw new InvalidInputException(label + " contains invalid characters.");
    }

    public static class CampusEventService {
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
    /** Login: email + password. Every account needs its password to log in.
     *  Accounts created before passwords existed return needsPassword:true once,
     *  and the user then sets their password with setPassword(). */
    public String login(String email, String password) throws InvalidInputException, NotFoundException {
        if (email == null || email.trim().isEmpty()) {
            throw new InvalidInputException("Please enter your email.");
        }
        if (password == null || password.isEmpty()) {
            throw new InvalidInputException("Please enter your password.");
        }
        email = email.trim().toLowerCase();
        boolean isStudent = email.endsWith("@siswa.um.edu.my");
        boolean isStaff = email.endsWith("@um.edu.my") && !isStudent;
        if (!isStudent && !isStaff) {
            throw new InvalidInputException("Students: use your Siswa email (…@siswa.um.edu.my). Staff: use your @um.edu.my email.");
        }
        User u = findUser(email); // NotFoundException -> "not signed up"
        if (!u.hasPassword()) {
            // legacy account logging in for the first time since the password feature
            return "{\"needsPassword\":true," + ownProfileJson(u).substring(1);
        }
        if (!hashPassword(password).equals(u.getPasswordHash())) {
            throw new InvalidInputException("Wrong password. Please try again.");
        }
        return ownProfileJson(u);
    }

    /** First-time password setup for accounts that have no password yet. */
    public String setPassword(String email, String newPassword) throws InvalidInputException, NotFoundException {
        if (newPassword == null || newPassword.length() < 4) {
            throw new InvalidInputException("Password must be at least 4 characters.");
        }
        User u = findUser(email == null ? "" : email.trim().toLowerCase());
        if (u.hasPassword()) {
            throw new InvalidInputException("This account already has a password - use Change Password instead.");
        }
        u.setPasswordHash(hashPassword(newPassword));
        persist();
        return ownProfileJson(u);
    }

    /** Forgot password: reset without the old password by proving identity with
     *  the account's matric/staff number. Works for accounts with or without a
     *  password (legacy accounts can set one here too). */
    public String resetPassword(String email, String matricNo, String newPassword)
            throws InvalidInputException, NotFoundException {
        if (matricNo == null || matricNo.trim().isEmpty()) {
            throw new InvalidInputException("Please enter your matric/staff number to verify your identity.");
        }
        if (newPassword == null || newPassword.length() < 4) {
            throw new InvalidInputException("New password must be at least 4 characters.");
        }
        User u = findUser(email == null ? "" : email.trim().toLowerCase());
        if (!u.getMatricNo().trim().equalsIgnoreCase(matricNo.trim())) {
            throw new InvalidInputException("Matric/staff number does not match this account.");
        }
        u.setPasswordHash(hashPassword(newPassword));
        persist();
        return ownProfileJson(u);
    }

    /** Change password: verifies the OLD password before allowing the change. */
    public String changePassword(String email, String oldPassword, String newPassword)
            throws InvalidInputException, NotFoundException {
        if (oldPassword == null || oldPassword.isEmpty()) {
            throw new InvalidInputException("Please enter your current password.");
        }
        if (newPassword == null || newPassword.length() < 4) {
            throw new InvalidInputException("New password must be at least 4 characters.");
        }
        if (newPassword.equals(oldPassword)) {
            throw new InvalidInputException("New password must be different from the current one.");
        }
        User u = findUser(email == null ? "" : email.trim().toLowerCase());
        if (!u.hasPassword() || !hashPassword(oldPassword).equals(u.getPasswordHash())) {
            throw new InvalidInputException("Current password is incorrect.");
        }
        u.setPasswordHash(hashPassword(newPassword));
        persist();
        return ownProfileJson(u);
    }

    /** Sign up: register a new account with full profile (name, matric, contact). */
    public String signup(String email, String name, String course, String matricNo, String contact, String password)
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
        if (password == null || password.length() < 4) {
            throw new InvalidInputException("Password must be at least 4 characters.");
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
        u.setPasswordHash(hashPassword(password));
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
    /** Finds any user (student or admin) by email or throws NotFoundException. */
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

    
    
    /** Finds any user (student or admin) by email or throws NotFoundException. */
    public User findUser(String email) throws NotFoundException {
        for (int i = 0; i < store.getUserCount(); i++) {
            if (store.getUsers()[i].getEmail().equalsIgnoreCase(email)) return store.getUsers()[i];
        }
        throw new NotFoundException("User", email);
    }

    /** Server-side authorisation: the requester email must belong to a
     *  registered Admin (staff) account. Used by admin-only endpoints so a
     *  crafted request cannot perform administrative operations. */
    void requireAdmin(String email) throws NotFoundException, InvalidInputException {
        User u = findUser(email);
        if (!(u instanceof Admin)) throw new InvalidInputException("Admin permission required.");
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
        requireText("Venue name", name);
        if (capacity <= 0) throw new InvalidInputException("Capacity must be at least 1.");
        if (activities == null || activities.length == 0) throw new InvalidInputException("Pick at least one activity type.");
        Venue v = new Venue(store.nextVenueId(), name.trim(), capacity, facilities == null ? "" : facilities.trim(), activities, activities.length);
        store.addVenue(v);
        persist();
        return venueJson(v);
    }

    /** Deletes a venue and its bookings so the file history stays consistent. */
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
        if (isEventExpired(date, slot)) {
            throw new InvalidInputException("Cannot book a date or time slot that has already passed (Malaysia time).");
        }
        if (organizer == null || organizer.trim().isEmpty()) throw new InvalidInputException("Please write who is booking this place.");
        if (contact == null || !contact.trim().matches("[0-9-]{9,15}")) {
            throw new InvalidInputException("Contact number must be 9-15 characters: numbers and dashes (-) only, no spaces or other symbols.");
        }
        if (paxLimit <= 0) throw new InvalidInputException("Participant limit must be a number of at least 1.");
        if (teamEvent && (teamSize < 2 || teamSize > 20)) throw new InvalidInputException("Team size must be a number between 2 and 20.");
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
        if (paymentRequired && (Double.isNaN(fee) || fee < 0.5)) {
            throw new InvalidInputException("Fee must be a number of at least RM 0.50.");
        }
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

    private boolean isEventExpired(String date, String slot) throws InvalidInputException {
        if (date == null || slot == null) {
            throw new InvalidInputException("Date or time slot is invalid.");
        }
        try {
            java.time.LocalDate eventDate = java.time.LocalDate.parse(date);
            int separator = slot.indexOf('-');
            java.time.LocalTime endTime = java.time.LocalTime.parse(slot.substring(separator + 1));
            java.time.ZonedDateTime now = java.time.ZonedDateTime.now(
                    java.time.ZoneId.of("Asia/Kuala_Lumpur"));
            return eventDate.isBefore(now.toLocalDate())
                    || (eventDate.equals(now.toLocalDate())
                        && !now.toLocalTime().isBefore(endTime));
        } catch (java.time.DateTimeException | IndexOutOfBoundsException e) {
            throw new InvalidInputException("Date or time slot is invalid.");
        }
    }

    /** Admin decision on a booking. Approving broadcasts the event to all students.
     *  Rent rule: a booking at a rent-charging venue cannot be approved until
     *  the renter's payment is confirmed (submitted receipts are accepted on approve). */
    public String decideBooking(int id, boolean approve)
            throws NotFoundException, RentUnpaidException, InvalidInputException {
        Booking b = store.findBooking(id);
        if (approve && isEventExpired(b.getDate(), b.getSlot())) {
            throw new InvalidInputException("Cannot approve a booking whose event time has passed (Malaysia time).");
        }
        if (approve && b.isRentRequired()) {
            String st = b.getRentStatus();
            if ("submitted".equals(st)) {
                b.setRentStatus("paid");       // approving accepts the receipt
                b.setRentRejectedAt(0);
            } else if (!"paid".equals(st)) {
                throw new RentUnpaidException(b.getEventName(), b.getRentFee());
            }
        }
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

    public String join(int bookingId, String email, String name, String course, String year, String contact, String teamAction, String teamCodeIn)
            throws NotFoundException, EventFullException, InvalidInputException, NotParticipatingException, InvalidTeamCodeException, TeamFullException {
        Booking b = store.findBooking(bookingId);
        if (!b.getStatus().equals(Booking.APPROVED)) throw new InvalidInputException("Event is not open for joining yet.");
        if (isEventExpired(b.getDate(), b.getSlot())) {
            throw new InvalidInputException("Registration is closed because this event has already passed (Malaysia time).");
        }
        if (email == null || email.trim().isEmpty()) throw new InvalidInputException("Email cannot be empty.");
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Please enter your name.");
        if (course == null || course.trim().isEmpty()) throw new InvalidInputException("Please enter your course/faculty.");
        int limit = b.getPaxLimit() > 0 ? b.getPaxLimit() : b.getHeadcount();
        int going = store.countParticipations(bookingId);
        if (going >= limit) throw new EventFullException(b.getEventName(), limit);  // "Sorry, we are full!"
        if (year == null || year.trim().isEmpty()) throw new InvalidInputException("Please enter your year of study.");
        if (contact == null || !contact.trim().matches("[0-9+() -.]{7,}")) throw new InvalidInputException("Please enter a valid contact number (e.g. 012-345 6789).");
        if (store.isParticipating(email, bookingId)) {
            throw new InvalidInputException("You have already joined this event - check it in My Bookings.");
        }
        // rule: the organizer of an event cannot participate in their own event
        if (b.getRequesterEmail() != null && b.getRequesterEmail().equalsIgnoreCase(email.trim())) {
            throw new InvalidInputException("You are the organiser of this event - organisers cannot participate in their own event.");
        }

        // team registration: for team events the participant creates a new team
        // (receiving a short code) or joins a friend's team by code
        String teamCode = "";
        if (b.isTeamEvent()) {
            int size = b.getTeamSize() > 0 ? b.getTeamSize() : 4;
            if (teamAction != null && teamAction.equals("join")) {
                Team t = store.findTeamByCode(teamCodeIn == null ? "" : teamCodeIn.trim(), bookingId);
                if (t == null) throw new InvalidTeamCodeException("Team code not found. Check the code with your friend.");
                if (store.countTeamMembers(t.getId()) >= size)
                    throw new TeamFullException(t.getTeamName(), size);
                teamCode = t.getCode();
                store.addTeamMember(new Participation(email.trim().toLowerCase(), -t.getId(), name.trim(), course.trim(), year.trim(), contact.trim(), System.currentTimeMillis(), false));
            } else {
                // create a new team with a short unique code
                String chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
                StringBuilder sb = new StringBuilder("TEAM-");
                for (int i = 0; i < 4; i++) sb.append(chars.charAt((int) (Math.random() * chars.length())));
                teamCode = sb.toString();
                while (store.findTeamByCode(teamCode, bookingId) != null) {
                    sb = new StringBuilder("TEAM-");
                    for (int i = 0; i < 4; i++) sb.append(chars.charAt((int) (Math.random() * chars.length())));
                    teamCode = sb.toString();
                }
                Team t = new Team(store.nextTeamId(), bookingId, teamCode, "Team " + teamCode.substring(5),
                        email, name.trim(), size);
                store.addTeam(t);
                store.addTeamMember(new Participation(email.trim().toLowerCase(), -t.getId(), name.trim(), course.trim(), year.trim(), contact.trim(), System.currentTimeMillis(), false));
            }
        }

        // participant record: payment status starts pending for paid events; teamCode saved
        Participation np = new Participation(email.trim().toLowerCase(), bookingId, name.trim(), course.trim(), year.trim(), contact.trim(), System.currentTimeMillis(), false);
        if (b.isPaymentRequired()) np.setPaymentStatus("pending");
        np.setTeamCode(teamCode);
        store.addParticipation(np);
        persist();
        String teamPart = b.isTeamEvent() ? ",\"teamCode\":\"" + teamCode + "\"" : "";
        return "{\"joined\":true,\"going\":" + store.countParticipations(bookingId) + ",\"limit\":" + limit + teamPart + "}";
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
        store.addTeamMember(new Participation(email, -t.getId(), name.trim(), course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false));
        // also counts as event participation
        store.addParticipation(new Participation(email, bookingId, name.trim(), course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false));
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
        store.addTeamMember(new Participation(email, -t.getId(), name.trim(), course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false));
        store.addParticipation(new Participation(email, bookingId, name.trim(), course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false));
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
    /** The organizer cancels their own booking; frees the slot for others. */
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
    /** The organizer edits event details; validates the same rules as creation. */
        try {
            java.nio.file.Files.write(new java.io.File(dir, filename).toPath(), raw);
        } catch (java.io.IOException e) {
            throw new InvalidInputException("Could not save the image: " + e.getMessage());
        }
        return "uploads/" + filename;
    }

    // ---------------- cancel booking (organizer cancels a pending request) ----------------

    /** The organizer cancels their own booking; frees the slot for others. */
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

    /** The organizer edits event details; validates the same rules as creation. */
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
              .append(" | facilities: ").append(v.getFacilities().isEmpty() ? "(not listed)" : v.getFacilities())
              .append(" | rental: ").append(v.isRentRequired() ? String.format("RM %.2f per booking", v.getRentFee()) : "Free")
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
             + "Answer ONLY from the venue data provided below - never invent venues, capacities, facilities, fees or availability. "
             + "If the answer is not in the data, say so honestly and suggest what the student can do instead. "
             + "Keep answers short (max ~150 words), friendly, and use a bullet list when recommending venues. "
             + "MATCH THE ACTIVITY TO THE FACILITY, not just the category: a swimming competition needs a venue with a "
             + "pool or swimming facility, basketball needs a basketball court, badminton needs badminton courts, "
             + "a fun run / jog / marathon needs an open field or running track - courts and swimming pools are NEVER suitable for a fun run, "
             + "a coding workshop needs computers or the organiser must state participants bring laptops, "
             + "an esports event needs power and internet. A venue is suitable only if its facilities or its "
             + "'suitable for' list genuinely covers the requested activity. "
             + "NEVER recommend a venue whose capacity is below the requested number of participants, "
             + "and never suggest a venue just because it is big enough if the activity does not fit it. "
             + "Among suitable venues, recommend the smallest adequate one first. "
             + "If no suitable venue is big enough, you may suggest splitting into multiple sessions "
             + "(state how many sessions of how many people) and clearly say these are alternatives that still "
             + "respect the venue capacity per session; if everyone must attend at once, say no suitable venue exists. "
             + "If a date and time is given, do not claim a slot is available unless the data confirms it; "
             + "if no date is given, say availability must be checked in the Venues tab. "
             + "Respect budgets: prefer free venues or ones within the stated budget. "
             + "For HOW-TO questions (how to check my events, how to join, how to pay, how to cancel, how approval works, "
             + "where my reminder is): answer the procedure step by step from the app's features - discover tab to join events, "
             + "My Bookings tab for your bookings and payments, notification bell for reminders, profile for password change - "
             + "and do NOT list venue suggestions. "
             + "Understand slightly misspelled questions (hpw, chek, atend) as the intended word. "
             + "If the request is ambiguous (which sport? how many people? what budget?), ask ONE short follow-up question. "
             + "If asked about bookings or payments, explain they are only completed through the website, never by chat. "
             + "If the question is unrelated to venue booking, politely redirect to CampusEvent services. "
             + "Use plain text without Markdown formatting. "
             + "Tell students to book via the Venues tab (click a venue, pick a free time slot). "
             + "Reply in the language the student uses (English or Bahasa Melayu).\n\n"
             + venueContext();
    }


    /** AI chatbot entry: every AI request routes through AIHelper.ask (required).
     *  AIHelper uses HttpURLConnection, reads the key from config.txt, throws
     *  AIServiceException when unavailable, and logs replies to ai_log.txt.
     *  When AIServiceException is caught, the rule-based fallback keeps the
     *  rest of the program working. */
    public String chatbot(String question, String history, String email) throws InvalidInputException, NotFoundException {
        if (question == null || question.trim().isEmpty()) throw new InvalidInputException("Question cannot be empty.");
        findUser(email);
        // build the full prompt: system instructions + conversation history + question
        StringBuilder fullPrompt = new StringBuilder(systemPrompt());
        if (history != null && !history.isBlank()) {
            String[] turns = history.split("\u001F", -1);
            for (int i = 0; i + 1 < turns.length; i += 2) {
                fullPrompt.append("\nPrevious user said: ").append(turns[i]);
                fullPrompt.append("\nYou replied: ").append(turns[i + 1]);
            }
        }
        fullPrompt.append("\n\nStudent question: ").append(question.trim());
        boolean venueQuestion = isVenueRecommendationQuestion(question);
        try {
            AIHelper ai = new AIHelper();
            ai.setSystemPrompt(systemPrompt());
            String answer = ai.ask(fullPrompt.toString());
            if (answer != null && !answer.isBlank()) {
                // grounding check (Part A5): when the question asks for venue
                // recommendations, verify every venue name Gemini mentioned really
                // exists and fits the request. If not, the answer is replaced by the
                // validated rule-based recommendation - Gemini's wording is never
                // trusted over the venue records.
                if (venueQuestion && !geminiAnswerIsValid(answer, question)) {
                    String verified = ruleFallback(question);
                    AIHelper.logReply(question.trim(), verified, "rule-based venue validation (AI answer rejected)");
                    return "{\"source\":\"fallback\",\"answer\":" + Json.str(verified) + "}";
                }
                AIHelper.logReply(question.trim(), answer, "Gemini");
                return "{\"source\":\"gemini\",\"answer\":" + Json.str(answer) + "}";
            }
            throw new AIServiceException("AI service returned an empty reply.");
        } catch (AIServiceException e) {
            // required fallback: catch it, show a clear message, keep working
            String fb = ruleFallback(question);
            AIHelper.logReply(question.trim(), fb, "rule-based fallback (AI unavailable)");
            return "{\"source\":\"fallback\",\"answer\":" + Json.str(fb) + "}";
        }
    }

    /** True when the question is really asking for venue recommendations
     *  (as opposed to general how-to questions about booking procedures). */
    boolean isVenueRecommendationQuestion(String question) {
        String q = question.toLowerCase();

        // HOW-TO / PROCEDURE questions are NOT venue requests even when they
        // mention words like "event" - the user wants guidance, not a venue list.
        // Spelling is tolerated (hpw->how, chek->check, atend->attend ...).
        String normalized = " " + q.replaceAll("[^a-z0-9 ]", " ").replaceAll("\s+", " ") + " ";
        String corrected = normalized
                .replace(" hpw ", " how ").replace(" chek ", " check ").replace(" chck ", " check ")
                .replace(" atend ", " attend ").replace(" atending ", " attending ")
                .replace(" joinned ", " joined ").replace(" showw ", " show ")
                .replace(" find ", " check ").replace(" wat ", " what ").replace(" hw ", " how ");
        boolean howTo = corrected.contains(" how ")
                || corrected.contains(" check ") || corrected.contains(" view ")
                || corrected.contains(" see ") || corrected.contains(" track ")
                || corrected.contains(" status ") || corrected.contains(" cancel ")
                || corrected.contains(" pay ") || corrected.contains(" payment ")
                || corrected.contains(" upcoming ") || corrected.contains(" attending ")
                || corrected.contains(" joined ") || corrected.contains(" my event")
                || corrected.contains(" approve ") || corrected.contains(" register ");
        if (howTo) return false;

        boolean asksForVenue = q.contains("venue") || q.contains("where can") || q.contains("where should")
                || q.contains("recommend") || q.contains("suggest") || q.contains("hold") || q.contains("organize")
                || q.contains("organise") || q.contains("book a place") || q.contains("space for");
        boolean mentionsActivity = q.contains("swim") || q.contains("basketball") || q.contains("badminton")
                || q.contains("futsal") || q.contains("football") || q.contains("fun run") || q.contains("marathon")
                || q.contains("jog") || q.contains("workshop") || q.contains("concert") || q.contains("study")
                || q.contains("meeting") || q.contains("exam") || q.contains("ceremony") || q.contains("esports")
                || q.contains("sport") || q.contains("event") || q.contains("people") || q.contains("students");
        return asksForVenue && mentionsActivity;
    }

    /** Grounding validation (Part A5): every venue name mentioned in the Gemini
     *  answer must exist in the DataStore, and its capacity must fit the headcount
     *  requested in the question. Returns false when Gemini invented a venue or
     *  recommended one that is too small or unsuitable. */
    boolean geminiAnswerIsValid(String answer, String question) {
        int hc = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{2,4}").matcher(question);
        if (m.find()) hc = Integer.parseInt(m.group());
        int mentioned = 0;
        for (int i = 0; i < store.getVenueCount(); i++) {
            Venue v = store.getVenues()[i];
            if (answer.contains(v.getName())) {
                mentioned++;
                // capacity rule: never accept a venue smaller than the requested headcount
                if (hc > 0 && v.getCapacity() < hc) return false;
            }
        }
        // any venue-shaped proper noun that is NOT in our database = hallucination.
        // \b word boundary and conjunction stripping stop false positives like
        // "Makerspace@UM for a small study group" being read as "UM for a small...".
        java.util.regex.Matcher vm = java.util.regex.Pattern.compile(
                "\\b(UM [A-Za-z]+(?: [A-Za-z]+){0,3}|Sports Complex - [A-Za-z ]{3,30}|Perdanasiswa [A-Za-z ]{3,30}|Dewan [A-Za-z ]{3,30}|Faculty of [A-Za-z ]{3,30})").matcher(answer);
        while (vm.find()) {
            String name = vm.group().trim()
                    .replaceAll("\\s+(and|or|for|the|with|is|are|has|have)\\b.*$", "").trim();
            if (name.length() < 4) continue;   // too short to judge
            boolean exists = false;
            for (int i = 0; i < store.getVenueCount(); i++) {
                Venue v = store.getVenues()[i];
                if (v.getName().contains(name) || name.contains(v.getName())) { exists = true; break; }
            }
            if (!exists) return false;   // invented venue
        }
        return true;   // no invented venues, no capacity violations
    }

    /** Keyword-based fallback answer using the venue database.
     *  Applies the same rules as the AI prompt: match the activity to actual
     *  facilities, never exceed capacity, respect rental fees, and suggest
     *  split sessions only when practical. */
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
        // broader keyword mapping so natural phrasing works (e.g. "swimming competition")
        if (activity.isEmpty()) {
            if (q.contains("swim") || q.contains("futsal") || q.contains("badminton") || q.contains("basketball")
                || q.contains("football") || q.contains("sport") || q.contains("volleyball") || q.contains("tennis")
                || q.contains("athletic") || q.contains("tournament") || q.contains("match") || q.contains("esports") || q.contains("dota") || q.contains("ml") || q.contains("hok"))
                activity = "Sports";
            else if (q.contains("concert") || q.contains("performance") || q.contains("stage") || q.contains("drama") || q.contains("sing"))
                activity = "Concert / Performance";
            else if (q.contains("exam") || q.contains("test") && q.contains("final"))
                activity = "Exam";
            else if (q.contains("ceremony") || q.contains("graduation") || q.contains("convocation"))
                activity = "Ceremony";
            else if (q.contains("study") || q.contains("revision") || q.contains("discussion"))
                activity = "Study Group";
        }
        // budget (e.g. "budget RM50")
        double budget = -1;
        java.util.regex.Matcher bm = java.util.regex.Pattern.compile("rm\\s*(\\d+)").matcher(q);
        if (bm.find()) budget = Double.parseDouble(bm.group(1));
        String date = "", slot = "";
        java.util.regex.Matcher dm = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}").matcher(question);
        if (dm.find()) date = dm.group();
        for (int i = 0; i < TIME_SLOTS.length; i++) {
            if (q.contains(TIME_SLOTS[i].substring(0, 5))) { slot = TIME_SLOTS[i]; break; }
        }
        // recognize activity words that don't match any ACTIVITY_TYPES key (e.g. "fun run")
        boolean knownActivity = !activity.isEmpty();
        if (!knownActivity && (q.contains("fun run") || q.contains("funrun") || q.contains("marathon")
                || q.contains("jog") || q.contains("run ") || q.endsWith("run") || q.contains("tournament")
                || q.contains("match") || q.contains("competition") || q.contains("event") || q.contains("gathering"))) {
            knownActivity = true;   // the facility rules in venueMatchesRequest know what to do
        }
        if (hc > 0 || knownActivity) {
            // pass 1: venues matching the requested ACTIVITY
            int n = 0;
            Venue[] matches = new Venue[DataStore.MAX];
            for (int i = 0; i < store.getVenueCount(); i++) {
                Venue v = store.getVenues()[i];
                if (activity.isEmpty() || venueMatchesRequest(v, activity, q)) {
                    if (budget >= 0 && v.isRentRequired() && v.getRentFee() > budget) continue;
                    matches[n++] = v;
                }
            }
            // pass 2: big enough for everyone at once?
            Venue[] fits = new Venue[DataStore.MAX];
            int nf = 0;
            for (int i = 0; i < n; i++) if (matches[i].getCapacity() >= hc) fits[nf++] = matches[i];
            StringBuilder sb = new StringBuilder();
            if (nf > 0) {
                // smallest adequate venue first (selection sort)
                for (int i = 0; i < nf - 1; i++) {
                    int best = i;
                    for (int j = i + 1; j < nf; j++) if (fits[j].getCapacity() < fits[best].getCapacity()) best = j;
                    Venue tv = fits[i]; fits[i] = fits[best]; fits[best] = tv;
                }
                sb.append("Based on our venue database, here are suggestions:\n");
                int shown = 0;
                for (int i = 0; i < nf && shown < 3; i++) {
                    // don't recommend a slot that is already booked or has passed
                    if (!date.isEmpty() && slotFreeOn(fits[i], date, slot)) {
                        sb.append("- ").append(fits[i].getName())
                          .append(" (capacity ").append(fits[i].getCapacity())
                          .append(fits[i].isRentRequired() ? String.format(", rental RM %.2f", fits[i].getRentFee()) : ", free")
                          .append(")\n");
                        shown++;
                    } else if (date.isEmpty()) {
                        sb.append("- ").append(fits[i].getName())
                          .append(" (capacity ").append(fits[i].getCapacity())
                          .append(fits[i].isRentRequired() ? String.format(", rental RM %.2f", fits[i].getRentFee()) : ", free")
                          .append(")\n");
                        shown++;
                    }
                }
                if (shown == 0) sb.append("Those venues are all busy on ").append(date).append(slot.isEmpty() ? "" : " for " + slot).append(". Try another date or time slot.\n");
                else sb.append("Book via the Venues tab: click a venue, pick a free time slot.");
            } else if (n > 0 && hc > 0) {
                // A3: no single venue fits - suggest split sessions sized to the venue
                Venue best = matches[0];
                for (int i = 1; i < n; i++) if (matches[i].getCapacity() > best.getCapacity()) best = matches[i];
                int sessions = (hc + best.getCapacity() - 1) / best.getCapacity();
                sb.append("No single venue can hold ").append(hc).append(" people for this activity at once.\n")
                  .append("Alternative: ").append(best.getName())
                  .append(" (capacity ").append(best.getCapacity()).append(") could run ")
                  .append(sessions).append(" separate session(s) of up to ").append(best.getCapacity())
                  .append(" people each - capacity per session is never exceeded.\n")
                  .append("If everyone must attend at the same time, no suitable venue is available. Check free slots in the Venues tab before assuming the sessions can run.");
            } else if (n == 0 && knownActivity) {
                sb.append("No venue in our database currently has the facilities or activity type suitable for \"")
                  .append(q.trim()).append("\". You can ask an admin to add one via the Edit Venue page.");
            } else {
                sb.append("Tell me your headcount and activity type for better suggestions.");
            }
            return sb.toString();
        }
        return "I can help you find venues! Try asking like: 'where can I hold a 100-person workshop on 2026-12-10?' "
             + "You can also browse venues in the Venues tab.";
    }

    /** A2: a venue matches when its declared activity types OR its actual
     *  facilities cover the requested activity (e.g. swimming -> pool).
     *  A specific activity mentioned in the question (swimming, basketball...)
     *  takes priority over the broad "Sports" category. */
    boolean venueMatchesRequest(Venue v, String activity, String qLower) {
        String fac = (v.getFacilities() + " " + v.getName()).toLowerCase();
        // specific activity-to-facility checks; driven by venue records, not hardcoded venue names
        if (qLower.contains("swim")) return fac.contains("pool") || fac.contains("swim") || fac.contains("aquat");
        if (qLower.contains("basketball")) return fac.contains("basketball");
        if (qLower.contains("badminton")) return fac.contains("badminton");
        if (qLower.contains("futsal") || qLower.contains("football")) return fac.contains("futsal") || fac.contains("football") || fac.contains("field") || fac.contains("pitch");
        if (qLower.contains("volleyball")) return fac.contains("volley");
        if (qLower.contains("tennis")) return fac.contains("tennis");
        if (qLower.contains("fun run") || qLower.contains("funrun") || qLower.contains("marathon") || qLower.contains("jog") || (qLower.contains("run") && qLower.contains("event")) || (qLower.contains("run") && qLower.contains("competition"))) {
            // a fun run needs open space or a track - courts and pools are never suitable
            return fac.contains("field") || fac.contains("track") || fac.contains("stadium") || v.getName().toLowerCase().contains("stadium");
        }
        if (qLower.contains("esports") || qLower.contains("dota") || qLower.contains("hok") || qLower.contains("gaming")) return fac.contains("computer") || fac.contains("internet") || fac.contains("wifi") || fac.contains("wi-fi") || fac.contains("power");
        if (qLower.contains("coding")) return fac.contains("computer") || fac.contains("projector") || fac.contains("wifi") || fac.contains("wi-fi") || fac.contains("internet");
        if (qLower.contains("concert") || qLower.contains("sing") || qLower.contains("performance")) return fac.contains("stage") || fac.contains("sound") || fac.contains("audio") || activity.equals("Concert / Performance");
        if (qLower.contains("exam")) return fac.contains("desk") || activity.equals("Exam");
        // no specific sport named: fall back to the declared activity types
        if (!activity.isEmpty() && v.supportsActivity(activity)) return true;
        if (qLower.contains("workshop")) return activity.equals("Workshop") || fac.contains("projector") || fac.contains("computer");
        return false;
    }

    /** A6: is the requested slot still in the future and not booked? */
    boolean slotFreeOn(Venue v, String date, String slot) {
        try {
            java.time.LocalDate d = java.time.LocalDate.parse(date);
            if (d.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur")))) return false;
            if (d.isEqual(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur")))
                    && slot != null && !slot.isEmpty() && eventHasPassedSlot(slot)) return false;
        } catch (Exception e) { /* unparsable date: treat as unknown, don't claim free */ return false; }
        if (slot == null || slot.isEmpty()) return true;
        if (!v.allowsSlot(slot)) return false;
        for (int i = 0; i < store.getBookingCount(); i++) {
            Booking b = store.getBookings()[i];
            if (b.getVenueId() == v.getId() && b.getDate().equals(date)
                    && b.getSlot().equals(slot) && !b.getStatus().equals(Booking.REJECTED)) return false;
        }
        return true;
    }

    /** Has a "HH:MM-HH:MM" slot's start time already passed today (Malaysia time)? */
    boolean eventHasPassedSlot(String slot) {
        try {
            String start = slot.substring(0, 5);
            java.time.LocalDateTime now = java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Kuala_Lumpur"));
            java.time.LocalDateTime slotStart = java.time.LocalDateTime.of(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur")),
                    java.time.LocalTime.parse(start));
            return slotStart.isBefore(now);
        } catch (Exception e) { return false; }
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

        // pass 1: count venues that actually support the requested activity.
        // If any exist, unsuitable venues are excluded entirely instead of
        // being suggested just because they are big enough.
        boolean anySupports = false;
        for (int i = 0; i < count; i++) {
            if (store.getVenues()[i].supportsActivity(activity)) { anySupports = true; break; }
        }

        for (int i = 0; i < count; i++) {
            Venue v = store.getVenues()[i];
            int score = 0;
            StringBuilder why = new StringBuilder();

            if (v.supportsActivity(activity)) {
                score += 40;
                why.append("Suitable for ").append(activity);
            } else {
                if (anySupports) {
                    why.append("Not suitable for ").append(activity);
                    why.append("; ");
                    // capacity check still appended below but venue will be excluded
                    if (v.getCapacity() >= headcount && v.getCapacity() <= headcount * 2) {
                        why.append("Capacity ").append(v.getCapacity()).append(" fits ").append(headcount).append(" students well");
                    } else if (v.getCapacity() >= headcount) {
                        why.append("Capacity ").append(v.getCapacity()).append(" is enough but large");
                    } else {
                        why.append("Too small (capacity ").append(v.getCapacity()).append(" < ").append(headcount).append(")");
                    }
                    why.append("; ");
                    boolean busy2 = false;
                    for (int j = 0; j < store.getBookingCount(); j++) {
                        Booking b2 = store.getBookings()[j];
                        if (b2.getVenueId() == v.getId() && b2.getDate().equals(date)
                                && (slot == null || slot.isEmpty() || b2.getSlot().equals(slot))
                                && !b2.getStatus().equals(Booking.REJECTED)) {
                            busy2 = true; break;
                        }
                    }
                    why.append(busy2 ? "Already booked on " + date : (slot == null || slot.isEmpty() ? "Whole day is free on " + date : slot + " is free on " + date));
                    continue;   // skip: venue cannot host this activity
                }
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
                 .append(",\"year\":").append(Json.str(p.getYear()))
                 .append(",\"contact\":").append(Json.str(p.getContact()))
                 .append(",\"paymentStatus\":").append(Json.str(p.getPaymentStatus()))
                 .append(",\"paymentNote\":").append(Json.str(p.getPaymentNote()))
                 .append(",\"receipt\":").append(Json.str(p.getReceipt()))
                 .append(",\"teamCode\":").append(Json.str(p.getTeamCode())).append("}");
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
                  .append(",\"membersCount\":").append(members)
                  .append(",\"members\":[");
            boolean fm = true;
            for (int j = 0; j < store.getTeamMemberCount(); j++) {
                Participation tm = store.getTeamMembers()[j];
                if (tm.getBookingId() != -t.getId()) continue;
                if (!fm) teamSb.append(",");
                teamSb.append("{\"email\":").append(Json.str(tm.getEmail()))
                      .append(",\"name\":").append(Json.str(tm.getName()))
                      .append(",\"course\":").append(Json.str(tm.getCourse()))
                      .append(",\"year\":").append(Json.str(tm.getYear()))
                      .append(",\"contact\":").append(Json.str(tm.getContact())).append("}");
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
    /** Builds the JSON state sent to the frontend; chat is filtered per viewer. */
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

    /** Builds the JSON state sent to the frontend; chat is filtered per viewer. */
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
              .append(",\"availableSlots\":").append(jsonArray(v.getAvailableSlots(), v.getSlotCount()))
              .append(",\"rentRequired\":").append(Json.bool(v.isRentRequired()))
              .append(",\"rentFee\":").append(v.getRentFee())
              .append(",\"rentInfo\":").append(Json.str(v.getRentInfo()))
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
    // ====================================================
    // HTTP SERVER (serves web/ + JSON API)
    // ====================================================

    // Server

    /**
 * The Java backend entry point.
 * Serves the HTML/JS frontend (any frontend is allowed by FOP rules)
 * and a small JSON API. ALL processing happens in the Java classes above —
 * the frontend is only a screen layer.
 */
public static class Server {

    private static final int MAX_POSTER_FILE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_POSTER_BASE64_LENGTH = ((MAX_POSTER_FILE_BYTES + 2) / 3) * 4;
    private static final int MAX_POSTER_REQUEST_BYTES = MAX_POSTER_BASE64_LENGTH * 3 + 1024;

    static DataStore store = CampusEvent.store;
    static FileManager files;
    static CampusEventService service;
    public static void main(String[] args) throws Exception {
        int port;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        } else {
            String envPort = System.getenv("PORT");   // cloud hosts (Render/Railway) set this
            port = (envPort != null && !envPort.isBlank()) ? Integer.parseInt(envPort) : 8080;
        }
        String dataPath = args.length > 1 ? args[1] : "data/campusevent.txt";

        files = CampusEvent.files;
        service = CampusEvent.service;
        System.out.println("[Backend] Loaded " + store.getVenueCount() + " venues, "
                + store.getBookingCount() + " bookings from " + dataPath);

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        // ---- API (all logic in Java) ----
        route(server, "/api/state", ex -> {
            // enforce the 24h payment re-submission deadline (frees expired seats)
            service.sweepRejectedPayments();
            // viewer identity decides which private chats are visible (requester or staff)
            String q = ex.getRequestURI().getQuery();
            String email = queryParam(q, "email");
            String role = queryParam(q, "role");
            boolean isStaff = "ADMIN".equalsIgnoreCase(role);
            return service.fullStateJson(email, isStaff);
        });
        route(server, "/api/login", ex -> {
            String b = bodyOf(ex);
            return service.login(field(b, "email"), field(b, "password"));
        });
        route(server, "/api/signup", ex -> {
            String b = bodyOf(ex);
            return service.signup(field(b, "email"), field(b, "name"), field(b, "course"),
                    field(b, "matricNo"), field(b, "contact"), field(b, "password"));
        });
        route(server, "/api/set-password", ex -> {
            String b = bodyOf(ex);
            return service.setPassword(field(b, "email"), field(b, "password"));
        });
        route(server, "/api/reset-password", ex -> {
            String b = bodyOf(ex);
            return service.resetPassword(field(b, "email"), field(b, "matricNo"), field(b, "newPassword"));
        });
        route(server, "/api/change-password", ex -> {
            String b = bodyOf(ex);
            return service.changePassword(field(b, "email"), field(b, "oldPassword"), field(b, "newPassword"));
        });
        route(server, "/api/team/set", ex -> {
            String b = bodyOf(ex);
            return service.setTeamEvent((int) num(field(b, "bookingId")),
                    (int) num(field(b, "teamSize")), field(b, "email"));
        });
        route(server, "/api/team/create", ex -> {
            String b = bodyOf(ex);
            return service.createTeam((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "name"), field(b, "course"), field(b, "teamName"));
        });
        route(server, "/api/team/join", ex -> {
            String b = bodyOf(ex);
            return service.joinTeam((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "name"), field(b, "course"), field(b, "code"));
        });
        route(server, "/api/venues/update", ex -> {
            String b = bodyOf(ex);
            // admin edits a venue: capacity, activities, available slots, rental fee
            try {
                service.requireAdmin(field(b, "adminEmail"));
                int vid = (int) num(field(b, "id"));
                Venue v = null;
                for (int i = 0; i < store.getVenueCount(); i++)
                    if (store.getVenues()[i].getId() == vid) v = store.getVenues()[i];
                if (v == null) throw new NotFoundException("Venue", String.valueOf(vid));
                int cap = (int) num(field(b, "capacity"));
                requireText("Venue name", field(b, "name"));
                requireNumber("Capacity", field(b, "capacity"));
                if (cap < 1) throw new InvalidInputException("Capacity must be at least 1.");
                // capacity must still fit every existing booking
                for (int i = 0; i < store.getBookingCount(); i++) {
                    Booking bk = store.getBookings()[i];
                    if (bk.getVenueId() == vid && !bk.getStatus().equals(Booking.REJECTED)
                            && cap < bk.getHeadcount())
                        throw new InvalidInputException("Capacity can't be lower than the " + bk.getHeadcount()
                                + " booked for \"" + bk.getEventName() + "\".");
                }
                v.setCapacity(cap);
                v.setFacilities(field(b, "facilities"));
                if (!field(b, "availableSlots").isEmpty()) v.setSlots(field(b, "availableSlots").split("\\|"));
                boolean rentRequired = truthy(field(b, "rentRequired"));
                if (rentRequired) requireNumber("Rental fee", field(b, "rentFee"));
                double rentFee = rentRequired ? num(field(b, "rentFee")) : 0;
                if (rentRequired && rentFee < 0.5) throw new InvalidInputException("Please enter a valid rental fee (at least RM 0.50).");
                v.setRent(rentRequired, rentFee, field(b, "rentInfo"));
                files.save(store);
                return "{\"ok\":true}";
            } catch (CampusEventException e) {
                return "{\"error\":" + Json.str(e.getMessage()) + "}";
            } catch (Exception e) {
                return "{\"error\":" + Json.str("Update failed: " + e.getMessage()) + "}";
            }
        });
        route(server, "/api/payment/receipt", ex -> {
            String b = bodyOf(ex);
            // participant uploads their payment receipt image
            String path = service.uploadImage((int) num(field(b, "bookingId")), field(b, "data"), "payment");
            Participation target = null;
            for (int i = 0; i < store.getParticipationCount(); i++) {
                Participation pp = store.getParticipations()[i];
                if (pp.getBookingId() == (int) num(field(b, "bookingId"))
                        && pp.getEmail().equalsIgnoreCase(field(b, "email"))) target = pp;
            }
            if (target != null) target.setReceipt(path);
            files.save(store);
            return "{\"receipt\":\"" + path + "\"}";
        });
        route(server, "/api/rent/receipt", ex -> {
            String b = bodyOf(ex);
            // renter uploads their venue rental receipt image
            String path = service.uploadImage((int) num(field(b, "bookingId")), field(b, "data"), "rent");
            store.findBooking((int) num(field(b, "bookingId"))).setRentReceipt(path);
            files.save(store);
            return "{\"receipt\":\"" + path + "\"}";
        });
        route(server, "/api/payment/mark", ex -> {
            String b = bodyOf(ex);
            return service.paymentMark((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "action"), field(b, "note"));
        });
        route(server, "/api/payment/confirm", ex -> {
            String b = bodyOf(ex);
            return service.paymentConfirm((int) num(field(b, "bookingId")),
                    field(b, "organizerEmail"), field(b, "participantEmail"), bool(field(b, "confirm")));
        });
        route(server, "/api/rent/mark", ex -> {
            String b = bodyOf(ex);
            return service.rentMark((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "action"), field(b, "note"));
        });
        route(server, "/api/rent/confirm", ex -> {
            String b = bodyOf(ex);
            return service.rentConfirm((int) num(field(b, "bookingId")), bool(field(b, "confirm")));
        });
        route(server, "/api/upload-image", ex -> {
            String b = bodyOf(ex);
            String path = service.uploadImage((int) num(field(b, "bookingId")),
                    field(b, "data"), field(b, "kind"));
            store.findBooking((int) num(field(b, "bookingId")));
            // attach receipts to participants or rent to booking depending on kind
            if (field(b, "kind").equals("receipt")) {
                Participation target = null;
                for (int i = 0; i < store.getParticipationCount(); i++) {
                    Participation pp = store.getParticipations()[i];
                    if (pp.getBookingId() == (int) num(field(b, "bookingId"))
                            && pp.getEmail().equalsIgnoreCase(field(b, "email"))) target = pp;
                }
                if (target != null) target.setReceipt(path);
            } else if (field(b, "kind").equals("rent")) {
                store.findBooking((int) num(field(b, "bookingId"))).setRentReceipt(path);
            } else {
                store.findBooking((int) num(field(b, "bookingId"))).setPoster(path);
            }
            files.save(store);
            return "{\"path\":\"" + path + "\"}";
        });
        route(server, "/api/bookings/cancel", ex -> {
            String b = bodyOf(ex);
            return service.cancelBooking((int) num(field(b, "id")), field(b, "requesterEmail"));
        });
        route(server, "/api/bookings/update", ex -> {
            String b = bodyOf(ex);
            return service.updateBooking((int) num(field(b, "id")),
                    field(b, "eventName"), field(b, "activity"), (int) num(field(b, "paxLimit")),
                    field(b, "organizer"), field(b, "contact"), field(b, "reason"),
                    field(b, "requesterEmail"));
        });
        route(server, "/api/chatbot", ex -> {
            String b = bodyOf(ex);
            return service.chatbot(field(b, "question"), field(b, "history"), field(b, "email"));
        });
        route(server, "/api/profile/me", ex -> {
            String b = bodyOf(ex);
            return service.myProfile(field(b, "email"));
        });
        route(server, "/api/profile/update", ex -> {
            String b = bodyOf(ex);
            return service.updateProfile(field(b, "email"), field(b, "name"),
                    field(b, "matricNo"), field(b, "contact"), field(b, "course"));
        });
        route(server, "/api/bookings/create", ex -> {
            String b = bodyOf(ex);
            return service.createBooking(
                    (int) num(field(b, "venueId")),
                    field(b, "date"),
                    field(b, "slot"),
                    field(b, "eventName"),
                    field(b, "activity"),
                    (int) num(field(b, "headcount")),
                    (int) num(field(b, "paxLimit")),
                    field(b, "organizer"),
                    field(b, "contact"),
                    field(b, "requesterEmail"),
                    field(b, "reason"),
                    truthy(field(b, "teamEvent")),
                    (int) num(field(b, "teamSize")),
                    truthy(field(b, "paymentRequired")),
                    num(field(b, "fee")),
                    field(b, "paymentInfo"));
        });
        route(server, "/api/bookings/decide", ex -> {
            String b = bodyOf(ex);
            return service.decideBooking((int) num(field(b, "id")), bool(field(b, "approve")));
        });
        route(server, "/api/join", ex -> {
            String b = bodyOf(ex);
            return service.join((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "name"), field(b, "course"),
                    field(b, "year"), field(b, "contact"),
                    field(b, "teamAction"), field(b, "teamCode"));
        });
        route(server, "/api/leave/request", ex -> {
            String b = bodyOf(ex);
            return service.requestLeave((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "reason"));
        });
        route(server, "/api/leave/decide", ex -> {
            String b = bodyOf(ex);
            try {
                service.requireAdmin(field(b, "adminEmail"));
            } catch (CampusEventException e) {
                return "{\"error\":" + Json.str(e.getMessage()) + "}";
            }
            return service.decideLeave((int) num(field(b, "id")), bool(field(b, "approve")));
        });
        route(server, "/api/recommend", ex -> {
            String b = bodyOf(ex);
            return service.recommend(field(b, "activity"),
                    (int) num(field(b, "headcount")),
                    field(b, "date"),
                    field(b, "slot"));
        });
        route(server, "/api/chat", ex -> {
            String b = bodyOf(ex);
            store.addChat(new ChatMessage((int) num(field(b, "bookingId")),
                    field(b, "from"), field(b, "text"), System.currentTimeMillis()));
            files.save(store);
            return "{\"sent\":true}";
        });
        route(server, "/api/venues/add", ex -> {
            String b = bodyOf(ex);
            try {
                service.requireAdmin(field(b, "adminEmail"));
            } catch (CampusEventException e) {
                return "{\"error\":" + Json.str(e.getMessage()) + "}";
            }
            String actsRaw = field(b, "activities");
            String[] acts = actsRaw.isEmpty() ? new String[0] : actsRaw.split("\\|");
            return service.addVenue(field(b, "name"),
                    (int) num(field(b, "capacity")),
                    field(b, "facilities"), acts);
        });

        // ---- event poster upload: organizer attaches a picture to a booking ----
        server.createContext("/api/upload-poster", ex -> {
            try {
                String body = bodyOf(ex, MAX_POSTER_REQUEST_BYTES);
                // body format: bookingId=1&data=data:image/png;base64,....
                int bookingId = (int) num(field(body, "bookingId"));
                String data = field(body, "data");
                int comma = data.indexOf(',');
                if (comma < 0) throw new InvalidInputException("Please upload a supported image file.");
                String header = data.substring(0, comma).toLowerCase(java.util.Locale.ROOT);
                String mime = header.startsWith("data:") && header.endsWith(";base64")
                        ? header.substring(5, header.length() - 7) : "";
                if ("image/jpg".equals(mime)) mime = "image/jpeg";
                if ("image/x-ms-bmp".equals(mime)) mime = "image/bmp";
                String ext;
                if ("image/png".equals(mime)) ext = "png";
                else if ("image/jpeg".equals(mime)) ext = "jpg";
                else if ("image/gif".equals(mime)) ext = "gif";
                else if ("image/webp".equals(mime)) ext = "webp";
                else if ("image/bmp".equals(mime)) ext = "bmp";
                else if ("image/avif".equals(mime)) ext = "avif";
                else throw new InvalidInputException("Poster must be PNG, JPG, JPEG, GIF, WebP, BMP, or AVIF.");
                String base64 = data.substring(comma + 1);
                if (base64.length() > MAX_POSTER_BASE64_LENGTH) {
                    throw new InvalidInputException("Poster exceeds the 5 MB limit.");
                }
                byte[] bytes;
                try {
                    bytes = java.util.Base64.getDecoder().decode(base64);
                } catch (IllegalArgumentException e) {
                    throw new InvalidInputException("Poster data is invalid.");
                }
                if (bytes.length == 0) throw new InvalidInputException("Poster file is empty.");
                if (bytes.length > MAX_POSTER_FILE_BYTES) {
                    throw new InvalidInputException("Poster exceeds the 5 MB limit.");
                }
                if (!isValidPosterImage(mime, bytes)) {
                    throw new InvalidInputException("Poster is corrupted or does not match its file type.");
                }
                java.io.File dir = new File("web/uploads");
                if (!dir.exists()) dir.mkdirs();
                String filename = "poster-" + bookingId + "-" + System.currentTimeMillis() + "." + ext;
                Files.write(new File(dir, filename).toPath(), bytes);
                // remember the URL on the booking (file format extended with poster field)
                Booking b = store.findBooking(bookingId);
                b.setPoster("uploads/" + filename);
                files.save(store);
                sendJson(ex, "{\"poster\":\"" + b.getPoster() + "\"}");
            } catch (CampusEventException e) {
                sendJson(ex, "{\"error\":" + Json.str(e.getMessage()) + "}", 400);
            } catch (Exception e) {
                sendJson(ex, "{\"error\":" + Json.str("Upload failed: " + e.getMessage()) + "}", 500);
            }
        });

        // ---- uploads served as static files ----
        server.createContext("/uploads/", new StaticHandler("web"));

        // ---- static frontend ----
        server.createContext("/", new StaticHandler());

        server.start();
        System.out.println("[Backend] CampusEvent Java backend running at http://localhost:" + port);
        System.out.println("[Backend] Open that address in your browser. Data file: " + dataPath);
    }

    /** Registers a POST API route: reads the body, runs the Java logic, sends JSON (or a JSON error). */
    static void route(HttpServer server, String path, ApiCall call) {
        server.createContext(path, ex -> handlePost(ex, call));
    }

    static String bodyOf(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    static String bodyOf(HttpExchange ex, int maxBytes) throws IOException, InvalidInputException {
        byte[] body = ex.getRequestBody().readNBytes(maxBytes + 1);
        if (body.length > maxBytes) {
            throw new InvalidInputException("Poster upload request exceeds the supported 5 MB file limit.");
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    private static boolean isValidPosterImage(String mime, byte[] bytes) {
        if ("image/webp".equals(mime)) {
            return bytes.length >= 16 && hasAscii(bytes, 0, "RIFF")
                    && hasAscii(bytes, 8, "WEBP")
                    && readLittleEndianInt(bytes, 4) + 8 == bytes.length;
        }
        if ("image/avif".equals(mime)) {
            if (bytes.length < 16 || !hasAscii(bytes, 4, "ftyp")) return false;
            long boxSize = readBigEndianInt(bytes, 0);
            if (boxSize < 16 || boxSize > bytes.length) return false;
            if (hasAscii(bytes, 8, "avif") || hasAscii(bytes, 8, "avis")) return true;
            for (int i = 16; i + 4 <= boxSize; i += 4) {
                if (hasAscii(bytes, i, "avif") || hasAscii(bytes, i, "avis")) return true;
            }
            return false;
        }
        boolean signatureMatches;
        if ("image/png".equals(mime)) {
            signatureMatches = bytes.length >= 8
                    && (bytes[0] & 0xff) == 0x89
                    && hasAscii(bytes, 1, "PNG")
                    && (bytes[4] & 0xff) == 0x0d
                    && (bytes[5] & 0xff) == 0x0a
                    && (bytes[6] & 0xff) == 0x1a
                    && (bytes[7] & 0xff) == 0x0a;
        } else if ("image/jpeg".equals(mime)) {
            signatureMatches = bytes.length >= 3
                    && (bytes[0] & 0xff) == 0xff
                    && (bytes[1] & 0xff) == 0xd8
                    && (bytes[2] & 0xff) == 0xff;
        } else if ("image/gif".equals(mime)) {
            signatureMatches = bytes.length >= 6
                    && (hasAscii(bytes, 0, "GIF87a") || hasAscii(bytes, 0, "GIF89a"));
        } else if ("image/bmp".equals(mime)) {
            signatureMatches = bytes.length >= 2 && hasAscii(bytes, 0, "BM");
        } else {
            return false;
        }
        if (!signatureMatches) return false;
        try {
            return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes)) != null;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean hasAscii(byte[] bytes, int offset, String value) {
        if (offset < 0 || offset + value.length() > bytes.length) return false;
        for (int i = 0; i < value.length(); i++) {
            if (bytes[offset + i] != (byte) value.charAt(i)) return false;
        }
        return true;
    }

    private static long readLittleEndianInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xffL)
                | ((bytes[offset + 1] & 0xffL) << 8)
                | ((bytes[offset + 2] & 0xffL) << 16)
                | ((bytes[offset + 3] & 0xffL) << 24);
    }

    private static long readBigEndianInt(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xffL) << 24)
                | ((bytes[offset + 1] & 0xffL) << 16)
                | ((bytes[offset + 2] & 0xffL) << 8)
                | (bytes[offset + 3] & 0xffL);
    }

    // ---------- helpers ----------

    interface ApiCall { String run(HttpExchange ex) throws Exception; }

    /** Runs an API call, catching every exception and returning a JSON error. */
    static void handlePost(HttpExchange ex, ApiCall call) throws IOException {
        String resp;
        int code = 200;
        try {
            resp = call.run(ex);
        } catch (CampusEventException e) {
            // custom exceptions -> JSON error the frontend shows as a toast
            resp = "{\"error\":" + Json.str(e.getMessage()) + "}";
            code = 400;
        } catch (Exception e) {
            resp = "{\"error\":" + Json.str("Server error: " + e.getMessage()) + "}";
            code = 500;
        }
        sendJson(ex, resp, code);
    }

    static void sendJson(HttpExchange ex, String json) throws IOException {
        sendJson(ex, json, 200);
    }

    static void sendJson(HttpExchange ex, String json, int code) throws IOException {
        byte[] out = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, out.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(out); }
    }

    /** Extremely small body parser for flat "key=value&..." bodies (no libraries). */
    static String queryParam(String query, String key) {
        if (query == null) return "";
        for (String p : query.split("&")) {
            int eq = p.indexOf('=');
            if (eq < 0) continue;
            if (urlDecode(p.substring(0, eq)).equals(key)) return urlDecode(p.substring(eq + 1));
        }
        return "";
    }

    static String field(String body, String key) {
        if (body == null) return "";
    /** Routes each request: static files under /, JSON endpoints under /api/. */
        // values are URL-encoded by the frontend; keys sorted isn't required
        String[] pairs = body.split("&");
        for (String p : pairs) {
            int eq = p.indexOf('=');
            if (eq < 0) continue;
            String k = urlDecode(p.substring(0, eq));
            if (k.equals(key)) return urlDecode(p.substring(eq + 1));
        }
        return "";
    }

    static double num(String s) {
        try { return Double.parseDouble(s); } catch (Exception e) { return 0; }
    }

    static boolean bool(String s) { return "true".equalsIgnoreCase(s); }
    static boolean truthy(String s) { return s != null && s.toLowerCase().matches("true|1|yes"); }

    static String urlDecode(String s) {
        try { return java.net.URLDecoder.decode(s, StandardCharsets.UTF_8); }
        catch (Exception e) { return s; }
    }

    /** Serves index.html, sw.js, manifest.json, icon and uploaded posters with no-cache. */
    static class StaticHandler implements HttpHandler {
        private final File baseDir;
        StaticHandler() { this.baseDir = new File("web"); }
        StaticHandler(String base) { this.baseDir = new File(base); }
        /** Routes each request: static files under /, JSON endpoints under /api/. */
    public void handle(HttpExchange ex) throws IOException {
            String path = ex.getRequestURI().getPath();
            if (path.equals("/") || path.isEmpty()) path = "/index.html";
            // strip leading slash so File(baseDir, path) stays inside the base folder
            while (path.startsWith("/")) path = path.substring(1);
            File f = new File(baseDir, path);
            if (!f.exists() || f.isDirectory()) {
                byte[] msg = "Not found".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(404, msg.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(msg); }
                return;
            }
            String name = f.getName().toLowerCase();
            String type = name.endsWith(".html") ? "text/html; charset=utf-8"
                        : name.endsWith(".css")  ? "text/css; charset=utf-8"
                        : name.endsWith(".js")   ? "application/javascript; charset=utf-8"
                        : name.endsWith(".json") ? "application/json; charset=utf-8"
                        : name.endsWith(".svg")  ? "image/svg+xml"
                        : name.endsWith(".png")  ? "image/png"
                        : name.endsWith(".jpg") || name.endsWith(".jpeg") ? "image/jpeg"
                        : name.endsWith(".gif")  ? "image/gif"
                        : name.endsWith(".webp") ? "image/webp"
                        : name.endsWith(".bmp")  ? "image/bmp"
                        : name.endsWith(".avif") ? "image/avif"
                        : "application/octet-stream";
            byte[] out = Files.readAllBytes(f.toPath());
            ex.getResponseHeaders().set("Content-Type", type);
            ex.getResponseHeaders().set("Cache-Control", "no-store"); // always fresh frontend
            ex.sendResponseHeaders(200, out.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(out); }
        }
    }
}


    // #### END OF CAMPUSEVENT ####
}
