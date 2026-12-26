package android.os;

import java.util.concurrent.CompletableFuture;

public class Handler {
  private static volatile CompletableFuture<Runnable> held;

  public Handler() {}
  public Handler(Looper l) {}

  // The simulator owns one updater. Capture its next main-thread handoff.
  public static CompletableFuture<Runnable> deferNext() {
    return held = new CompletableFuture<>();
  }

  public boolean post(Runnable r) {
    CompletableFuture<Runnable> pending = held;
    if (pending == null) r.run();
    else {
      held = null;
      pending.complete(r);
    }
    return true;
  }

  public boolean postDelayed(Runnable r, long delay) { return true; }
}
