package app.mixtape.y1;

import java.util.LinkedHashMap;
import java.util.Map;

/** Silent, per-route stream readback. Unknown routes have no writable scale. */
final class Mixer {
  private record Level(int index, int max) {
    Level {
      if (index > max) throw new IllegalArgumentException("Mixer step exceeds maximum");
    }

    // Match AudioOutput.applyVolume including its nonzero floor on high-resolution devices.
    int percent() { return index == 0 ? 0 : Math.max(1, Math.round(100f * index / max)); }
    Level edit(int percent) { return new Level((percent * max + 99) / 100, max); }
    String label() { return index + "/" + max; }
  }

  private final Map<String, Level> levels = new LinkedHashMap<>();

  void inject(String route, String value) {
    if (value.equals("unknown")) levels.remove(route);
    else {
      String[] parts = value.split("/");
      levels.put(route, new Level(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])));
    }
  }

  private String label(String route) {
    Level level = levels.get(route);
    return level == null ? "Unknown" : level.label();
  }

  Map<String, String> snapshot() {
    Map<String, String> result = new LinkedHashMap<>();
    for (String route : new String[]{"wired", "bt", "speaker"}) result.put(route, label(route));
    return result;
  }

  private String route(Player player) {
    return switch (player.routes.detected()) {
      case "aux" -> "wired";
      case "bt:test" -> "bt";
      case "speaker" -> "speaker";
      default -> "";
    };
  }

  void refresh(Player player) {
    String route = route(player);
    Level level = levels.get(route);
    player.setDeviceVolume(level == null ? 100 : level.percent(), label(route));
  }

  boolean edit(Player player, int percent) {
    if (!player.outputReady()) return false;
    levels.computeIfPresent(route(player), (key, level) -> level.edit(percent));
    refresh(player);
    return true;
  }
}
