package campusevent;

/**
 * Abstract parent of every user of the system.
 * Demonstrates inheritance: Student and Admin both are Users
 * and override describeRole() (polymorphism).
 */
public abstract class User {
    protected String email;
    protected String name;
    protected String matricNo;    // matric number (all users fill this)
    protected String contact;     // contact number (all users fill this)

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

    /** Each subclass describes itself differently (polymorphism). */
    public abstract String describeRole();

    /** File format: TYPE,email,name,matricNo,contact */
    public String toFileString() {
        return typeCode() + "," + email + "," + name + "," + matricNo + "," + contact;
    }

    /** File type code, e.g. "STUDENT" or "ADMIN". */
    public abstract String typeCode();
}
