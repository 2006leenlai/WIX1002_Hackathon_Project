package campusevent;

/** A UM student who logs in with a @siswa.um.edu.my email. */
public class Student extends User {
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
        return super.toFileString() + "," + course + "," + organizerStatus;
    }
}
