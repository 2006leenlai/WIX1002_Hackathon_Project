package campusevent;

/** Thrown when someone tries to join a team that is already full. */
public class TeamFullException extends CampusEventException {
    public TeamFullException(String teamName, int maxSize) {
        super("Team \"" + teamName + "\" is full (" + maxSize + "/" + maxSize + "). Join another team or create one!");
    }
}
