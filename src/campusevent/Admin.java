package campusevent;

/** The admin who approves or rejects booking requests and leave requests. */
public class Admin extends User {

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
