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
            if (!sc.hasNextLine()) {
                System.out.println("\nEnd of input. Closing the text menu.");
                break;
            }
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
                            String answer = ai.ask(q);
                            String source = "Gemini";
                            if (service.isVenueRecommendationQuestion(q) && !service.geminiAnswerIsValid(answer, q)) {
                                answer = service.ruleFallback(q);
                                source = "rule-based venue validation (AI answer rejected)";
                            }
                            AIHelper.logReply(q, answer, source);
                            System.out.println("AI: " + answer);
                        } catch (AIServiceException e) {
                            System.out.println("[AI unavailable] " + e.getMessage());
                            String fallback = service.ruleFallback(q);
                            AIHelper.logReply(q, fallback, "rule-based fallback (AI unavailable)");
                            System.out.println("Rule-based suggestions instead:\n" + fallback);
                        }
                        break;
                    case "6":
                        try (java.io.PrintWriter rep = new java.io.PrintWriter(
                                Files.newBufferedWriter(new File("report.txt").toPath(), StandardCharsets.UTF_8))) {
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
     * - Leaves final-response logging to the website and console callers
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

        /** One HTTP attempt: send the request and parse the reply.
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
                for (String line : java.nio.file.Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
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
            try (java.io.BufferedWriter log = java.nio.file.Files.newBufferedWriter(
                    new java.io.File("ai_log.txt").toPath(), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)) {
                log.write("---- " + java.time.LocalDateTime.now() + " | SOURCE: " + sanitizeLogText(source) + " ----");
                log.newLine();
                log.write("PROMPT:");
                log.newLine();
                log.write(sanitizeLogText(prompt));
                log.newLine();
                log.write("RESPONSE:");
                log.newLine();
                log.write(sanitizeLogText(reply));
                log.newLine();
                log.newLine();
            } catch (java.io.IOException e) {
                System.out.println("[AIHelper] Could not write ai_log.txt: " + e.getMessage());
            }
        }

        static void logReply(String prompt, String reply) {
            logReply(prompt, reply, "Gemini");
        }

        private static String sanitizeLogText(String text) {
            if (text == null) return "";
            return text.replaceAll("(?i)AIza[0-9A-Za-z_-]{20,}", "[REDACTED_API_KEY]")
                    .replaceAll("(?i)(api[_ -]?key\\s*[:=]\\s*)\\S+", "$1[REDACTED]")
                    .replaceAll("(?i)(password\\s*[:=]\\s*)\\S+", "$1[REDACTED]")
                    .replaceAll("(?i)(bearer\\s+)\\S+", "$1[REDACTED]");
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

    /** Stores passwords using a salted PBKDF2 hash; accepts legacy SHA-256 hashes on verification. */
    static String hashPassword(String pw) {
        try {
            byte[] salt = new byte[16];
            new java.security.SecureRandom().nextBytes(salt);
            int iterations = 210000;
            javax.crypto.spec.PBEKeySpec spec = new javax.crypto.spec.PBEKeySpec(
                    (pw == null ? "" : pw).toCharArray(), salt, iterations, 256);
            byte[] hash = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            spec.clearPassword();
            return "pbkdf2$" + iterations + "$"
                    + java.util.Base64.getEncoder().encodeToString(salt) + "$"
                    + java.util.Base64.getEncoder().encodeToString(hash);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Password hashing is unavailable.", e);
        }
    }

    static boolean verifyPassword(String password, String storedHash) {
        if (password == null || storedHash == null || storedHash.isEmpty()) return false;
        if (!storedHash.startsWith("pbkdf2$")) {
            try {
                byte[] candidate = java.security.MessageDigest.getInstance("SHA-256")
                        .digest(password.getBytes(StandardCharsets.UTF_8));
                StringBuilder hex = new StringBuilder();
                for (byte b : candidate) hex.append(String.format("%02x", b));
                return java.security.MessageDigest.isEqual(
                        hex.toString().getBytes(StandardCharsets.US_ASCII),
                        storedHash.getBytes(StandardCharsets.US_ASCII));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException("Password verification is unavailable.", e);
            }
        }
        try {
            String[] parts = storedHash.split("\\$", -1);
            if (parts.length != 4) return false;
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 10000 || iterations > 1000000) return false;
            byte[] salt = java.util.Base64.getDecoder().decode(parts[2]);
            byte[] expected = java.util.Base64.getDecoder().decode(parts[3]);
            javax.crypto.spec.PBEKeySpec spec = new javax.crypto.spec.PBEKeySpec(
                    password.toCharArray(), salt, iterations, expected.length * 8);
            byte[] candidate = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            spec.clearPassword();
            return java.security.MessageDigest.isEqual(candidate, expected);
        } catch (java.security.GeneralSecurityException | IllegalArgumentException e) {
            return false;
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

    /** File format: STUDENT,email,name,matricNo,contact,course,organizerStatus,passwordHash */
    @Override
    public String toFileString() {
        return "STUDENT," + email + "," + fesc(name) + "," + fesc(matricNo) + ","
                + fesc(contact) + "," + fesc(course) + "," + fesc(organizerStatus)
                + "," + passwordHash;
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
    public void setName(String name) { this.name = name; }
    public void setActivities(String[] activities) {
        this.activities = activities == null ? new String[0] : activities.clone();
        this.activityCount = this.activities.length;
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
    public void setCaptain(String email, String name) {
        captainEmail = email;
        captainName = name;
    }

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

    private void ensureCapacity(String label, int count, int capacity, int requested) {
        if (requested < 0 || count > capacity - requested) {
            throw new IllegalStateException("Storage limit reached for " + label + ".");
        }
    }

    public void requireCapacity(String label, int requested) {
        switch (label) {
            case "venues": ensureCapacity(label, venueCount, venues.length, requested); break;
            case "bookings": ensureCapacity(label, bookingCount, bookings.length, requested); break;
            case "participations": ensureCapacity(label, participationCount, participations.length, requested); break;
            case "leave requests": ensureCapacity(label, leaveRequestCount, leaveRequests.length, requested); break;
            case "chats": ensureCapacity(label, chatCount, chats.length, requested); break;
            case "broadcasts": ensureCapacity(label, broadcastCount, broadcasts.length, requested); break;
            case "users": ensureCapacity(label, userCount, users.length, requested); break;
            case "teams": ensureCapacity(label, teamCount, teams.length, requested); break;
            case "team members": ensureCapacity(label, teamMemberCount, teamMembers.length, requested); break;
            default: throw new IllegalArgumentException("Unknown storage array: " + label);
        }
    }

    public synchronized void addVenue(Venue v) { requireCapacity("venues", 1); venues[venueCount++] = java.util.Objects.requireNonNull(v); }
    public synchronized void addBooking(Booking b) { requireCapacity("bookings", 1); bookings[bookingCount++] = java.util.Objects.requireNonNull(b); }
    public synchronized void addParticipation(Participation p) { requireCapacity("participations", 1); participations[participationCount++] = java.util.Objects.requireNonNull(p); }
    public synchronized void addLeaveRequest(LeaveRequest r) { requireCapacity("leave requests", 1); leaveRequests[leaveRequestCount++] = java.util.Objects.requireNonNull(r); }
    public synchronized void addChat(ChatMessage c) { requireCapacity("chats", 1); chats[chatCount++] = java.util.Objects.requireNonNull(c); }
    public synchronized void addBroadcast(Broadcast b) { requireCapacity("broadcasts", 1); broadcasts[broadcastCount++] = java.util.Objects.requireNonNull(b); }
    public synchronized void addUser(User u) { requireCapacity("users", 1); users[userCount++] = java.util.Objects.requireNonNull(u); }
    public synchronized void addTeam(Team t) { requireCapacity("teams", 1); teams[teamCount++] = java.util.Objects.requireNonNull(t); }
    public synchronized void addTeamMember(Participation p) { requireCapacity("team members", 1); teamMembers[teamMemberCount++] = java.util.Objects.requireNonNull(p); }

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
    public synchronized boolean removeParticipation(String email, int bookingId) {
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

    public synchronized boolean removeTeamMember(String email, int teamId) {
        for (int i = 0; i < teamMemberCount; i++) {
            Participation p = teamMembers[i];
            if (p.getEmail().equalsIgnoreCase(email) && p.getBookingId() == -teamId) {
                removeAtIndex(teamMembers, teamMemberCount, i);
                teamMemberCount--;
                return true;
            }
        }
        return false;
    }

    public synchronized boolean removeTeam(int teamId) {
        for (int i = 0; i < teamCount; i++) {
            if (teams[i].getId() == teamId) {
                removeAtIndex(teams, teamCount, i);
                teamCount--;
                return true;
            }
        }
        return false;
    }

    public synchronized boolean removeVenue(int venueId) {
        for (int i = 0; i < venueCount; i++) {
            if (venues[i].getId() == venueId) {
                removeAtIndex(venues, venueCount, i);
                venueCount--;
                return true;
            }
        }
        return false;
    }

    public synchronized boolean removeBooking(int bookingId) {
        for (int i = 0; i < bookingCount; i++) {
            if (bookings[i].getId() == bookingId) {
                removeAtIndex(bookings, bookingCount, i);
                bookingCount--;
                return true;
            }
        }
        return false;
    }

    public synchronized boolean removeUser(String email) {
        for (int i = 0; i < userCount; i++) {
            if (users[i].getEmail().equalsIgnoreCase(email)) {
                removeAtIndex(users, userCount, i);
                userCount--;
                return true;
            }
        }
        return false;
    }

    public synchronized boolean removeLeaveRequest(int requestId) {
        for (int i = 0; i < leaveRequestCount; i++) {
            if (leaveRequests[i].getId() == requestId) {
                removeAtIndex(leaveRequests, leaveRequestCount, i);
                leaveRequestCount--;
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

    public static final class Snapshot {
        private final Venue[] venues;
        private final Booking[] bookings;
        private final Participation[] participations;
        private final LeaveRequest[] leaveRequests;
        private final ChatMessage[] chats;
        private final Broadcast[] broadcasts;
        private final Team[] teams;
        private final Participation[] teamMembers;
        private final User[] users;
        private final int venueCount;
        private final int bookingCount;
        private final int participationCount;
        private final int leaveRequestCount;
        private final int chatCount;
        private final int broadcastCount;
        private final int teamCount;
        private final int teamMemberCount;
        private final int userCount;

        private Snapshot(DataStore store) {
            venues = java.util.Arrays.copyOf(store.venues, store.venues.length);
            bookings = java.util.Arrays.copyOf(store.bookings, store.bookings.length);
            participations = java.util.Arrays.copyOf(store.participations, store.participations.length);
            leaveRequests = java.util.Arrays.copyOf(store.leaveRequests, store.leaveRequests.length);
            chats = java.util.Arrays.copyOf(store.chats, store.chats.length);
            broadcasts = java.util.Arrays.copyOf(store.broadcasts, store.broadcasts.length);
            teams = java.util.Arrays.copyOf(store.teams, store.teams.length);
            teamMembers = java.util.Arrays.copyOf(store.teamMembers, store.teamMembers.length);
            users = java.util.Arrays.copyOf(store.users, store.users.length);
            venueCount = store.venueCount;
            bookingCount = store.bookingCount;
            participationCount = store.participationCount;
            leaveRequestCount = store.leaveRequestCount;
            chatCount = store.chatCount;
            broadcastCount = store.broadcastCount;
            teamCount = store.teamCount;
            teamMemberCount = store.teamMemberCount;
            userCount = store.userCount;
        }
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(this);
    }

    public synchronized void restore(Snapshot snapshot) {
        venues = java.util.Arrays.copyOf(snapshot.venues, snapshot.venues.length);
        bookings = java.util.Arrays.copyOf(snapshot.bookings, snapshot.bookings.length);
        participations = java.util.Arrays.copyOf(snapshot.participations, snapshot.participations.length);
        leaveRequests = java.util.Arrays.copyOf(snapshot.leaveRequests, snapshot.leaveRequests.length);
        chats = java.util.Arrays.copyOf(snapshot.chats, snapshot.chats.length);
        broadcasts = java.util.Arrays.copyOf(snapshot.broadcasts, snapshot.broadcasts.length);
        teams = java.util.Arrays.copyOf(snapshot.teams, snapshot.teams.length);
        teamMembers = java.util.Arrays.copyOf(snapshot.teamMembers, snapshot.teamMembers.length);
        users = java.util.Arrays.copyOf(snapshot.users, snapshot.users.length);
        venueCount = snapshot.venueCount;
        bookingCount = snapshot.bookingCount;
        participationCount = snapshot.participationCount;
        leaveRequestCount = snapshot.leaveRequestCount;
        chatCount = snapshot.chatCount;
        broadcastCount = snapshot.broadcastCount;
        teamCount = snapshot.teamCount;
        teamMemberCount = snapshot.teamMemberCount;
        userCount = snapshot.userCount;
    }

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

    public java.nio.file.Path getPrivateReceiptDirectory() {
        java.nio.file.Path parent = new File(filePath).toPath().toAbsolutePath().getParent();
        java.nio.file.Path applicationRoot = new File(".").toPath().toAbsolutePath().normalize();
        java.nio.file.Path webRoot = applicationRoot.resolve("web").normalize();
        java.nio.file.Path candidate = (parent == null ? applicationRoot : parent)
                .resolve("private-receipts").toAbsolutePath().normalize();
        return candidate.startsWith(webRoot) ? applicationRoot.resolve("private-receipts") : candidate;
    }

    /** Writes every record to the data file, one line per record. */
    public synchronized void save(DataStore store) throws IOException {
        java.nio.file.Path target = new File(filePath).toPath().toAbsolutePath();
        java.nio.file.Path parent = target.getParent();
        if (parent != null) Files.createDirectories(parent);
        java.nio.file.Path temp = Files.createTempFile(parent, target.getFileName().toString(), ".tmp");
        java.nio.file.Path backup = target.resolveSibling(target.getFileName().toString() + ".bak");
        boolean moved = false;
        try (BufferedWriter w = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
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
        }
        try {
            if (Files.exists(target)) {
                Files.copy(target, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(temp, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temp);
        }
    }

    /** Reads the data file line by line; a malformed line never stops the load. */
    public void load(DataStore store) throws IOException {
        BufferedReader r = Files.newBufferedReader(new File(filePath).toPath(), StandardCharsets.UTF_8);
        try {
            String line;
            int lineNumber = 0;
            while ((line = r.readLine()) != null) {
                lineNumber++;
                line = line.replace("\r", "").trim();
                // defensive: embedded line breaks were stored as spaces (fesc), but
                // strip any stray CR so one corrupt line can never split a record
                if (line.isEmpty()) continue;
                String[] f = line.split(",", -1);
                try {
                    switch (f[0]) {
                        case "STUDENT":
                            String course;
                            String organizerStatus;
                            String passwordHash;
                            if (f.length > 7 && looksLikePasswordHash(f[5])) {
                                // Recover records written by the previous mismatched Student order.
                                course = f[6];
                                organizerStatus = f[7];
                                passwordHash = f[5];
                            } else {
                                course = f.length > 5 ? f[5] : "";
                                organizerStatus = f.length > 6 ? f[6] : "";
                                passwordHash = f.length > 7 ? f[7] : "";
                            }
                            Student st = new Student(f[1], f[2],
                                    f.length > 3 ? f[3] : "", f.length > 4 ? f[4] : "", course);
                            st.setOrganizerStatus(organizerStatus);
                            st.setPasswordHash(passwordHash);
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
                            System.out.println("[FileManager] Unknown record type at line " + lineNumber + ": " + f[0]);
                    }
                } catch (Exception badLine) {
                    System.out.println("[FileManager] Malformed " + f[0] + " record at line " + lineNumber
                            + " (" + badLine.getClass().getSimpleName() + "); record skipped.");
                }
            }
        } finally {
            r.close();
        }
    }

    private boolean looksLikePasswordHash(String value) {
        return value != null && (value.startsWith("pbkdf2$")
                || value.matches("[0-9a-fA-F]{64}"));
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
            throw new IllegalStateException("Data could not be saved; the operation was not confirmed.", e);
        }
    }

    private void persistOrRollback(DataStore.Snapshot snapshot, Runnable restoreFields) {
        try {
            persist();
        } catch (RuntimeException e) {
            restoreFields.run();
            store.restore(snapshot);
            throw e;
        }
    }

    private void persistOrRollback(DataStore.Snapshot snapshot) {
        persistOrRollback(snapshot, () -> { });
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
    public synchronized String login(String email, String password) throws InvalidInputException, NotFoundException {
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
        if (!verifyPassword(password, u.getPasswordHash())) {
            throw new InvalidInputException("Wrong password. Please try again.");
        }
        if (!u.getPasswordHash().startsWith("pbkdf2$")) {
            String legacyHash = u.getPasswordHash();
            u.setPasswordHash(hashPassword(password));
            try { persist(); }
            catch (RuntimeException e) { u.setPasswordHash(legacyHash); throw e; }
        }
        return ownProfileJson(u);
    }

    /** First-time password setup for accounts that have no password yet. */
    public synchronized String setPassword(String email, String matricNo, String newPassword)
            throws InvalidInputException, NotFoundException {
        if (newPassword == null || newPassword.length() < 4) {
            throw new InvalidInputException("Password must be at least 4 characters.");
        }
        User u = findUser(email == null ? "" : email.trim().toLowerCase());
        if (matricNo == null || matricNo.trim().isEmpty()
                || !u.getMatricNo().trim().equalsIgnoreCase(matricNo.trim())) {
            throw new InvalidInputException("Matric/staff number does not match this account.");
        }
        if (u.hasPassword()) {
            throw new InvalidInputException("This account already has a password - use Change Password instead.");
        }
        u.setPasswordHash(hashPassword(newPassword));
        try { persist(); }
        catch (RuntimeException e) { u.setPasswordHash(""); throw e; }
        return ownProfileJson(u);
    }

    /** Forgot password: reset without the old password by proving identity with
     *  the account's matric/staff number. Works for accounts with or without a
     *  password (legacy accounts can set one here too). */
    public synchronized String resetPassword(String email, String matricNo, String newPassword)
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
        String oldHash = u.getPasswordHash();
        u.setPasswordHash(hashPassword(newPassword));
        try { persist(); }
        catch (RuntimeException e) { u.setPasswordHash(oldHash); throw e; }
        return ownProfileJson(u);
    }

    /** Change password: verifies the OLD password before allowing the change. */
    public synchronized String changePassword(String email, String oldPassword, String newPassword)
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
        if (!u.hasPassword() || !verifyPassword(oldPassword, u.getPasswordHash())) {
            throw new InvalidInputException("Current password is incorrect.");
        }
        String oldHash = u.getPasswordHash();
        u.setPasswordHash(hashPassword(newPassword));
        try { persist(); }
        catch (RuntimeException e) { u.setPasswordHash(oldHash); throw e; }
        return ownProfileJson(u);
    }

    /** Sign up: register a new account with full profile (name, matric, contact). */
    public synchronized String signup(String email, String name, String course, String matricNo, String contact, String password)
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
        if (isStaff) {
            throw new InvalidInputException("Staff accounts must be created by an administrator; self-registration is not allowed.");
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
        try { persist(); }
        catch (RuntimeException e) { store.removeUser(email); throw e; }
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
    public synchronized String updateProfile(String email, String name, String matricNo, String contact, String course)
            throws InvalidInputException, NotFoundException {
    /** Finds any user (student or admin) by email or throws NotFoundException. */
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Please enter your full name.");
        if (matricNo == null || matricNo.trim().isEmpty()) throw new InvalidInputException("Please enter your matric/staff number.");
        if (contact == null || !contact.trim().matches("[0-9+() -.]{7,}")) {
            throw new InvalidInputException("Please enter a valid contact number (e.g. 012-345 6789).");
        }
        User u = findUser(email);
        DataStore.Snapshot snapshot = store.snapshot();
        String oldName = u.getName();
        String oldMatricNo = u.getMatricNo();
        String oldContact = u.getContact();
        String oldCourse = u instanceof Student ? ((Student) u).getCourse() : null;
        u.setName(name.trim());
        u.setMatricNo(matricNo.trim());
        u.setContact(contact.trim());
        if (u instanceof Student && course != null) ((Student) u).setCourse(course.trim());
        persistOrRollback(snapshot, () -> {
            u.setName(oldName);
            u.setMatricNo(oldMatricNo);
            u.setContact(oldContact);
            if (u instanceof Student) ((Student) u).setCourse(oldCourse);
        });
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

    public synchronized String addVenue(String name, int capacity, String facilities, String[] activities)
            throws InvalidInputException {
        return addVenue(name, capacity, facilities, activities, null, false, 0, "");
    }

    public synchronized String addVenue(String name, int capacity, String facilities, String[] activities,
                                        String[] slots, boolean rentRequired, double rentFee, String rentInfo)
            throws InvalidInputException {
        requireText("Venue name", name);
        if (capacity <= 0) throw new InvalidInputException("Capacity must be at least 1.");
        if (activities == null || activities.length == 0) throw new InvalidInputException("Pick at least one activity type.");
        for (String activity : activities) {
            boolean valid = false;
            for (String supported : ACTIVITY_TYPES) if (supported.equals(activity)) valid = true;
            if (!valid) throw new InvalidInputException("Unknown activity type: " + activity);
        }
        if (slots != null) {
            for (String slot : slots) {
                boolean valid = false;
                for (String supported : TIME_SLOTS) if (supported.equals(slot)) valid = true;
                if (!valid) throw new InvalidInputException("Unknown time slot: " + slot);
            }
        }
        if (rentRequired && (!Double.isFinite(rentFee) || rentFee < 0.5))
            throw new InvalidInputException("Please enter a valid rental fee (at least RM 0.50).");
        store.requireCapacity("venues", 1);
        Venue v = new Venue(store.nextVenueId(), name.trim(), capacity, facilities == null ? "" : facilities.trim(), activities, activities.length);
        if (slots != null) v.setSlots(slots);
        v.setRent(rentRequired, rentRequired ? rentFee : 0, rentRequired ? rentInfo : "");
        store.addVenue(v);
        try { persist(); }
        catch (RuntimeException e) { store.removeVenue(v.getId()); throw e; }
        return venueJson(v);
    }

    /** Deletes a venue and its bookings so the file history stays consistent. */
    public synchronized boolean deleteVenue(int id) throws NotFoundException, InvalidInputException {
        store.findVenue(id);
        for (int i = 0; i < store.getBookingCount(); i++) {
            if (store.getBookings()[i].getVenueId() == id)
                throw new InvalidInputException("A venue with booking history cannot be deleted.");
        }
        DataStore.Snapshot snapshot = store.snapshot();
        store.removeVenue(id);
        persistOrRollback(snapshot);
        return true;
    }

    // ---------------- bookings ----------------

    public synchronized String createBooking(int venueId, String date, String slot, String eventName,
                                String activity, int headcount, int paxLimit,
                                String organizer, String contact, String requesterEmail, String reason,
                                boolean teamEvent, int teamSize,
                                boolean paymentRequired, double fee, String paymentInfo)
            throws InvalidInputException, NotFoundException, SlotTakenException {
        Venue v = store.findVenue(venueId); // NotFoundException if bad id
        if (eventName == null || eventName.trim().isEmpty()) throw new InvalidInputException("Please enter an event name.");
        if (!isValidSlot(slot)) throw new InvalidInputException("Unknown time slot: " + slot);
        if (!v.allowsSlot(slot)) throw new InvalidInputException("This venue does not offer the selected time slot.");
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) throw new InvalidInputException("Date must be YYYY-MM-DD.");
        if (isEventExpired(date, slot) || hasEventStarted(date, slot)) {
            throw new InvalidInputException("Cannot book a date or time slot that has started or passed (Malaysia time).");
        }
        if (organizer == null || organizer.trim().isEmpty()) throw new InvalidInputException("Please write who is booking this place.");
        if (contact == null || !contact.trim().matches("[0-9-]{9,15}")) {
            throw new InvalidInputException("Contact number must be 9-15 characters: numbers and dashes (-) only, no spaces or other symbols.");
        }
        if (paxLimit <= 0) throw new InvalidInputException("Participant limit must be a number of at least 1.");
        if (teamEvent && (teamSize < 2 || teamSize > 20)) throw new InvalidInputException("Team size must be a number between 2 and 20.");
        if (paxLimit > v.getCapacity()) {
            throw new InvalidInputException("Participant limit " + paxLimit + " exceeds capacity of " + v.getName() + " (" + v.getCapacity() + ").");
        }
        // Headcount is an estimate; validate it independently from the registration limit.
        if (headcount <= 0) headcount = paxLimit;
        if (headcount > v.getCapacity()) {
            throw new InvalidInputException("Estimated headcount " + headcount + " exceeds capacity of " + v.getName() + " (" + v.getCapacity() + ").");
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
        if (!Double.isFinite(fee) || fee < 0 || (paymentRequired && fee < 0.5)) {
            throw new InvalidInputException("Fee must be a number of at least RM 0.50.");
        }
        b.setFee(paymentRequired ? fee : 0);
        b.setPaymentInfo(paymentRequired ? paymentInfo : "");
        // rent comes from the venue's admin-set fee
        b.setRentRequired(v.isRentRequired());
        b.setRentFee(v.isRentRequired() ? v.getRentFee() : 0);
        b.setRentInfo(v.isRentRequired() ? v.getRentInfo() : "");
        b.setRentStatus(v.isRentRequired() ? "pending" : "");
        store.requireCapacity("bookings", 1);
        store.addBooking(b);
        try { persist(); }
        catch (RuntimeException e) { store.removeBooking(b.getId()); throw e; }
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

    private boolean hasEventStarted(String date, String slot) throws InvalidInputException {
        try {
            java.time.LocalDate eventDate = java.time.LocalDate.parse(date);
            java.time.LocalTime startTime = java.time.LocalTime.parse(slot.substring(0, 5));
            java.time.ZonedDateTime now = java.time.ZonedDateTime.now(
                    java.time.ZoneId.of("Asia/Kuala_Lumpur"));
            return eventDate.isBefore(now.toLocalDate())
                    || (eventDate.equals(now.toLocalDate()) && !now.toLocalTime().isBefore(startTime));
        } catch (java.time.DateTimeException | IndexOutOfBoundsException e) {
            throw new InvalidInputException("Date or time slot is invalid.");
        }
    }

    /** Admin decision on a booking. Approving broadcasts the event to all students.
     *  Rent rule: a booking at a rent-charging venue cannot be approved until
     *  the renter's payment is confirmed (submitted receipts are accepted on approve). */
    public synchronized String decideBooking(int id, boolean approve)
            throws NotFoundException, RentUnpaidException, InvalidInputException {
        Booking b = store.findBooking(id);
        if (approve && isEventExpired(b.getDate(), b.getSlot())) {
            throw new InvalidInputException("Cannot approve a booking whose event time has passed (Malaysia time).");
        }
        boolean alreadyApproved = Booking.APPROVED.equals(b.getStatus());
        if (approve && !alreadyApproved) store.requireCapacity("broadcasts", 1);
        DataStore.Snapshot snapshot = store.snapshot();
        String oldStatus = b.getStatus();
        String oldRentStatus = b.getRentStatus();
        long oldRentRejectedAt = b.getRentRejectedAt();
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
            if (!alreadyApproved) {
                Venue v;
                try { v = store.findVenue(b.getVenueId()); } catch (NotFoundException e) { v = null; }
                String text = "NEW EVENT: \"" + b.getEventName() + "\" — " + b.getDate() + ", " + b.getSlot()
                            + " at " + (v == null ? "venue" : v.getName()) + ". Open CampusEvent to participate!";
                store.addBroadcast(new Broadcast(text, System.currentTimeMillis(), b.getId()));
            }
        } else {
            clearEventParticipation(id);
        }
        persistOrRollback(snapshot, () -> {
            b.setStatus(oldStatus);
            b.setRentStatus(oldRentStatus);
            b.setRentRejectedAt(oldRentRejectedAt);
        });
        return bookingJson(b, null, true);
    }

    // ---------------- participation ----------------

    public synchronized String join(int bookingId, String email, String name, String course, String year, String contact, String teamAction, String teamCodeIn)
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
        store.requireCapacity("participations", 1);
        if (b.isTeamEvent()) {
            if (!"create".equals(teamAction) && !"join".equals(teamAction))
                throw new InvalidInputException("Choose to create a team or join one using its code.");
            int size = b.getTeamSize() > 0 ? b.getTeamSize() : 4;
            store.requireCapacity("team members", 1);
            if (teamAction != null && teamAction.equals("join")) {
                Team t = store.findTeamByCode(teamCodeIn == null ? "" : teamCodeIn.trim(), bookingId);
                if (t == null) throw new InvalidTeamCodeException("Team code not found. Check the code with your friend.");
                if (store.countTeamMembers(t.getId()) >= size)
                    throw new TeamFullException(t.getTeamName(), size);
                teamCode = t.getCode();
                store.addTeamMember(new Participation(email.trim().toLowerCase(), -t.getId(), name.trim(), course.trim(), year.trim(), contact.trim(), System.currentTimeMillis(), false));
            } else {
                store.requireCapacity("teams", 1);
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
        try { persist(); }
        catch (RuntimeException e) {
            store.removeParticipation(np.getEmail(), bookingId);
            if (b.isTeamEvent()) removeTeamMembership(np.getEmail(), bookingId);
            throw e;
        }
        String teamPart = b.isTeamEvent() ? ",\"teamCode\":\"" + teamCode + "\"" : "";
        return "{\"joined\":true,\"going\":" + store.countParticipations(bookingId) + ",\"limit\":" + limit + teamPart + "}";
    }

    /** Step 1 of leaving: participant files a leave request with a reason. */
    public synchronized String requestLeave(int bookingId, String email, String reason)
            throws NotFoundException, InvalidInputException, NotParticipatingException {
        Booking b = store.findBooking(bookingId);
        if (reason == null || reason.trim().isEmpty()) throw new InvalidInputException("Please give a reason so the organizer can decide.");
        if (!store.isParticipating(email, bookingId)) throw new NotParticipatingException(email, b.getEventName());
        for (int i = 0; i < store.getLeaveRequestCount(); i++) {
            LeaveRequest existing = store.getLeaveRequests()[i];
            if (existing.getBookingId() == bookingId && existing.getEmail().equalsIgnoreCase(email)
                    && existing.getStatus().equals(LeaveRequest.PENDING)) {
                throw new InvalidInputException("You already have a pending leave request for this event.");
            }
        }
        store.requireCapacity("leave requests", 1);
        LeaveRequest r = new LeaveRequest(store.nextLeaveId(), bookingId, email, nameOf(email), reason.trim(), LeaveRequest.PENDING, System.currentTimeMillis());
        store.addLeaveRequest(r);
        try { persist(); }
        catch (RuntimeException e) { store.removeLeaveRequest(r.getId()); throw e; }
        return "{\"leaveRequested\":true,\"id\":" + r.getId() + "}";
    }

    /** Step 2 of leaving: organizer (event requester) or admin approves/declines. */
    public synchronized String decideLeave(int reqId, boolean approve, String deciderEmail)
            throws NotFoundException, InvalidInputException {
        LeaveRequest r = null;
        for (int i = 0; i < store.getLeaveRequestCount(); i++) {
            if (store.getLeaveRequests()[i].getId() == reqId) { r = store.getLeaveRequests()[i]; break; }
        }
        if (r == null) throw new NotFoundException("Leave request", String.valueOf(reqId));
        if (!LeaveRequest.PENDING.equals(r.getStatus()))
            throw new InvalidInputException("This leave request has already been processed.");
        Booking b = store.findBooking(r.getBookingId());
        boolean organizer = b.getRequesterEmail() != null
                && b.getRequesterEmail().equalsIgnoreCase(deciderEmail);
        boolean admin = false;
        try { admin = findUser(deciderEmail) instanceof Admin; }
        catch (NotFoundException ignored) { }
        if (!organizer && !admin) throw new InvalidInputException("Only the event organizer or an administrator can decide this request.");
        LeaveRequest leaveRequest = r;
        DataStore.Snapshot snapshot = store.snapshot();
        String oldStatus = r.getStatus();
        Team[] previousTeams = java.util.Arrays.copyOf(store.getTeams(), store.getTeamCount());
        String[] previousCaptainEmails = new String[previousTeams.length];
        String[] previousCaptainNames = new String[previousTeams.length];
        for (int i = 0; i < previousTeams.length; i++) {
            previousCaptainEmails[i] = previousTeams[i].getCaptainEmail();
            previousCaptainNames[i] = previousTeams[i].getCaptainName();
        }
        r.setStatus(approve ? LeaveRequest.APPROVED : LeaveRequest.REJECTED);
        if (approve) {
            removeTeamMembership(r.getEmail(), r.getBookingId());
            store.removeParticipation(r.getEmail(), r.getBookingId()); // frees the place
        }
        persistOrRollback(snapshot, () -> {
            leaveRequest.setStatus(oldStatus);
            for (int i = 0; i < previousTeams.length; i++)
                previousTeams[i].setCaptain(previousCaptainEmails[i], previousCaptainNames[i]);
        });
        return "{\"reqId\":" + r.getId() + ",\"status\":\"" + r.getStatus() + "\"}";
    }

    private String nameOf(String email) {
        for (int i = 0; i < store.getUserCount(); i++) {
            if (store.getUsers()[i].getEmail().equals(email)) return store.getUsers()[i].getName();
        }
        return email;
    }

    private boolean removeTeamMembership(String email, int bookingId) {
        boolean removed = false;
        for (int i = 0; i < store.getTeamCount(); ) {
            Team team = store.getTeams()[i];
            if (team.getBookingId() != bookingId || !store.isTeamMember(email, team.getId())) {
                i++;
                continue;
            }
            store.removeTeamMember(email, team.getId());
            removed = true;
            if (store.countTeamMembers(team.getId()) == 0) {
                store.removeTeam(team.getId());
                continue;
            }
            if (team.getCaptainEmail().equalsIgnoreCase(email)) {
                for (int j = 0; j < store.getTeamMemberCount(); j++) {
                    Participation member = store.getTeamMembers()[j];
                    if (member.getBookingId() == -team.getId()) {
                        team.setCaptain(member.getEmail(), member.getName());
                        break;
                    }
                }
            }
            i++;
        }
        return removed;
    }

    private void clearTeamsForBooking(int bookingId) {
        for (int i = store.getTeamCount() - 1; i >= 0; i--) {
            Team team = store.getTeams()[i];
            if (team.getBookingId() != bookingId) continue;
            for (int j = store.getTeamMemberCount() - 1; j >= 0; j--) {
                Participation member = store.getTeamMembers()[j];
                if (member.getBookingId() == -team.getId()) {
                    store.removeTeamMember(member.getEmail(), team.getId());
                }
            }
            store.removeTeam(team.getId());
        }
    }

    private void clearEventParticipation(int bookingId) {
        clearTeamsForBooking(bookingId);
        for (int i = 0; i < store.getParticipationCount(); ) {
            if (store.getParticipations()[i].getBookingId() == bookingId) {
                store.removeParticipation(store.getParticipations()[i].getEmail(), bookingId);
            } else i++;
        }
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
    public synchronized String setTeamEvent(int bookingId, int teamSize, String requesterEmail)
            throws NotFoundException, InvalidInputException {
        Booking b = store.findBooking(bookingId);
        if (teamSize < 2 || teamSize > 20) throw new InvalidInputException("Team size must be between 2 and 20.");
        if (requesterEmail == null || b.getRequesterEmail() == null
                || !b.getRequesterEmail().equalsIgnoreCase(requesterEmail)) {
            throw new InvalidInputException("Only the organizer of this event can enable teams.");
        }
        boolean oldTeamEvent = b.isTeamEvent();
        int oldTeamSize = b.getTeamSize();
        DataStore.Snapshot snapshot = store.snapshot();
        b.setTeamEvent(true);
        b.setTeamSize(teamSize);
        persistOrRollback(snapshot, () -> {
            b.setTeamEvent(oldTeamEvent);
            b.setTeamSize(oldTeamSize);
        });
        return bookingJson(b, requesterEmail, false);
    }

    /** Participant creates a team; becomes captain. Returns the code to share. */
    public synchronized String createTeam(int bookingId, String email, String name, String course, String teamName)
            throws NotFoundException, InvalidInputException, EventFullException {
        Booking b = store.findBooking(bookingId);
        if (!b.isTeamEvent()) throw new InvalidInputException("This event is not a team event.");
        ensureOpenForRegistration(b, email);
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Please enter your name.");
        if (teamName == null || teamName.trim().isEmpty()) throw new InvalidInputException("Please enter a team name.");
        if (store.isParticipating(email, bookingId)) throw new InvalidInputException("You already joined this event.");
        int limit = b.getPaxLimit() > 0 ? b.getPaxLimit() : b.getHeadcount();
        if (store.countParticipations(bookingId) >= limit) throw new EventFullException(b.getEventName(), limit);
        store.requireCapacity("teams", 1);
        store.requireCapacity("team members", 1);
        store.requireCapacity("participations", 1);
        String code = randomCode();
        // ensure unique code
        while (store.findTeamByCode(code, bookingId) != null) code = randomCode();
        Team t = new Team(store.nextTeamId(), bookingId, code, teamName.trim(),
                email, name.trim(), b.getTeamSize());
        store.addTeam(t);
        // captain is the first member
        store.addTeamMember(new Participation(email, -t.getId(), name.trim(), course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false));
        // also counts as event participation
        Participation participation = new Participation(email, bookingId, name.trim(),
                course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false);
        if (b.isPaymentRequired()) participation.setPaymentStatus("pending");
        participation.setTeamCode(code);
        store.addParticipation(participation);
        try { persist(); }
        catch (RuntimeException e) {
            store.removeParticipation(email, bookingId);
            removeTeamMembership(email, bookingId);
            throw e;
        }
        return "{\"teamId\":" + t.getId() + ",\"code\":" + Json.str(t.getCode())
                + ",\"teamName\":" + Json.str(t.getTeamName()) + "}";
    }

    /** Participant joins an existing team by code. */
    public synchronized String joinTeam(int bookingId, String email, String name, String course, String code)
            throws NotFoundException, EventFullException, InvalidInputException, TeamFullException, InvalidTeamCodeException {
        Booking b = store.findBooking(bookingId);
        if (!b.isTeamEvent()) throw new InvalidInputException("This event is not a team event.");
        ensureOpenForRegistration(b, email);
        if (name == null || name.trim().isEmpty()) throw new InvalidInputException("Please enter your name.");
        if (store.isParticipating(email, bookingId)) throw new InvalidInputException("You already joined this event.");
        int limit = b.getPaxLimit() > 0 ? b.getPaxLimit() : b.getHeadcount();
        if (store.countParticipations(bookingId) >= limit) throw new EventFullException(b.getEventName(), limit);
        Team t = store.findTeamByCode(code == null ? "" : code.trim(), bookingId);
        if (t == null) throw new InvalidTeamCodeException("No team found with code " + code + " for this event.");
        if (store.countTeamMembers(t.getId()) >= t.getMaxSize()) throw new TeamFullException(t.getTeamName(), t.getMaxSize());
        store.requireCapacity("team members", 1);
        store.requireCapacity("participations", 1);
        store.addTeamMember(new Participation(email, -t.getId(), name.trim(), course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false));
        Participation participation = new Participation(email, bookingId, name.trim(),
                course == null ? "" : course.trim(), "", "", System.currentTimeMillis(), false);
        if (b.isPaymentRequired()) participation.setPaymentStatus("pending");
        participation.setTeamCode(t.getCode());
        store.addParticipation(participation);
        try { persist(); }
        catch (RuntimeException e) {
            store.removeParticipation(email, bookingId);
            removeTeamMembership(email, bookingId);
            throw e;
        }
        return "{\"joined\":true,\"teamName\":" + Json.str(t.getTeamName())
                + ",\"code\":" + Json.str(t.getCode()) + "}";
    }

    private void ensureOpenForRegistration(Booking booking, String email) throws InvalidInputException {
        if (email == null || email.trim().isEmpty()) throw new InvalidInputException("Email cannot be empty.");
        if (!Booking.APPROVED.equals(booking.getStatus()))
            throw new InvalidInputException("Event is not open for joining yet.");
        if (isEventExpired(booking.getDate(), booking.getSlot()))
            throw new InvalidInputException("Registration is closed because this event has already passed (Malaysia time).");
        if (booking.getRequesterEmail() != null && booking.getRequesterEmail().equalsIgnoreCase(email))
            throw new InvalidInputException("The event organizer cannot participate in their own event.");
    }

    // ---------------- event participation payments ----------------

    static final long PAYMENT_RESUBMIT_WINDOW_MS = 24L * 60 * 60 * 1000;

    /** Participant marks their event fee as paid (with receipt reference). */
    public synchronized String paymentMark(int bookingId, String email, String action, String note)
            throws NotFoundException, InvalidInputException, NotParticipatingException {
        Booking b = store.findBooking(bookingId);
        if (!b.isPaymentRequired()) throw new InvalidInputException("This event does not require payment.");
        Participation me = findParticipation(bookingId, email);
        DataStore.Snapshot snapshot = store.snapshot();
        String oldStatus = me.getPaymentStatus();
        String oldNote = me.getPaymentNote();
        long oldRejectedAt = me.getPaymentRejectedAt();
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
        persistOrRollback(snapshot, () -> {
            me.setPaymentStatus(oldStatus);
            me.setPaymentNote(oldNote);
            me.setPaymentRejectedAt(oldRejectedAt);
        });
        return "{\"paymentStatus\":\"" + me.getPaymentStatus() + "\"}";
    }

    /** Organizer confirms or rejects a participant's payment. */
    public synchronized String paymentConfirm(int bookingId, String organizerEmail, String participantEmail, boolean confirm)
            throws NotFoundException, InvalidInputException, NotParticipatingException {
        Booking b = store.findBooking(bookingId);
        if (organizerEmail == null || b.getRequesterEmail() == null
                || !b.getRequesterEmail().equalsIgnoreCase(organizerEmail)) {
            throw new InvalidInputException("Only the organizer can confirm payments.");
        }
        Participation target = findParticipation(bookingId, participantEmail);
        if (!target.getPaymentStatus().equals("submitted"))
            throw new InvalidInputException("This participant has not submitted a payment yet.");
        DataStore.Snapshot snapshot = store.snapshot();
        String oldStatus = target.getPaymentStatus();
        long oldRejectedAt = target.getPaymentRejectedAt();
        if (confirm) {
            target.setPaymentStatus("paid");
            target.setPaymentRejectedAt(0);
        } else {
            target.setPaymentStatus("rejected");
            target.setPaymentRejectedAt(nowMs());
        }
        persistOrRollback(snapshot, () -> {
            target.setPaymentStatus(oldStatus);
            target.setPaymentRejectedAt(oldRejectedAt);
        });
        return "{\"paymentStatus\":\"" + target.getPaymentStatus() + "\"}";
    }

    /** 24h rule: rejected payments past the deadline lose the seat. Called on every state read. */
    public synchronized void sweepRejectedPayments() {
        DataStore.Snapshot snapshot = store.snapshot();
        Booking[] previousBookings = java.util.Arrays.copyOf(store.getBookings(), store.getBookingCount());
        String[] previousBookingStatuses = new String[previousBookings.length];
        long[] previousRentRejectedAt = new long[previousBookings.length];
        for (int i = 0; i < previousBookings.length; i++) {
            previousBookingStatuses[i] = previousBookings[i].getStatus();
            previousRentRejectedAt[i] = previousBookings[i].getRentRejectedAt();
        }
        Team[] previousTeams = java.util.Arrays.copyOf(store.getTeams(), store.getTeamCount());
        String[] previousCaptainEmails = new String[previousTeams.length];
        String[] previousCaptainNames = new String[previousTeams.length];
        for (int i = 0; i < previousTeams.length; i++) {
            previousCaptainEmails[i] = previousTeams[i].getCaptainEmail();
            previousCaptainNames[i] = previousTeams[i].getCaptainName();
        }
        boolean changed = false;
        for (int i = 0; i < store.getBookingCount(); i++) {
            Booking b = store.getBookings()[i];
            if (b.isPaymentRequired()) {
                for (int j = store.getParticipationCount() - 1; j >= 0; j--) {
                    Participation p = store.getParticipations()[j];
                    if (p.getBookingId() != b.getId() || !p.getPaymentStatus().equals("rejected")) continue;
                    long rejectedAt = p.getPaymentRejectedAt();
                    if (rejectedAt > 0 && nowMs() - rejectedAt > PAYMENT_RESUBMIT_WINDOW_MS) {
                        removeTeamMembership(p.getEmail(), b.getId());
                        store.removeParticipation(p.getEmail(), b.getId());
                        changed = true;
                    }
                }
            }
            // rent: rejected rent past 24h -> booking auto-rejected (slot freed)
            if (b.isRentRequired() && b.getRentStatus().equals("rejected")
                    && !b.getStatus().equals(Booking.REJECTED)) {
                long rejectedAt = b.getRentRejectedAt();
                if (rejectedAt > 0 && nowMs() - rejectedAt > PAYMENT_RESUBMIT_WINDOW_MS) {
                    b.setStatus(Booking.REJECTED);
                    clearEventParticipation(b.getId());
                    changed = true;
                }
            }
        }
        if (changed) {
            persistOrRollback(snapshot, () -> {
                for (int i = 0; i < previousBookings.length; i++) {
                    previousBookings[i].setStatus(previousBookingStatuses[i]);
                    previousBookings[i].setRentRejectedAt(previousRentRejectedAt[i]);
                }
                for (int i = 0; i < previousTeams.length; i++)
                    previousTeams[i].setCaptain(previousCaptainEmails[i], previousCaptainNames[i]);
            });
        }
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
    public synchronized String rentMark(int bookingId, String email, String action, String note)
            throws NotFoundException, InvalidInputException {
        Booking b = store.findBooking(bookingId);
        if (!b.isRentRequired()) throw new InvalidInputException("This venue does not require a rental payment.");
        if (email == null || b.getRequesterEmail() == null || !b.getRequesterEmail().equalsIgnoreCase(email))
            throw new InvalidInputException("Only the booking's requester can submit this payment.");
        DataStore.Snapshot snapshot = store.snapshot();
        String oldStatus = b.getRentStatus();
        String oldNote = b.getRentNote();
        String oldReceipt = b.getRentReceipt();
        long oldRejectedAt = b.getRentRejectedAt();
        int oldAttempts = b.getRentAttempts();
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
        persistOrRollback(snapshot, () -> {
            b.setRentStatus(oldStatus);
            b.setRentNote(oldNote);
            b.setRentReceipt(oldReceipt);
            b.setRentRejectedAt(oldRejectedAt);
            b.setRentAttempts(oldAttempts);
        });
        return "{\"rentStatus\":\"" + b.getRentStatus() + "\"}";
    }

    /** Admin accepts (auto-approves booking) or rejects (auto-rejects) the rent receipt. */
    public synchronized String rentConfirm(int bookingId, boolean confirm) throws NotFoundException, InvalidInputException, RentUnpaidException {
        Booking b = store.findBooking(bookingId);
        if (!b.isRentRequired()) throw new InvalidInputException("This venue does not require a rental payment.");
        if (!b.getRentStatus().equals("submitted"))
            throw new RentUnpaidException(b.getEventName(), b.getRentFee());
        if (confirm && !Booking.APPROVED.equals(b.getStatus())) store.requireCapacity("broadcasts", 1);
        DataStore.Snapshot snapshot = store.snapshot();
        String oldStatus = b.getStatus();
        String oldRentStatus = b.getRentStatus();
        long oldRentRejectedAt = b.getRentRejectedAt();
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
            clearEventParticipation(bookingId);
        }
        persistOrRollback(snapshot, () -> {
            b.setStatus(oldStatus);
            b.setRentStatus(oldRentStatus);
            b.setRentRejectedAt(oldRentRejectedAt);
        });
        return "{\"rentStatus\":\"" + b.getRentStatus() + "\",\"bookingStatus\":\"" + b.getStatus() + "\"}";
    }

    /*

    /** Receipt/poster image upload shared by event payments and rent payments. */
    public String uploadImage(int bookingId, String dataUrl, String kind)
            throws NotFoundException, InvalidInputException {
        if (!"payment".equals(kind) && !"rent".equals(kind)
                && !"receipt".equals(kind) && !"poster".equals(kind))
            throw new InvalidInputException("Unknown upload type.");
        if ("receipt".equals(kind)) kind = "payment";
    /** The organizer cancels their own booking; frees the slot for others. */
        if (dataUrl == null) throw new InvalidInputException("Please upload a PNG or JPEG image.");
        int comma = dataUrl.indexOf(',');
        if (comma < 0) throw new InvalidInputException("Image data is invalid.");
        String header = dataUrl.substring(0, comma).toLowerCase(java.util.Locale.ROOT);
        String ext;
        if ("data:image/png;base64".equals(header)) ext = "png";
        else if ("data:image/jpeg;base64".equals(header) || "data:image/jpg;base64".equals(header)) ext = "jpg";
        else throw new InvalidInputException("Receipts must be PNG or JPEG images.");
        String base64 = dataUrl.substring(comma + 1);
        if (base64.length() > ((5 * 1024 * 1024 + 2) / 3) * 4)
            throw new InvalidInputException("Image too large (maximum 5 MB).");
        byte[] raw;
        try {
            raw = java.util.Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException("Invalid image data.");
        }
        if (raw.length == 0 || raw.length > 5 * 1024 * 1024)
            throw new InvalidInputException("Image is empty or exceeds the 5 MB limit.");
        boolean correctSignature = "png".equals(ext)
                ? raw.length >= 8 && (raw[0] & 0xff) == 0x89 && raw[1] == 'P'
                    && raw[2] == 'N' && raw[3] == 'G'
                : raw.length >= 3 && (raw[0] & 0xff) == 0xff
                    && (raw[1] & 0xff) == 0xd8 && (raw[2] & 0xff) == 0xff;
        if (!correctSignature) throw new InvalidInputException("The selected image does not match its file type.");
        try {
            if (javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(raw)) == null)
                throw new InvalidInputException("The selected image is corrupted or unsupported.");
        } catch (java.io.IOException e) {
            throw new InvalidInputException("The selected image is corrupted or unsupported.");
        }
        boolean publicPoster = "poster".equals(kind);
        java.nio.file.Path dir = publicPoster
                ? new java.io.File("web/uploads").toPath()
                : files.getPrivateReceiptDirectory();
        String prefix = "rent".equals(kind) ? "rent" : publicPoster ? "poster" : "payment";
        String filename = prefix + "-" + bookingId + "-"
                + java.util.UUID.randomUUID().toString().replace("-", "") + "." + ext;
        java.nio.file.Path target = dir.resolve(filename);
        java.nio.file.Path temp = null;
        try {
            java.nio.file.Files.createDirectories(dir);
            temp = java.nio.file.Files.createTempFile(dir, "upload-", ".tmp");
            Files.write(temp, raw);
            try {
                Files.move(temp, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(temp, target);
            }
        } catch (java.io.IOException e) {
            throw new InvalidInputException("Could not save the image: " + e.getMessage());
        } finally {
            if (temp != null) {
                try { Files.deleteIfExists(temp); }
                catch (java.io.IOException e) { System.out.println("[Upload] Could not remove temporary file: " + e.getMessage()); }
            }
        }
        return publicPoster ? "uploads/" + filename : "private-receipts/" + filename;
    }

    // ---------------- cancel booking (organizer cancels a pending request) ----------------

    /** The organizer cancels their own booking; frees the slot for others. */
    public synchronized String cancelBooking(int bookingId, String requesterEmail)
            throws NotFoundException, InvalidInputException {
        Booking b = store.findBooking(bookingId);
        if (requesterEmail == null || b.getRequesterEmail() == null
                || !b.getRequesterEmail().equalsIgnoreCase(requesterEmail)) {
            throw new InvalidInputException("Only the organizer who created this booking can cancel it.");
        }
        if (!b.getStatus().equals(Booking.PENDING)) throw new InvalidInputException("Only pending requests can be cancelled.");
        DataStore.Snapshot snapshot = store.snapshot();
        String oldStatus = b.getStatus();
        b.setStatus(Booking.REJECTED);
        persistOrRollback(snapshot, () -> b.setStatus(oldStatus));
        return "{\"cancelled\":true}";
    }

    // ---------------- edit booking (organizer updates details) ----------------

    /** The organizer edits event details; validates the same rules as creation. */
    public synchronized String updateBooking(int bookingId, String eventName, String activity,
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
        DataStore.Snapshot snapshot = store.snapshot();
        String oldEventName = b.getEventName();
        String oldActivity = b.getActivity();
        int oldPaxLimit = b.getPaxLimit();
        String oldOrganizer = b.getOrganizer();
        String oldContact = b.getContact();
        String oldReason = b.getReason();
        b.setEventDetails(eventName.trim(), activity, paxLimit, organizer.trim(), contact.trim(),
                reason == null ? "" : reason.trim());
        persistOrRollback(snapshot, () -> b.setEventDetails(oldEventName, oldActivity,
                oldPaxLimit, oldOrganizer, oldContact, oldReason));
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
        int hc = extractParticipantCount(question);
        if (hasAmbiguousActivity(question)) return false;
        String activity = requestedActivity(question);
        String lowerAnswer = answer.toLowerCase(java.util.Locale.ROOT);
        double budget = requestedBudget(question);
        String date = requestedDate(question);
        String slot = requestedSlot(question);
        int mentioned = 0;
        for (int i = 0; i < store.getVenueCount(); i++) {
            Venue v = store.getVenues()[i];
            if (lowerAnswer.contains(v.getName().toLowerCase(java.util.Locale.ROOT))) {
                mentioned++;
                if (hc > 0 && v.getCapacity() < hc) return false;
                if (!venueMatchesRequest(v, activity, question.toLowerCase(java.util.Locale.ROOT))) return false;
                if (budget >= 0 && v.isRentRequired() && v.getRentFee() > budget) return false;
                if (!date.isEmpty() && !slotFreeOn(v, date, slot)) return false;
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
        return mentioned > 0;
    }

    int extractParticipantCount(String question) {
        String text = question == null ? "" : question;
        text = text.replaceAll("\\b\\d{4}-\\d{2}-\\d{2}\\b", " ")
                .replaceAll("\\b\\d{1,2}:\\d{2}(?:-\\d{1,2}:\\d{2})?\\b", " ")
                .replaceAll("(?i)\\b(?:rm|myr)\\s*\\d+(?:\\.\\d{1,2})?\\b", " ");
        java.util.regex.Matcher withUnit = java.util.regex.Pattern.compile(
                "(?i)\\b(\\d{1,3}(?:,\\d{3})+|\\d{1,5})\\s*(?:students?|people|participants?|attendees?|persons?|pax)\\b")
                .matcher(text);
        if (withUnit.find()) return Integer.parseInt(withUnit.group(1).replace(",", ""));
        java.util.regex.Matcher withContext = java.util.regex.Pattern.compile(
                "(?i)\\b(?:for|with|around|about|approximately)\\s+(\\d{1,3}(?:,\\d{3})+|\\d{1,5})\\b")
                .matcher(text);
        return withContext.find() ? Integer.parseInt(withContext.group(1).replace(",", "")) : 0;
    }

    double requestedBudget(String question) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
                "(?i)\\b(?:rm|myr)\\s*(\\d+(?:\\.\\d{1,2})?)\\b")
                .matcher(question == null ? "" : question);
        return matcher.find() ? Double.parseDouble(matcher.group(1)) : -1;
    }

    String requestedDate(String question) {
        String text = question == null ? "" : question;
        java.util.regex.Matcher iso = java.util.regex.Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}\\b").matcher(text);
        if (iso.find()) {
            try {
                return java.time.LocalDate.parse(iso.group()).toString();
            } catch (java.time.DateTimeException e) {
                return "";
            }
        }
        java.util.regex.Matcher dayFirst = java.util.regex.Pattern.compile(
                "(?i)\\b(\\d{1,2})\\s+([a-z]+)\\s+(\\d{4})\\b").matcher(text);
        if (dayFirst.find()) return normalizeDate(dayFirst.group(1), dayFirst.group(2), dayFirst.group(3));
        java.util.regex.Matcher monthFirst = java.util.regex.Pattern.compile(
                "(?i)\\b([a-z]+)\\s+(\\d{1,2}),?\\s+(\\d{4})\\b").matcher(text);
        if (monthFirst.find()) return normalizeDate(monthFirst.group(2), monthFirst.group(1), monthFirst.group(3));
        return "";
    }

    private String normalizeDate(String dayText, String monthText, String yearText) {
        String monthName = monthText.toLowerCase(java.util.Locale.ROOT);
        int month;
        switch (monthName) {
            case "jan": case "january": month = 1; break;
            case "feb": case "february": month = 2; break;
            case "mar": case "march": month = 3; break;
            case "apr": case "april": month = 4; break;
            case "may": month = 5; break;
            case "jun": case "june": month = 6; break;
            case "jul": case "july": month = 7; break;
            case "aug": case "august": month = 8; break;
            case "sep": case "september": month = 9; break;
            case "oct": case "october": month = 10; break;
            case "nov": case "november": month = 11; break;
            case "dec": case "december": month = 12; break;
            default: return "";
        }
        try {
            return java.time.LocalDate.of(Integer.parseInt(yearText), month, Integer.parseInt(dayText)).toString();
        } catch (java.time.DateTimeException | NumberFormatException e) {
            return "";
        }
    }

    String requestedSlot(String question) {
        String text = question == null ? "" : question;
        for (String timeSlot : TIME_SLOTS) {
            if (text.contains(timeSlot.substring(0, 5))) return timeSlot;
        }
        return "";
    }

    String requestedActivity(String question) {
        String q = question == null ? "" : question.toLowerCase(java.util.Locale.ROOT);
        if (q.contains("workshop") || q.contains("coding")) return "Workshop";
        if (q.contains("lecture") || q.contains("seminar")) return "Lecture / Seminar";
        if (q.contains("concert") || q.contains("performance") || q.contains("sing")) return "Concert / Performance";
        if (q.contains("exam") || q.contains("test")) return "Exam";
        if (q.contains("ceremony") || q.contains("graduation") || q.contains("convocation")) return "Ceremony";
        if (q.contains("study") || q.contains("revision")) return "Study Group";
        if (q.contains("meeting")) return "Club Meeting";
        if (q.contains("swim") || q.contains("basketball") || q.contains("badminton")
                || q.contains("futsal") || q.contains("football") || q.contains("volleyball")
                || q.contains("tennis") || q.contains("fun run") || q.contains("marathon")
                || q.contains("jog") || q.contains("esport")) return "Sports";
        return "";
    }

    boolean hasAmbiguousActivity(String question) {
        String q = question == null ? "" : question.toLowerCase(java.util.Locale.ROOT);
        if (requestedActivity(question).length() > 0) return false;
        boolean asksForVenue = q.contains("venue") || q.contains("where can") || q.contains("recommend")
                || q.contains("suggest") || q.contains("hold") || q.contains("organize") || q.contains("organise");
        return asksForVenue && (q.contains("sport") || q.contains("event") || q.contains("activity"));
    }

    /** Keyword-based fallback answer using the venue database.
     *  Applies the same rules as the AI prompt: match the activity to actual
     *  facilities, never exceed capacity, respect rental fees, and suggest
     *  split sessions only when practical. */
    String ruleFallback(String question) {
        String q = question.toLowerCase();
        int hc = extractParticipantCount(question);
        if (q.contains("how") && q.contains("book") && q.contains("venue")) {
            return "Open the Venues tab, choose a venue, select an available date and time slot, complete the booking form, and submit the request. Track its status in My Bookings.";
        }
        if (q.contains("how") && (q.contains("join") || q.contains("attend")) && (q.contains("paid") || q.contains("payment"))) {
            return "Open Discover Events, choose the paid event, and select Join. Enter the payment reference and upload the receipt image when prompted. Check the event payment status in My Calendar.";
        }
        if (hasAmbiguousActivity(question)) {
            return "Which specific activity or sport are you planning? The suitable venues depend on the facilities you need.";
        }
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
        double budget = requestedBudget(question);
        String date = requestedDate(question);
        String slot = requestedSlot(question);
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
        if (qLower.contains("workshop")) return fac.contains("projector") || fac.contains("computer");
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
        if (slot == null || slot.isEmpty()) {
            for (String candidate : TIME_SLOTS) {
                if (v.allowsSlot(candidate) && slotFreeOn(v, date, candidate)) return true;
            }
            return false;
        }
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
        boolean isOrganizer = viewerEmail != null && b.getRequesterEmail() != null
                && b.getRequesterEmail().equalsIgnoreCase(viewerEmail);
        boolean privilegedViewer = viewerIsStaff || isOrganizer;
        boolean canViewRentReceipt = isOrganizer
                || (viewerIsStaff && "submitted".equals(b.getRentStatus()));
        boolean allowed = viewerEmail != null && (isOrganizer || viewerIsStaff);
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
            boolean ownParticipation = viewerEmail != null && p.getEmail().equalsIgnoreCase(viewerEmail);
            if (!privilegedViewer && !ownParticipation) continue;
            if (!fp) parts.append(",");
            parts.append("{\"email\":").append(Json.str(p.getEmail()))
                 .append(",\"name\":").append(Json.str(p.getName()))
                 .append(",\"course\":").append(Json.str(p.getCourse()))
                 .append(",\"year\":").append(Json.str(p.getYear()))
                 .append(",\"contact\":").append(Json.str(p.getContact()))
                 .append(",\"paymentStatus\":").append(Json.str(p.getPaymentStatus()))
                 .append(",\"paymentNote\":").append(Json.str(p.getPaymentNote()))
                 .append(",\"hasReceipt\":").append(Json.bool(p.getReceipt() != null && !p.getReceipt().isEmpty()
                         && (!viewerIsStaff || "submitted".equals(p.getPaymentStatus()))))
                 .append(",\"teamCode\":").append(Json.str(p.getTeamCode())).append("}");
            fp = false;
        }
        parts.append("]");
        // pending leave requests for organizer inbox
        StringBuilder leaves = new StringBuilder("[");
        boolean fl = true;
        for (int i = 0; i < store.getLeaveRequestCount(); i++) {
            LeaveRequest r = store.getLeaveRequests()[i];
            if (!privilegedViewer || r.getBookingId() != b.getId()
                    || !r.getStatus().equals(LeaveRequest.PENDING)) continue;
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
                if (!privilegedViewer && (viewerEmail == null || !tm.getEmail().equalsIgnoreCase(viewerEmail))) continue;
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
            + ",\"rentNote\":" + Json.str(privilegedViewer ? b.getRentNote() : "")
            + ",\"hasRentReceipt\":" + Json.bool(canViewRentReceipt
                    && b.getRentReceipt() != null && !b.getRentReceipt().isEmpty())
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

    private static final String SESSION_COOKIE = "campusevent_session";
    private static final long SESSION_TTL_MS = 12L * 60 * 60 * 1000;
    private static final class SessionRecord {
        final byte[] tokenDigest;
        final String email;
        final boolean passwordSetupOnly;
        final long expiresAt;
        SessionRecord(byte[] tokenDigest, String email, boolean passwordSetupOnly, long expiresAt) {
            this.tokenDigest = tokenDigest;
            this.email = email;
            this.passwordSetupOnly = passwordSetupOnly;
            this.expiresAt = expiresAt;
        }
    }

    private static final class AuthPrincipal {
        final String email;
        final boolean admin;
        final boolean passwordSetupOnly;
        final byte[] tokenDigest;
        AuthPrincipal(String email, boolean admin, boolean passwordSetupOnly, byte[] tokenDigest) {
            this.email = email;
            this.admin = admin;
            this.passwordSetupOnly = passwordSetupOnly;
            this.tokenDigest = tokenDigest;
        }
    }

    private static final class SessionManager {
        private final SessionRecord[] sessions = new SessionRecord[DataStore.MAX];
        private final java.security.SecureRandom random = new java.security.SecureRandom();

        synchronized String create(String email, boolean passwordSetupOnly) {
            long now = System.currentTimeMillis();
            int free = -1;
            for (int i = 0; i < sessions.length; i++) {
                if (sessions[i] != null && sessions[i].expiresAt <= now) sessions[i] = null;
                if (free < 0 && sessions[i] == null) free = i;
            }
            if (free < 0) throw new IllegalStateException("The server has reached its active session limit.");
            byte[] tokenBytes = new byte[32];
            random.nextBytes(tokenBytes);
            String token = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
            sessions[free] = new SessionRecord(digestToken(token), email, passwordSetupOnly, now + SESSION_TTL_MS);
            java.util.Arrays.fill(tokenBytes, (byte) 0);
            return token;
        }

        synchronized AuthPrincipal authenticate(HttpExchange ex) {
            String token = cookieValue(ex, SESSION_COOKIE);
            if (token.isEmpty()) return null;
            byte[] digest = digestToken(token);
            long now = System.currentTimeMillis();
            for (int i = 0; i < sessions.length; i++) {
                SessionRecord record = sessions[i];
                if (record == null) continue;
                if (record.expiresAt <= now) {
                    sessions[i] = null;
                } else if (java.security.MessageDigest.isEqual(record.tokenDigest, digest)) {
                    try {
                        User user = service.findUser(record.email);
                        return new AuthPrincipal(user.getEmail(), user instanceof Admin,
                                record.passwordSetupOnly, digest);
                    } catch (NotFoundException e) {
                        sessions[i] = null;
                        return null;
                    }
                }
            }
            return null;
        }

        synchronized void revoke(AuthPrincipal principal) {
            if (principal == null) return;
            for (int i = 0; i < sessions.length; i++) {
                if (sessions[i] != null
                        && java.security.MessageDigest.isEqual(sessions[i].tokenDigest, principal.tokenDigest)) {
                    sessions[i] = null;
                }
            }
        }

        synchronized void revokeAll(String email) {
            if (email == null) return;
            for (int i = 0; i < sessions.length; i++) {
                if (sessions[i] != null && sessions[i].email.equalsIgnoreCase(email)) sessions[i] = null;
            }
        }

        private byte[] digestToken(String token) {
            try {
                return java.security.MessageDigest.getInstance("SHA-256")
                        .digest(token.getBytes(StandardCharsets.US_ASCII));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException("Session security is unavailable.", e);
            }
        }
    }

    private static final SessionManager sessions = new SessionManager();
    private static final int MAX_POSTER_FILE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_POSTER_BASE64_LENGTH = ((MAX_POSTER_FILE_BYTES + 2) / 3) * 4;
    private static final int MAX_POSTER_REQUEST_BYTES = MAX_POSTER_BASE64_LENGTH * 3 + 1024;
    private static final int MAX_RECEIPT_REQUEST_BYTES = MAX_POSTER_BASE64_LENGTH * 3 + 1024;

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
        migrateLegacyReceipts();
        System.out.println("[Backend] Loaded " + store.getVenueCount() + " venues, "
                + store.getBookingCount() + " bookings from " + dataPath);

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        // ---- API (all logic in Java) ----
        route(server, "/api/state", ex -> {
            // enforce the 24h payment re-submission deadline (frees expired seats)
            service.sweepRejectedPayments();
            AuthPrincipal principal = principal(ex);
            return service.fullStateJson(principal.email, principal.admin);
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
            return service.setPassword(field(b, "email"), field(b, "matricNo"), field(b, "password"));
        });
        route(server, "/api/reset-password", ex -> {
            String b = bodyOf(ex);
            return service.resetPassword(field(b, "email"), field(b, "matricNo"), field(b, "newPassword"));
        });
        route(server, "/api/change-password", ex -> {
            String b = bodyOf(ex);
            return service.changePassword(principal(ex).email, field(b, "oldPassword"), field(b, "newPassword"));
        });
        route(server, "/api/logout", ex -> {
            sessions.revoke(principal(ex));
            return "{\"loggedOut\":true}";
        });
        route(server, "/api/team/set", ex -> {
            String b = bodyOf(ex);
            return service.setTeamEvent((int) num(field(b, "bookingId")),
                    (int) num(field(b, "teamSize")), principal(ex).email);
        });
        route(server, "/api/team/create", ex -> {
            String b = bodyOf(ex);
            return service.createTeam((int) num(field(b, "bookingId")),
                    principal(ex).email, field(b, "name"), field(b, "course"), field(b, "teamName"));
        });
        route(server, "/api/team/join", ex -> {
            String b = bodyOf(ex);
            return service.joinTeam((int) num(field(b, "bookingId")),
                    principal(ex).email, field(b, "name"), field(b, "course"), field(b, "code"));
        });
        route(server, "/api/venues/update", ex -> {
            String b = bodyOf(ex);
            // admin edits a venue: capacity, activities, available slots, rental fee
            service.requireAdmin(principal(ex).email);
            int vid = (int) num(field(b, "id"));
            Venue v = null;
            for (int i = 0; i < store.getVenueCount(); i++)
                if (store.getVenues()[i].getId() == vid) v = store.getVenues()[i];
            if (v == null) throw new NotFoundException("Venue", String.valueOf(vid));
            int cap = (int) num(field(b, "capacity"));
            requireText("Venue name", field(b, "name"));
            requireNumber("Capacity", field(b, "capacity"));
            if (cap < 1) throw new InvalidInputException("Capacity must be at least 1.");
            String[] activities = field(b, "activities").isEmpty()
                    ? new String[0] : field(b, "activities").split("\\|");
            if (activities.length == 0) throw new InvalidInputException("Pick at least one activity type.");
            for (String activity : activities) {
                boolean valid = false;
                for (String supported : CampusEventService.ACTIVITY_TYPES) {
                    if (supported.equals(activity)) valid = true;
                }
                if (!valid) throw new InvalidInputException("Unknown activity type: " + activity);
            }
            String[] slots = field(b, "availableSlots").isEmpty()
                    ? new String[0] : field(b, "availableSlots").split("\\|");
            for (String slot : slots) {
                boolean valid = false;
                for (String supported : CampusEventService.TIME_SLOTS) {
                    if (supported.equals(slot)) valid = true;
                }
                if (!valid) throw new InvalidInputException("Unknown time slot: " + slot);
            }
            boolean rentRequired = truthy(field(b, "rentRequired"));
            double rentFee = rentRequired ? num(field(b, "rentFee")) : 0;
            if (rentRequired) {
                requireNumber("Rental fee", field(b, "rentFee"));
                if (!Double.isFinite(rentFee) || rentFee < 0.5)
                    throw new InvalidInputException("Please enter a valid rental fee (at least RM 0.50).");
            }
            // capacity must still fit every existing booking
            for (int i = 0; i < store.getBookingCount(); i++) {
                Booking bk = store.getBookings()[i];
                if (bk.getVenueId() == vid && !bk.getStatus().equals(Booking.REJECTED)
                        && cap < Math.max(bk.getHeadcount(), bk.getPaxLimit()))
                    throw new InvalidInputException("Capacity can't be lower than the " + Math.max(bk.getHeadcount(), bk.getPaxLimit())
                            + " booked for \"" + bk.getEventName() + "\".");
                if (bk.getVenueId() == vid && !bk.getStatus().equals(Booking.REJECTED)
                        && slots.length > 0) {
                    boolean slotRemains = false;
                    for (String configured : slots) if (configured.equals(bk.getSlot())) slotRemains = true;
                    if (!slotRemains) throw new InvalidInputException("The selected slots would invalidate the active booking for \""
                            + bk.getEventName() + "\".");
                }
            }
            String oldName = v.getName();
            int oldCapacity = v.getCapacity();
            String oldFacilities = v.getFacilities();
            String[] oldActivities = java.util.Arrays.copyOf(v.getActivities(), v.getActivityCount());
            String[] oldSlots = java.util.Arrays.copyOf(v.getAvailableSlots(), v.getSlotCount());
            boolean oldRentRequired = v.isRentRequired();
            double oldRentFee = v.getRentFee();
            String oldRentInfo = v.getRentInfo();
            v.setName(field(b, "name").trim());
            v.setCapacity(cap);
            v.setFacilities(field(b, "facilities"));
            v.setActivities(activities);
            v.setSlots(slots);
            v.setRent(rentRequired, rentFee, field(b, "rentInfo"));
            try {
                files.save(store);
            } catch (IOException e) {
                v.setName(oldName);
                v.setCapacity(oldCapacity);
                v.setFacilities(oldFacilities);
                v.setActivities(oldActivities);
                v.setSlots(oldSlots);
                v.setRent(oldRentRequired, oldRentFee, oldRentInfo);
                throw new IllegalStateException("Data could not be saved; the operation was not confirmed.", e);
            }
            return "{\"ok\":true}";
        });
        route(server, "/api/payment/receipt", ex -> {
            String b = bodyOf(ex, MAX_RECEIPT_REQUEST_BYTES);
            int bookingId = (int) num(field(b, "bookingId"));
            String email = principal(ex).email;
            Participation target = null;
            for (int i = 0; i < store.getParticipationCount(); i++) {
                Participation pp = store.getParticipations()[i];
                if (pp.getBookingId() == bookingId
                        && pp.getEmail().equalsIgnoreCase(email)) target = pp;
            }
            if (target == null) throw new NotParticipatingException(email, "this event");
            if (!store.findBooking(bookingId).isPaymentRequired())
                throw new InvalidInputException("This event does not require a participant payment.");
            String oldReceipt = target.getReceipt();
            String path = service.uploadImage(bookingId, field(b, "data"), "payment");
            target.setReceipt(path);
            try {
                files.save(store);
            } catch (IOException e) {
                target.setReceipt(oldReceipt);
                deleteUploadedReceipt(path);
                throw e;
            }
            return "{\"uploaded\":true}";
        });
        route(server, "/api/rent/receipt", ex -> {
            String b = bodyOf(ex, MAX_RECEIPT_REQUEST_BYTES);
            int bookingId = (int) num(field(b, "bookingId"));
            Booking booking = store.findBooking(bookingId);
            if (!booking.isRentRequired()) throw new InvalidInputException("This booking has no venue rental payment.");
            if (booking.getRequesterEmail() == null
                    || !booking.getRequesterEmail().equalsIgnoreCase(principal(ex).email))
                throw new InvalidInputException("Only the booking requester can upload this receipt.");
            String oldReceipt = booking.getRentReceipt();
            String path = service.uploadImage(bookingId, field(b, "data"), "rent");
            booking.setRentReceipt(path);
            try {
                files.save(store);
            } catch (IOException e) {
                booking.setRentReceipt(oldReceipt);
                deleteUploadedReceipt(path);
                throw e;
            }
            return "{\"uploaded\":true}";
        });
        route(server, "/api/payment/mark", ex -> {
            String b = bodyOf(ex);
            return service.paymentMark((int) num(field(b, "bookingId")),
                    principal(ex).email, field(b, "action"), field(b, "note"));
        });
        route(server, "/api/payment/confirm", ex -> {
            String b = bodyOf(ex);
            return service.paymentConfirm((int) num(field(b, "bookingId")),
                    principal(ex).email, field(b, "participantEmail"), bool(field(b, "confirm")));
        });
        route(server, "/api/rent/mark", ex -> {
            String b = bodyOf(ex);
            return service.rentMark((int) num(field(b, "bookingId")),
                    principal(ex).email, field(b, "action"), field(b, "note"));
        });
        route(server, "/api/rent/confirm", ex -> {
            String b = bodyOf(ex);
            service.requireAdmin(principal(ex).email);
            return service.rentConfirm((int) num(field(b, "bookingId")), bool(field(b, "confirm")));
        });
        route(server, "/api/upload-image", ex -> {
            String b = bodyOf(ex, MAX_RECEIPT_REQUEST_BYTES);
            int bookingId = (int) num(field(b, "bookingId"));
            String kind = field(b, "kind");
            Booking booking = store.findBooking(bookingId);
            Participation target = null;
            if ("receipt".equals(kind)) {
                if (!booking.isPaymentRequired())
                    throw new InvalidInputException("This event does not require a participant payment.");
                String email = principal(ex).email;
                for (int i = 0; i < store.getParticipationCount(); i++) {
                    Participation pp = store.getParticipations()[i];
                    if (pp.getBookingId() == bookingId
                            && pp.getEmail().equalsIgnoreCase(email)) target = pp;
                }
                if (target == null) throw new NotParticipatingException(email, "this event");
            } else if ("rent".equals(kind)) {
                if (!booking.isRentRequired())
                    throw new InvalidInputException("This booking has no venue rental payment.");
                if (booking.getRequesterEmail() == null
                        || !booking.getRequesterEmail().equalsIgnoreCase(principal(ex).email))
                    throw new InvalidInputException("Only the booking requester can upload this receipt.");
            } else if (!"poster".equals(kind) || booking.getRequesterEmail() == null
                    || !booking.getRequesterEmail().equalsIgnoreCase(principal(ex).email)) {
                throw new InvalidInputException("Only the event organizer can upload this poster.");
            }
            String path = service.uploadImage(bookingId, field(b, "data"), kind);
            // attach receipts to participants or rent to booking depending on kind
            String oldPath = "receipt".equals(kind) ? target.getReceipt()
                    : "rent".equals(kind) ? booking.getRentReceipt() : booking.getPoster();
            if ("receipt".equals(kind)) {
                target.setReceipt(path);
            } else if ("rent".equals(kind)) {
                booking.setRentReceipt(path);
            } else {
                booking.setPoster(path);
            }
            try {
                files.save(store);
            } catch (IOException e) {
                if ("receipt".equals(kind)) target.setReceipt(oldPath);
                else if ("rent".equals(kind)) booking.setRentReceipt(oldPath);
                else booking.setPoster(oldPath);
                deleteUploadedReceipt(path);
                throw e;
            }
            return "{\"uploaded\":true}";
        });
        route(server, "/api/bookings/cancel", ex -> {
            String b = bodyOf(ex);
            return service.cancelBooking((int) num(field(b, "id")), principal(ex).email);
        });
        route(server, "/api/bookings/update", ex -> {
            String b = bodyOf(ex);
            return service.updateBooking((int) num(field(b, "id")),
                    field(b, "eventName"), field(b, "activity"), (int) num(field(b, "paxLimit")),
                    field(b, "organizer"), field(b, "contact"), field(b, "reason"),
                    principal(ex).email);
        });
        route(server, "/api/chatbot", ex -> {
            String b = bodyOf(ex);
            return service.chatbot(field(b, "question"), field(b, "history"), principal(ex).email);
        });
        route(server, "/api/profile/me", ex -> {
            bodyOf(ex);
            return service.myProfile(principal(ex).email);
        });
        route(server, "/api/profile/update", ex -> {
            String b = bodyOf(ex);
            return service.updateProfile(principal(ex).email, field(b, "name"),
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
                    principal(ex).email,
                    field(b, "reason"),
                    truthy(field(b, "teamEvent")),
                    (int) num(field(b, "teamSize")),
                    truthy(field(b, "paymentRequired")),
                    num(field(b, "fee")),
                    field(b, "paymentInfo"));
        });
        route(server, "/api/bookings/decide", ex -> {
            String b = bodyOf(ex);
            service.requireAdmin(principal(ex).email);
            return service.decideBooking((int) num(field(b, "id")), bool(field(b, "approve")));
        });
        route(server, "/api/join", ex -> {
            String b = bodyOf(ex);
            return service.join((int) num(field(b, "bookingId")),
                    principal(ex).email, field(b, "name"), field(b, "course"),
                    field(b, "year"), field(b, "contact"),
                    field(b, "teamAction"), field(b, "teamCode"));
        });
        route(server, "/api/leave/request", ex -> {
            String b = bodyOf(ex);
            return service.requestLeave((int) num(field(b, "bookingId")),
                    principal(ex).email, field(b, "reason"));
        });
        route(server, "/api/leave/decide", ex -> {
            String b = bodyOf(ex);
            return service.decideLeave((int) num(field(b, "id")), bool(field(b, "approve")),
                    principal(ex).email);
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
            int bookingId = (int) num(field(b, "bookingId"));
            Booking booking = store.findBooking(bookingId);
            if (!principal(ex).admin && (booking.getRequesterEmail() == null
                    || !booking.getRequesterEmail().equalsIgnoreCase(principal(ex).email)))
                throw new InvalidInputException("Only the event organizer or an administrator can use this chat.");
            store.addChat(new ChatMessage(bookingId,
                    principal(ex).admin ? "admin" : "student",
                    field(b, "text"), System.currentTimeMillis()));
            files.save(store);
            return "{\"sent\":true}";
        });
        route(server, "/api/venues/add", ex -> {
            String b = bodyOf(ex);
            try {
                service.requireAdmin(principal(ex).email);
            } catch (CampusEventException e) {
                return "{\"error\":" + Json.str(e.getMessage()) + "}";
            }
            String actsRaw = field(b, "activities");
            String[] acts = actsRaw.isEmpty() ? new String[0] : actsRaw.split("\\|");
            requireNumber("Capacity", field(b, "capacity"));
            return service.addVenue(field(b, "name"),
                    (int) num(field(b, "capacity")),
                    field(b, "facilities"), acts,
                    field(b, "availableSlots").isEmpty() ? new String[0] : field(b, "availableSlots").split("\\|"),
                    truthy(field(b, "rentRequired")),
                    num(field(b, "rentFee")), field(b, "rentInfo"));
        });

        // ---- event poster upload: organizer attaches a picture to a booking ----
        route(server, "/api/upload-poster", ex -> {
            String body = bodyOf(ex, MAX_POSTER_REQUEST_BYTES);
            int bookingId = (int) num(field(body, "bookingId"));
            Booking booking = store.findBooking(bookingId);
            if (booking.getRequesterEmail() == null
                    || !booking.getRequesterEmail().equalsIgnoreCase(principal(ex).email))
                throw new InvalidInputException("Only the event organizer can upload this poster.");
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
            if (base64.length() > MAX_POSTER_BASE64_LENGTH)
                throw new InvalidInputException("Poster exceeds the 5 MB limit.");
            byte[] bytes;
            try {
                bytes = java.util.Base64.getDecoder().decode(base64);
            } catch (IllegalArgumentException e) {
                throw new InvalidInputException("Poster data is invalid.");
            }
            if (bytes.length == 0) throw new InvalidInputException("Poster file is empty.");
            if (bytes.length > MAX_POSTER_FILE_BYTES)
                throw new InvalidInputException("Poster exceeds the 5 MB limit.");
            if (!isValidPosterImage(mime, bytes))
                throw new InvalidInputException("Poster is corrupted or does not match its file type.");
            java.nio.file.Path dir = new File("web/uploads").toPath();
            Files.createDirectories(dir);
            String filename = "poster-" + bookingId + "-"
                    + java.util.UUID.randomUUID().toString().replace("-", "") + "." + ext;
            java.nio.file.Path target = dir.resolve(filename);
            String oldPoster = booking.getPoster();
            Files.write(target, bytes);
            booking.setPoster("uploads/" + filename);
            try {
                files.save(store);
            } catch (IOException e) {
                booking.setPoster(oldPoster);
                Files.deleteIfExists(target);
                throw e;
            }
            return "{\"poster\":" + Json.str(booking.getPoster()) + "}";
        });

        server.createContext("/api/receipts/participant",
                ex -> handlePrivateReceiptRequest(ex, "/api/receipts/participant", false));
        server.createContext("/api/receipts/rent",
                ex -> handlePrivateReceiptRequest(ex, "/api/receipts/rent", true));

        // ---- uploads served as static files ----
        server.createContext("/uploads/", new StaticHandler("web", true));

        // ---- static frontend ----
        server.createContext("/", new StaticHandler());

        server.start();
        System.out.println("[Backend] CampusEvent Java backend running at http://localhost:" + port);
        System.out.println("[Backend] Open that address in your browser. Data file: " + dataPath);
    }

    private static void migrateLegacyReceipts() {
        Booking[] changedBookings = new Booking[DataStore.MAX * 2];
        Participation[] changedParticipants = new Participation[DataStore.MAX * 2];
        String[] oldPaths = new String[DataStore.MAX * 2];
        String[] newPaths = new String[DataStore.MAX * 2];
        int changed = 0;
        try {
            for (int i = 0; i < store.getBookingCount(); i++) {
                Booking booking = store.getBookings()[i];
                String oldPath = booking.getRentReceipt();
                if (oldPath == null || !oldPath.startsWith("uploads/")) continue;
                String newPath = copyLegacyReceipt(oldPath, booking.getId(), true);
                if (newPath == null) continue;
                changedBookings[changed] = booking;
                oldPaths[changed] = oldPath;
                newPaths[changed++] = newPath;
                booking.setRentReceipt(newPath);
            }
            for (int i = 0; i < store.getParticipationCount(); i++) {
                Participation participant = store.getParticipations()[i];
                String oldPath = participant.getReceipt();
                if (oldPath == null || !oldPath.startsWith("uploads/")) continue;
                String newPath = copyLegacyReceipt(oldPath, participant.getBookingId(), false);
                if (newPath == null) continue;
                changedParticipants[changed] = participant;
                oldPaths[changed] = oldPath;
                newPaths[changed++] = newPath;
                participant.setReceipt(newPath);
            }
            if (changed == 0) return;
            files.save(store);
        } catch (Exception e) {
            for (int i = 0; i < changed; i++) {
                if (changedBookings[i] != null) changedBookings[i].setRentReceipt(oldPaths[i]);
                if (changedParticipants[i] != null) changedParticipants[i].setReceipt(oldPaths[i]);
                try { deleteUploadedReceipt(newPaths[i]); }
                catch (IOException cleanupError) {
                    System.out.println("[ReceiptMigration] Could not clean a temporary private receipt: "
                            + cleanupError.getMessage());
                }
            }
            System.out.println("[ReceiptMigration] Could not migrate legacy receipts; private access remains enforced: "
                    + e.getMessage());
            return;
        }
        for (int i = 0; i < changed; i++) {
            try { deleteUploadedReceipt(oldPaths[i]); }
            catch (IOException e) {
                System.out.println("[ReceiptMigration] Could not remove an inaccessible legacy receipt copy: "
                        + e.getMessage());
            }
        }
        System.out.println("[ReceiptMigration] Moved " + changed + " legacy receipt(s) to private storage.");
    }

    private static String copyLegacyReceipt(String oldPath, int bookingId, boolean rent) throws IOException {
        java.nio.file.Path source = resolveReceiptForBooking(oldPath, bookingId, rent);
        if (source == null) return null;
        String type = rent ? "rent" : "payment";
        String extension = source.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png")
                ? "png" : "jpg";
        String fileName = type + "-" + bookingId + "-"
                + java.util.UUID.randomUUID().toString().replace("-", "") + "." + extension;
        java.nio.file.Path directory = files.getPrivateReceiptDirectory();
        Files.createDirectories(directory);
        Files.copy(source, directory.resolve(fileName), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return "private-receipts/" + fileName;
    }

    /** Registers a POST API route: reads the body, runs the Java logic, sends JSON (or a JSON error). */
    static void route(HttpServer server, String path, ApiCall call) {
        String method = "/api/state".equals(path) ? "GET" : "POST";
        server.createContext(path, ex -> handleApiRequest(ex, path, method, call));
    }

    static String bodyOf(HttpExchange ex) throws IOException, ApiSecurityException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        verifyBodyIdentity(ex, body);
        return body;
    }

    static String bodyOf(HttpExchange ex, int maxBytes) throws IOException, InvalidInputException, ApiSecurityException {
        byte[] body = ex.getRequestBody().readNBytes(maxBytes + 1);
        if (body.length > maxBytes) {
            throw new InvalidInputException("Poster upload request exceeds the supported 5 MB file limit.");
        }
        String text = new String(body, StandardCharsets.UTF_8);
        verifyBodyIdentity(ex, text);
        return text;
    }

    private static final class ApiSecurityException extends Exception {
        final int status;
        ApiSecurityException(int status, String message) { super(message); this.status = status; }
    }

    private static AuthPrincipal principal(HttpExchange ex) {
        AuthPrincipal result = (AuthPrincipal) ex.getAttribute("campusevent.principal");
        if (result == null) throw new IllegalStateException("Authenticated session is required.");
        return result;
    }

    private static String cookieValue(HttpExchange ex, String name) {
        String cookieHeader = ex.getRequestHeaders().getFirst("Cookie");
        if (cookieHeader == null) return "";
        for (String cookie : cookieHeader.split(";")) {
            int equals = cookie.indexOf('=');
            if (equals > 0 && name.equals(cookie.substring(0, equals).trim()))
                return cookie.substring(equals + 1).trim();
        }
        return "";
    }

    private static void verifyBodyIdentity(HttpExchange ex, String body) throws ApiSecurityException {
        AuthPrincipal current = (AuthPrincipal) ex.getAttribute("campusevent.principal");
        if (current == null) return;
        for (String key : new String[] {"email", "requesterEmail", "organizerEmail", "adminEmail"}) {
            String supplied = field(body, key);
            if (!supplied.isEmpty() && !supplied.equalsIgnoreCase(current.email))
                throw new ApiSecurityException(403, "The request identity does not match the authenticated account.");
        }
    }

    private static boolean isPublicAuthRoute(String path) {
        return "/api/login".equals(path) || "/api/signup".equals(path)
                || "/api/reset-password".equals(path);
    }

    private static boolean isAdminRoute(String path) {
        return "/api/venues/update".equals(path) || "/api/venues/add".equals(path)
                || "/api/rent/confirm".equals(path) || "/api/bookings/decide".equals(path);
    }

    private static boolean isStudentRoute(String path) {
        return "/api/team/set".equals(path) || "/api/team/create".equals(path)
                || "/api/team/join".equals(path) || "/api/payment/receipt".equals(path)
                || "/api/payment/mark".equals(path) || "/api/rent/receipt".equals(path)
                || "/api/rent/mark".equals(path) || "/api/upload-image".equals(path)
                || "/api/upload-poster".equals(path) || "/api/bookings/cancel".equals(path)
                || "/api/bookings/update".equals(path) || "/api/bookings/create".equals(path)
                || "/api/join".equals(path) || "/api/leave/request".equals(path);
    }

    private static void requireSameOrigin(HttpExchange ex) throws ApiSecurityException {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        String host = ex.getRequestHeaders().getFirst("Host");
        if (origin == null || host == null)
            throw new ApiSecurityException(403, "A same-origin request is required.");
        try {
            java.net.URI uri = new java.net.URI(origin);
            String scheme = uri.getScheme();
            if (uri.getRawAuthority() == null || !uri.getRawAuthority().equalsIgnoreCase(host)
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)))
                throw new ApiSecurityException(403, "A same-origin request is required.");
            String fetchSite = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");
            if ("cross-site".equalsIgnoreCase(fetchSite))
                throw new ApiSecurityException(403, "Cross-site requests are not allowed.");
        } catch (java.net.URISyntaxException e) {
            throw new ApiSecurityException(403, "A same-origin request is required.");
        }
    }

    private static void setSessionCookie(HttpExchange ex, String token) {
        String cookie = SESSION_COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Strict; Max-Age="
                + (SESSION_TTL_MS / 1000);
        if (isSecureRequest(ex)) cookie += "; Secure";
        ex.getResponseHeaders().add("Set-Cookie", cookie);
    }

    private static void clearSessionCookie(HttpExchange ex) {
        String cookie = SESSION_COOKIE + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0";
        if (isSecureRequest(ex)) cookie += "; Secure";
        ex.getResponseHeaders().add("Set-Cookie", cookie);
    }

    private static boolean isSecureRequest(HttpExchange ex) {
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin != null && origin.regionMatches(true, 0, "https://", 0, 8)) return true;
        String forwardedProto = ex.getRequestHeaders().getFirst("X-Forwarded-Proto");
        return forwardedProto != null && "https".equalsIgnoreCase(forwardedProto.split(",")[0].trim());
    }

    private static void handleApiRequest(HttpExchange ex, String path, String method, ApiCall call) throws IOException {
        if (!method.equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, "{\"error\":\"Method not allowed.\"}", 405);
            return;
        }
        AuthPrincipal current = sessions.authenticate(ex);
        boolean publicRoute = isPublicAuthRoute(path);
        if (!publicRoute && current == null) {
            if (!cookieValue(ex, SESSION_COOKIE).isEmpty()) clearSessionCookie(ex);
            sendJson(ex, "{\"error\":\"Please log in to continue.\"}", 401);
            return;
        }
        if (current != null) ex.setAttribute("campusevent.principal", current);
        if (current != null && current.passwordSetupOnly
                && !"/api/set-password".equals(path) && !"/api/logout".equals(path)) {
            sendJson(ex, "{\"error\":\"Set your password before using the application.\"}", 403);
            return;
        }
        if ("/api/set-password".equals(path) && (current == null || !current.passwordSetupOnly)) {
            sendJson(ex, "{\"error\":\"A verified first-time password setup session is required.\"}", 403);
            return;
        }
        if (current != null && isAdminRoute(path) && !current.admin) {
            sendJson(ex, "{\"error\":\"Administrator access is required.\"}", 403);
            return;
        }
        if (current != null && isStudentRoute(path) && current.admin) {
            sendJson(ex, "{\"error\":\"This operation is available to student accounts only.\"}", 403);
            return;
        }
        if (current != null && "/api/payment/confirm".equals(path) && current.admin) {
            sendJson(ex, "{\"error\":\"Only the event organizer can confirm participant payments.\"}", 403);
            return;
        }
        if ("POST".equalsIgnoreCase(method)) {
            try {
                requireSameOrigin(ex);
            } catch (ApiSecurityException e) {
                sendJson(ex, "{\"error\":" + Json.str(e.getMessage()) + "}", e.status);
                return;
            }
        }

        String response;
        try {
            response = call.run(ex);
        } catch (ApiSecurityException e) {
            sendJson(ex, "{\"error\":" + Json.str(e.getMessage()) + "}", e.status);
            return;
        } catch (CampusEventException e) {
            sendJson(ex, "{\"error\":" + Json.str(e.getMessage()) + "}", 400);
            return;
        } catch (Exception e) {
            sendJson(ex, "{\"error\":" + Json.str("Server error: " + e.getMessage()) + "}", 500);
            return;
        }

        if ("/api/login".equals(path) || "/api/signup".equals(path)) {
            if (current != null) sessions.revoke(current);
            boolean setupOnly = "/api/login".equals(path) && response.contains("\"needsPassword\":true");
            String email = responseField(response, "email");
            setSessionCookie(ex, sessions.create(email, setupOnly));
        } else if ("/api/set-password".equals(path)) {
            sessions.revoke(current);
            setSessionCookie(ex, sessions.create(current.email, false));
        } else if ("/api/change-password".equals(path)) {
            sessions.revokeAll(current.email);
            setSessionCookie(ex, sessions.create(current.email, false));
        } else if ("/api/reset-password".equals(path)) {
            String email = responseField(response, "email");
            sessions.revokeAll(email);
            if (current != null && current.email.equalsIgnoreCase(email)) clearSessionCookie(ex);
        } else if ("/api/logout".equals(path)) {
            clearSessionCookie(ex);
        }
        sendJson(ex, response);
    }

    private static String responseField(String json, String key) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("\"" + java.util.regex.Pattern.quote(key) + "\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"")
                .matcher(json);
        if (!matcher.find()) return "";
        return matcher.group(1).replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static void deleteUploadedReceipt(String storedPath) throws IOException {
        java.nio.file.Path target = resolveStoredImage(storedPath);
        if (target != null) Files.deleteIfExists(target);
    }

    private static java.nio.file.Path resolveStoredImage(String storedPath) throws IOException {
        if (storedPath == null) return null;
        String fileName;
        java.nio.file.Path root;
        if (storedPath.startsWith("private-receipts/")) {
            fileName = storedPath.substring("private-receipts/".length());
            if (!fileName.matches("(?:payment|rent)-[0-9]+-[a-f0-9]{32}\\.(?:png|jpg)")) return null;
            root = files.getPrivateReceiptDirectory();
        } else if (storedPath.startsWith("uploads/")) {
            fileName = storedPath.substring("uploads/".length());
            boolean poster = fileName.matches("poster-[0-9]+-(?:[a-f0-9]{32}|[0-9]+)\\.(?:png|jpg|gif|webp|bmp|avif)");
            boolean legacyReceipt = fileName.matches("(?:payment|rent|receipt)-[0-9]+-[0-9]+\\.(?:png|jpg)");
            if (!poster && !legacyReceipt) return null;
            root = new File("web/uploads").toPath();
        } else {
            return null;
        }
        java.nio.file.Path normalizedRoot = root.toAbsolutePath().normalize();
        java.nio.file.Path normalizedFile = normalizedRoot.resolve(fileName).normalize();
        if (!normalizedFile.startsWith(normalizedRoot) || !Files.isRegularFile(normalizedFile)) return null;
        java.nio.file.Path realRoot = normalizedRoot.toRealPath();
        java.nio.file.Path realFile = normalizedFile.toRealPath();
        return realFile.startsWith(realRoot) ? realFile : null;
    }

    private static java.nio.file.Path resolveReceiptForBooking(String storedPath, int bookingId, boolean rent)
            throws IOException {
        if (storedPath == null) return null;
        String type = rent ? "rent" : "payment";
        String fileName;
        if (storedPath.startsWith("private-receipts/")) {
            fileName = storedPath.substring("private-receipts/".length());
            if (!fileName.matches(type + "-" + bookingId + "-[a-f0-9]{32}\\.(?:png|jpg)")) return null;
        } else if (storedPath.startsWith("uploads/")) {
            fileName = storedPath.substring("uploads/".length());
            String legacyType = rent ? "rent" : "(?:payment|receipt)";
            if (!fileName.matches(legacyType + "-" + bookingId + "-[0-9]+\\.(?:png|jpg)")) return null;
        } else {
            return null;
        }
        return resolveStoredImage(storedPath);
    }

    private static void handlePrivateReceiptRequest(HttpExchange ex, String expectedPath, boolean rent) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())
                || !expectedPath.equals(ex.getRequestURI().getPath())) {
            sendJson(ex, "{\"error\":\"Not found.\"}", 404);
            return;
        }
        AuthPrincipal current = sessions.authenticate(ex);
        if (current == null) {
            sendJson(ex, "{\"error\":\"Please log in to view this receipt.\"}", 401);
            return;
        }
        if (current.passwordSetupOnly) {
            sendJson(ex, "{\"error\":\"Set your password before viewing receipts.\"}", 403);
            return;
        }
        ex.setAttribute("campusevent.principal", current);
        try {
            int bookingId = (int) num(queryParam(ex.getRequestURI().getQuery(), "bookingId"));
            Booking booking = store.findBooking(bookingId);
            String storedPath;
            if (rent) {
                if (current.admin && !"submitted".equals(booking.getRentStatus()))
                    throw new ApiSecurityException(403, "Administrators may access rental receipts only while reviewing a submitted payment.");
                if (!current.admin && (booking.getRequesterEmail() == null
                        || !booking.getRequesterEmail().equalsIgnoreCase(current.email)))
                    throw new ApiSecurityException(403, "Only the event organizer or an administrator can view this rental receipt.");
                storedPath = booking.getRentReceipt();
            } else {
                String participantEmail = queryParam(ex.getRequestURI().getQuery(), "participantEmail");
                if (participantEmail.isEmpty()) participantEmail = current.email;
                Participation participant = null;
                for (int i = 0; i < store.getParticipationCount(); i++) {
                    Participation candidate = store.getParticipations()[i];
                    if (candidate.getBookingId() == bookingId
                            && candidate.getEmail().equalsIgnoreCase(participantEmail)) {
                        participant = candidate;
                        break;
                    }
                }
                if (participant == null) throw new NotFoundException("Participant receipt", String.valueOf(bookingId));
                boolean ownReceipt = participant.getEmail().equalsIgnoreCase(current.email);
                boolean organizer = booking.getRequesterEmail() != null
                        && booking.getRequesterEmail().equalsIgnoreCase(current.email);
                if (current.admin && !"submitted".equals(participant.getPaymentStatus()))
                    throw new ApiSecurityException(403, "Administrators may access participant receipts only while reviewing a submitted payment.");
                if (!current.admin && !ownReceipt && !organizer)
                    throw new ApiSecurityException(403, "Only the participant, their event organizer, or an administrator can view this receipt.");
                storedPath = participant.getReceipt();
            }
            java.nio.file.Path image = resolveReceiptForBooking(storedPath, bookingId, rent);
            if (image == null || Files.size(image) > MAX_POSTER_FILE_BYTES) {
                sendJson(ex, "{\"error\":\"Receipt image not found.\"}", 404);
                return;
            }
            String name = image.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            byte[] content = Files.readAllBytes(image);
            ex.getResponseHeaders().set("Content-Type", name.endsWith(".png") ? "image/png" : "image/jpeg");
            ex.getResponseHeaders().set("Cache-Control", "private, no-store");
            ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            ex.getResponseHeaders().set("Content-Disposition", "inline");
            ex.sendResponseHeaders(200, content.length);
            try (OutputStream output = ex.getResponseBody()) { output.write(content); }
        } catch (ApiSecurityException e) {
            sendJson(ex, "{\"error\":" + Json.str(e.getMessage()) + "}", e.status);
        } catch (NotFoundException e) {
            sendJson(ex, "{\"error\":\"Receipt image not found.\"}", 404);
        } catch (Exception e) {
            sendJson(ex, "{\"error\":" + Json.str("Receipt could not be served: " + e.getMessage()) + "}", 500);
        }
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
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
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
        private final boolean postersOnly;
        StaticHandler() { this.baseDir = new File("web"); this.postersOnly = false; }
        StaticHandler(String base, boolean postersOnly) {
            this.baseDir = new File(base);
            this.postersOnly = postersOnly;
        }
        /** Routes each request: static files under /, JSON endpoints under /api/. */
    public void handle(HttpExchange ex) throws IOException {
            String path = ex.getRequestURI().getPath();
            if (path.equals("/") || path.isEmpty()) path = "/index.html";
            while (path.startsWith("/")) path = path.substring(1);
            String lowerPath = path.toLowerCase(java.util.Locale.ROOT);
            if (lowerPath.equals("private-receipts") || lowerPath.startsWith("private-receipts/")
                    || lowerPath.contains("/private-receipts/")) {
                byte[] msg = "Not found".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(404, msg.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(msg); }
                return;
            }
            if (postersOnly && (!path.startsWith("uploads/")
                    || !new File(path).getName().startsWith("poster-"))) {
                byte[] msg = "Not found".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(404, msg.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(msg); }
                return;
            }
            java.nio.file.Path root = baseDir.toPath().toRealPath();
            java.nio.file.Path resolved = root.resolve(path).normalize();
            if (!resolved.startsWith(root) || !Files.exists(resolved)) {
                byte[] msg = "Not found".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(404, msg.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(msg); }
                return;
            }
            java.nio.file.Path actual = resolved.toRealPath();
            if (!actual.startsWith(root) || Files.isDirectory(actual)) {
                byte[] msg = "Not found".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(404, msg.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(msg); }
                return;
            }
            File f = actual.toFile();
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
