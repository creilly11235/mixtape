package app.mixtape.y1;

import java.util.concurrent.*;

/** Hold the worker's result at the platform boundary until virtual time reaches the deadline. */
final class Updates implements SettingsUpdates.Scanner {
  static final String API = "v9";
  private SettingsUpdates controller;
  private SettingsUpdates.Callback request;

  void check(Player player, String owner) {
    controller = new SettingsUpdates(player, this, () -> {});
    controller.check(owner);
  }
  public void check(String owner, SettingsUpdates.Callback callback) {
    request = callback;
    // The synthetic USB marker is always present. Its metadata can still be rejected.
    callback.candidateFound();
  }
  void wheel(int steps) { controller.wheel(steps); }
  void menu() { controller.menu(); }
  void select(Player player, String owner) {
    controller.center(owner, ignored -> {});
  }
  public void start(String owner, SettingsUpdates.Callback callback) { request = callback; }
  public void cancel() { request = null; }
  void clear() {
    if (controller != null) controller.cancel();
  }
  String status(Player player) { return player.updateStatus; }

  boolean execute(UpdateInstaller updater, String owner, boolean launch, Player player) throws Exception {
    record Result(String text, boolean ok) {}
    CompletableFuture<Result> done = new CompletableFuture<>();
    SettingsUpdates.Callback callback = new SettingsUpdates.Callback() {
      public void candidateFound() { /* Already delivered when the visit began. */ }
      public void status(String text, boolean ok) { done.complete(new Result(text, ok)); }
    };
    if (launch) updater.start(owner, callback);
    else updater.check(owner, callback);
    Result result = done.get(5, TimeUnit.SECONDS);
    if (request == null) player.setUpdateAvailable(result.ok()); // legacy replay
    else {
      request.status(result.text(), result.ok());
      request = null;
      if (launch && result.ok()) controller.cancel();
    }
    return result.ok();
  }
}
