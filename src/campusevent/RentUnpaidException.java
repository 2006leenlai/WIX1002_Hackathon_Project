package campusevent;

/** Thrown when a booking at a rent-charging venue is approved before the rent is paid. */
public class RentUnpaidException extends CampusEventException {
    public RentUnpaidException(String eventName, double fee) {
        super("RentUnpaidException: the venue fee (RM " + fee + ") for \"" + eventName
            + "\" has not been paid yet. Wait for the renter's payment before approving.");
    }
}
