package app.mixtape.y1;

/** A Settings visit owns its scan. Only explicit selection prepares an install. */
public final class SettingsUpdates {
  public interface Callback {
    void candidateFound();
    void status(String message, boolean available);
  }
  public interface Failure { void show(String message); }
  public interface Scanner {
    void check(String owner, Callback callback);
    void start(String owner, Callback callback);
    void cancel();
  }

  private final Player player;
  private final Scanner scanner;
  private final Runnable redraw;
  private enum Phase { SCAN, PREPARE }
  private Request active;

  public SettingsUpdates(Player player, Scanner scanner, Runnable redraw) {
    this.player = player;
    this.scanner = scanner;
    this.redraw = redraw;
  }

  private final class Request implements Callback {
    final Phase phase;
    final Failure onFailure;

    Request(Phase phase, Failure onFailure) {
      this.phase = phase;
      this.onFailure = onFailure;
    }

    public void candidateFound() {
      if (this != active || phase != Phase.SCAN || player.screen != Player.SETTINGS) return;
      player.updateStatus = "Checking update…";
      redraw.run();
    }

    public void status(String message, boolean available) {
      if (this != active || player.screen != Player.SETTINGS) return;
      // Keep a successful launch guarded until Android pauses this activity.
      if (phase == Phase.SCAN || !available) active = null;
      player.updateStatus = "";
      player.setUpdateAvailable(available);
      redraw.run();
      if (!available && onFailure != null) onFailure.show(message);
    }
  }

  public void check(String owner) {
    if (player.screen != Player.SETTINGS) return;
    active = new Request(Phase.SCAN, null);
    player.updateStatus = "";
    player.setUpdateAvailable(false);
    redraw.run();
    scanner.check(owner, active);
  }

  public void center(String owner, Failure onFailure) {
    player.center();
    if (player.screen != Player.SETTINGS) {
      cancel();
    } else if (player.consumeUpdateRequest() && active == null) {
      active = new Request(Phase.PREPARE, onFailure);
      player.updateStatus = "Preparing update…";
      redraw.run();
      scanner.start(owner, active);
    }
  }

  public void cancel() {
    active = null;
    scanner.cancel();
    if (!player.updateStatus.isEmpty()) {
      player.updateStatus = "";
      redraw.run();
    }
  }

  public void wheel(int delta) {
    // Browsing may continue through a scan. Moving off a verified update cancels the launch.
    if (active != null && active.phase == Phase.PREPARE) cancel();
    player.wheel(delta);
  }

  public void menu() {
    if (active != null && active.phase == Phase.PREPARE) cancel();
    player.menu();
    if (player.screen != Player.SETTINGS) cancel();
  }
}
