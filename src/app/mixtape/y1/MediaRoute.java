package app.mixtape.y1;

/** API 17 STREAM_MUSIC routes. All events and queries run on the player thread. */
final class MediaRoute {
  enum Output { NONE, WIRED, BLUETOOTH }
  private static final int JACK = 0x4 | 0x8;
  private static final int A2DP = 0x80 | 0x100 | 0x200;
  private int blocked, noisy, lastPrivate;
  private boolean confirmedUnplug, wiredPresent;
  private long noisyAt;
  private static final int NOISY_DELAY_MS = 2000;

  // Only a real unplug after a known insertion requires a safety pause.
  boolean noteWired(boolean connected) {
    boolean lost = wiredPresent && !connected;
    wiredPresent = connected;
    confirmedUnplug = false;
    // An insertion can arrive without the preceding unplug. Still require
    // both the live jack state and an exclusively private music route.
    if (connected) {
      blocked &= ~JACK;
      noisy &= ~JACK;
    } else blocked |= JACK;
    return lost;
  }

  void noteBluetooth(boolean connected) {
    if (!connected) blocked |= A2DP;
    else if ((blocked & A2DP) != 0) {
      blocked &= ~A2DP;
      noisy &= ~A2DP;
    }
  }

  void noteNoisyAt(long now) {
    wiredPresent = false;
    noisy = lastPrivate == 0 ? JACK | A2DP : lastPrivate;
    noisyAt = now;
  }

  long nextWiredCheck(long now) {
    long deadline = noisyAt + NOISY_DELAY_MS;
    return (noisy & JACK) != 0 && deadline > now ? deadline : Long.MAX_VALUE;
  }

  boolean needsWiredCheck(long now) {
    return (blocked & JACK) != 0 || ((noisy & JACK) != 0 && now - noisyAt >= NOISY_DELAY_MS);
  }

  // A late noisy event may follow a valid insertion. Never clear a real
  // disconnect on a timer or on the strength of a cached mask alone.
  void reconcileWired(long now, boolean plugged, boolean wired, int mask) {
    if (!needsWiredCheck(now)) return;
    if (!plugged) {
      confirmedUnplug = (blocked & JACK) != 0;
      return;
    }
    if (!wired || !only(mask, JACK)) return;
    if ((noisy & JACK) != 0 && now - noisyAt < NOISY_DELAY_MS) return;
    // A stale "plugged" reply after a disconnect is insufficient. Require
    // the sticky state to have actually changed from unplugged to plugged.
    if ((blocked & JACK) != 0 && !confirmedUnplug) return;
    noteWired(true);
  }

  boolean clearNoisyBluetooth(long now, boolean profileConnected, boolean a2dp, int mask) {
    if (now - noisyAt < NOISY_DELAY_MS || now < noisyAt || (blocked & A2DP) != 0
        || !profileConnected || !a2dp || !only(mask, A2DP)) return false;
    noisy &= ~A2DP;
    return true;
  }

  private static boolean only(int mask, int group) {
    return (mask & group) != 0 && (mask & ~group) == 0;
  }

  Output observe(boolean wired, boolean bluetooth, int mask) {
    if ((mask & JACK) == 0) { blocked &= ~JACK; noisy &= ~JACK; }
    if ((mask & A2DP) == 0) { blocked &= ~A2DP; noisy &= ~A2DP; }
    Output route = current(wired, bluetooth, mask);
    if (route == Output.WIRED) {
      // A live route can be the only evidence of an insertion. Remember it
      // even if Bluetooth takes over before the next unplug broadcast.
      wiredPresent = true;
      lastPrivate = JACK;
    } else if (route == Output.BLUETOOTH) lastPrivate = A2DP;
    return route;
  }

  // A mixer read must not consume disconnect state or count as a new insertion.
  Output current(boolean wired, boolean bluetooth, int mask) {
    if (wired && only(mask, JACK) && ((blocked | noisy) & JACK) == 0) return Output.WIRED;
    if (bluetooth && only(mask, A2DP) && ((blocked | noisy) & A2DP) == 0) return Output.BLUETOOTH;
    return Output.NONE;
  }
}
