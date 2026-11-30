package campusevent;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The Java backend entry point.
 * Serves the HTML/JS frontend (any frontend is allowed by FOP rules)
 * and a small JSON API. ALL processing happens in the Java classes above —
 * the frontend is only a screen layer.
 */
public class Server {

    static DataStore store = new DataStore();
    static FileManager files;
    static CampusEventService service;
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        String dataPath = args.length > 1 ? args[1] : "data/campusevent.txt";

        files = new FileManager(dataPath);
        java.io.File dataFile = new java.io.File(dataPath);
        if (dataFile.exists()) {
            files.load(store);              // reload saved state (FOP file I/O rule)
        } else {
            files.createSeedIfMissing(store); // first run: seed and save to the txt file
        }
        service = new CampusEventService(store, files);
        System.out.println("[Backend] Loaded " + store.getVenueCount() + " venues, "
                + store.getBookingCount() + " bookings from " + dataPath);

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        // ---- API (all logic in Java) ----
        route(server, "/api/state", ex -> {
            // viewer identity decides which private chats are visible (requester or staff)
            String q = ex.getRequestURI().getQuery();
            String email = queryParam(q, "email");
            String role = queryParam(q, "role");
            boolean isStaff = "ADMIN".equalsIgnoreCase(role);
            return service.fullStateJson(email, isStaff);
        });
        route(server, "/api/login", ex -> {
            String b = bodyOf(ex);
            return service.login(field(b, "email"));
        });
        route(server, "/api/signup", ex -> {
            String b = bodyOf(ex);
            return service.signup(field(b, "email"), field(b, "name"), field(b, "course"),
                    field(b, "matricNo"), field(b, "contact"));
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
                    field(b, "reason"));
        });
        route(server, "/api/bookings/decide", ex -> {
            String b = bodyOf(ex);
            return service.decideBooking((int) num(field(b, "id")), bool(field(b, "approve")));
        });
        route(server, "/api/join", ex -> {
            String b = bodyOf(ex);
            return service.join((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "name"), field(b, "course"));
        });
        route(server, "/api/leave/request", ex -> {
            String b = bodyOf(ex);
            return service.requestLeave((int) num(field(b, "bookingId")),
                    field(b, "email"), field(b, "reason"));
        });
        route(server, "/api/leave/decide", ex -> {
            String b = bodyOf(ex);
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
            String actsRaw = field(b, "activities");
            String[] acts = actsRaw.isEmpty() ? new String[0] : actsRaw.split("\\|");
            return service.addVenue(field(b, "name"),
                    (int) num(field(b, "capacity")),
                    field(b, "facilities"), acts);
        });

        // ---- event poster upload: organizer attaches a picture to a booking ----
        server.createContext("/api/upload-poster", ex -> {
            try {
                String body = bodyOf(ex);
                // body format: bookingId=1&data=data:image/png;base64,....
                int bookingId = (int) num(field(body, "bookingId"));
                String data = field(body, "data");
                if (!data.startsWith("data:image/")) throw new InvalidInputException("Please upload an image file.");
                String base64 = data.substring(data.indexOf(",") + 1);
                // size limit ~2 MB
                if (base64.length() > 2_800_000) throw new InvalidInputException("Image too large (max ~2 MB).");
                byte[] bytes = java.util.Base64.getDecoder().decode(base64);
                String ext = data.startsWith("data:image/png") ? "png"
                           : data.startsWith("data:image/gif") ? "gif" : "jpg";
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

    static String urlDecode(String s) {
        try { return java.net.URLDecoder.decode(s, StandardCharsets.UTF_8); }
        catch (Exception e) { return s; }
    }

    /** Serves index.html, sw.js, manifest.json, icon and uploaded posters with no-cache. */
    static class StaticHandler implements HttpHandler {
        private final File baseDir;
        StaticHandler() { this.baseDir = new File("web"); }
        StaticHandler(String base) { this.baseDir = new File(base); }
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
                        : name.endsWith(".js")   ? "application/javascript; charset=utf-8"
                        : name.endsWith(".json") ? "application/json; charset=utf-8"
                        : name.endsWith(".svg")  ? "image/svg+xml"
                        : name.endsWith(".png")  ? "image/png"
                        : name.endsWith(".jpg") || name.endsWith(".jpeg") ? "image/jpeg"
                        : name.endsWith(".gif")  ? "image/gif"
                        : "application/octet-stream";
            byte[] out = Files.readAllBytes(f.toPath());
            ex.getResponseHeaders().set("Content-Type", type);
            ex.getResponseHeaders().set("Cache-Control", "no-store"); // always fresh frontend
            ex.sendResponseHeaders(200, out.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(out); }
        }
    }
}
