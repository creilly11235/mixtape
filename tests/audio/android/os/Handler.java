package android.os;

import java.util.ArrayDeque;
import java.util.TreeMap;
import java.util.function.LongConsumer;

public class Handler {
  private final TreeMap<Long, ArrayDeque<Runnable>> pending = new TreeMap<>();
  private long now;

  public Handler() {}
  public static Handler main;
  public Handler(Looper looper) { main = this; }
  public boolean post(Runnable r) { return postDelayed(r, 0); }

  public boolean postDelayed(Runnable r, long delay) {
    pending.computeIfAbsent(now + delay, key -> new ArrayDeque<>()).add(r);
    return true;
  }

  public void removeCallbacks(Runnable r) {
    for (ArrayDeque<Runnable> callbacks : pending.values())
      callbacks.removeIf(callback -> callback == r);
    pending.values().removeIf(ArrayDeque::isEmpty);
  }

  // Advance media to each deadline before dispatching callbacks at that time.
  public void advance(long until, LongConsumer advanceMedia) {
    while (!pending.isEmpty() && pending.firstKey() <= until) {
      now = pending.firstKey();
      advanceMedia.accept(now);
      ArrayDeque<Runnable> due = pending.get(now);
      Runnable callback = due.remove();
      if (due.isEmpty()) pending.remove(now);
      callback.run();
    }
    now = until;
    advanceMedia.accept(now);
  }
}
