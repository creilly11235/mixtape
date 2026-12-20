package org.rockbox.kids;

import java.util.Properties;

/** Persisted discharge thresholds; alerts are consumed only when audio starts. */
public final class BatteryAlerts {
  private boolean warned20, warned10;
  private boolean charging = true;
  private int level = -1;

  public BatteryAlerts(Properties state) {
    warned20 = Boolean.parseBoolean(state.getProperty("battery.warned20", "false"));
    warned10 = Boolean.parseBoolean(state.getProperty("battery.warned10", "false"));
  }

  /** Return true if persisted threshold state changed. */
  public boolean update(int percent, boolean isCharging) {
    if (percent < 0 || percent > 100) return false;
    level = percent;
    charging = isCharging;
    boolean old20 = warned20, old10 = warned10;
    if (charging && level > 20) { warned20 = false; warned10 = false; }
    else if (charging && level > 10) warned10 = false;
    return old20 != warned20 || old10 != warned10;
  }

  /** Lowest applicable warning; 5 percent repeats at every boundary. */
  public int pending() {
    if (charging || level < 0) return 0;
    if (level <= 5) return 5;
    if (level <= 10 && !warned10) return 10;
    if (level <= 20 && !warned20) return 20;
    return 0;
  }

  public boolean commit(int threshold) {
    boolean old20 = warned20, old10 = warned10;
    if (threshold == 5 || threshold == 10) { warned20 = true; warned10 = true; }
    else if (threshold == 20) warned20 = true;
    return old20 != warned20 || old10 != warned10;
  }

  public void save(Properties state) {
    state.setProperty("battery.warned20", Boolean.toString(warned20));
    state.setProperty("battery.warned10", Boolean.toString(warned10));
  }
}
