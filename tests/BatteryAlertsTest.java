import java.util.Properties;
import org.rockbox.kids.BatteryAlerts;

public final class BatteryAlertsTest {
  private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
  public static void main(String[] args) {
    Properties stored = new Properties();
    BatteryAlerts alert = new BatteryAlerts(stored);
    check(alert.pending() == 0);
    alert.update(21, false); check(alert.pending() == 0);
    alert.update(20, false); check(alert.pending() == 20);
    alert.update(9, false); check(alert.pending() == 10);
    check(alert.commit(10)); alert.save(stored);
    alert = new BatteryAlerts(stored); alert.update(9, false); check(alert.pending() == 0);
    alert.update(5, false); check(alert.pending() == 5);
    check(!alert.commit(5)); check(alert.pending() == 5);
    alert.update(30, false); alert.update(9, false); check(alert.pending() == 0);
    check(alert.update(15, true)); check(alert.pending() == 0);
    alert.update(9, false); check(alert.pending() == 10);
    alert.commit(10);
    check(alert.update(21, true)); check(alert.pending() == 0);
    alert.update(20, false); check(alert.pending() == 20);
    alert.update(5, true); check(alert.pending() == 0);
    System.out.println("Battery alert tests passed");
  }
}
