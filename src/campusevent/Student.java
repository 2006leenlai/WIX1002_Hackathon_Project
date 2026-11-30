package campusevent;

/** A UM student who logs in with a @siswa.um.edu.my email. */
public class Student extends User {
    private String course;

    public Student(String email, String name, String course) {
        super(email, name);
        this.course = course;
    }

    public String getCourse() { return course; }
    public void setCourse(String course) { this.course = course; }

    @Override
    public String describeRole() {
        return "Student " + name + " (" + course + ") — can join events and book venues as organizer.";
    }

    @Override
    public String typeCode() { return "STUDENT"; }

    /** File format: STUDENT,email,name,course */
    @Override
    public String toFileString() {
        return super.toFileString() + "," + course;
    }
}
