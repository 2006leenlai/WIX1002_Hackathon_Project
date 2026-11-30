package campusevent;

/**
 * Abstract parent of every user of the system.
 * Demonstrates inheritance: Student and Admin both are Users
 * and override describeRole() (polymorphism).
 */
public abstract class User {
    protected String email;
    protected String name;

    public User(String email, String name) {
        this.email = email;
        this.name = name;
    }

    public String getEmail() { return email; }
    public String getName()  { return name; }

    /** Each subclass describes itself differently (polymorphism). */
    public abstract String describeRole();

    /** File format: TYPE,email,name */
    public String toFileString() {
        return typeCode() + "," + email + "," + name;
    }

    /** File type code, e.g. "STUDENT" or "ADMIN". */
    public abstract String typeCode();
}
