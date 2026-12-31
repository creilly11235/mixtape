package app.mixtape.y1;

import java.util.*;
import app.mixtape.y1.Player.Choice;
import static app.mixtape.y1.Player.Choice.*;

/** A page remembers both its wheel position and the device identity behind each row. */
public final class SettingsMenu {
  static final String[] NAMES = {"", "My headphones", "My earbuds", "Blue headphones",
      "Red headphones", "Green headphones", "Car stereo", "Speaker"};
  private static final String[] PICTURES = {"headphones", "earbuds", "car", "speaker"};
  private static final String[] CONNECTIONS = {"Bluetooth", "AUX", "Both"};

  private static final class Page {
    final Choice type;
    final List<Choice> rows = new ArrayList<Choice>();
    final List<String> keys = new ArrayList<String>();
    int focus;

    Page(Choice type, Choice... choices) {
      this.type = type;
      for (Choice choice : choices) add(choice, "");
    }

    void add(Choice choice, String key) {
      rows.add(choice);
      keys.add(key);
    }
  }

  private final Player player;
  private final OutputSelector selector;
  private final Deque<Page> parents = new ArrayDeque<Page>();
  private Page page;
  private String device = "", target = "", forget;
  Runnable openAndroid;

  SettingsMenu(Player p) {
    player = p;
    selector = p.selector;
    home();
  }

  void home() {
    parents.clear();
    page = new Page(null, DEVICES, BLUETOOTH, PARENTS, SYSTEM);
    player.setting = 0;
  }

  private void push(Page next) {
    page.focus = player.setting;
    parents.push(page);
    page = next;
    player.setting = next.focus;
  }

  boolean back() {
    if (parents.isEmpty()) return false;
    page = parents.pop();
    player.setting = page.focus;
    refreshDevices();
    return true;
  }

  void refreshSystem() {
    if (page.type != SYSTEM) return;
    Choice previous = focused();
    page.rows.clear();
    page.keys.clear();
    for (Choice row : player.systemChoices()) page.add(row, "");
    player.setting = page.rows.contains(previous) ? page.rows.indexOf(previous) : page.rows.indexOf(DONE);
  }

  void refreshDevices() {
    // An external unpair can remove the device while its editor is open.
    if ((page.type == DEVICE || page.type == NAME || page.type == ART || page.type == CONNECTION)
        && !selector.saved().contains(device)) {
      back();
      return;
    }
    if (page.type == LIMIT && target.startsWith("bt:") && !selector.saved().contains(target)) {
      player.adjusting = false;
      player.diagnostics = false;
      back();
      return;
    }
    if (page.type != SAVED && page.type != LIMITS) return;
    String previous = page.keys.isEmpty() ? "" : page.keys.get(player.setting);
    page.rows.clear();
    page.keys.clear();
    if (page.type == LIMITS) {
      page.add(LIMIT, "");
      page.add(DEVICE, "speaker");
      page.add(DEVICE, "aux");
    }
    for (String key : selector.saved()) page.add(DEVICE, key);
    if (page.rows.isEmpty()) page.add(EMPTY, "");
    int index = page.keys.indexOf(previous);
    player.setting = index >= 0 ? index : Math.min(player.setting, count() - 1);
  }

  public String title() {
    if (player.diagnostics) return "Sound check";
    if (player.adjusting) return focused().label;
    if (page.type == null) return "Settings";
    if (page.type == DEVICE) return selector.label(device);
    if (page.type == LIMIT) return selector.label(target);
    return page.type.label;
  }

  public int count() { return page.rows.size(); }
  Choice focused() { return page.rows.get(player.setting); }
  private String key() { return page.keys.get(player.setting); }

  private static String picture(String art) {
    return Character.toUpperCase(art.charAt(0)) + art.substring(1);
  }

  public String label(int i) {
    Choice row = page.rows.get(i);
    String key = page.keys.get(i);
    if (row == DEVICE) return selector.label(key);
    if (row == LIMIT && page.type == LIMITS) return "Default";
    if (row == OPTION) {
      if (page.type == ART) return picture(key);
      return key.isEmpty() ? "Original name" : key;
    }
    return row.label;
  }

  public String art(int i) {
    if (page.type == ART) return selector.profileArt(device, page.keys.get(i));
    if (page.rows.get(i) == DEVICE) {
      String key = page.keys.get(i);
      return selector.profileArt(key, selector.art(key));
    }
    if (page.rows.get(i) == ART) return selector.profileArt(device, selector.art(device));
    return "";
  }

  public String kind(int i) {
    if (page.type == null) return "group";
    switch (page.rows.get(i)) {
      case SPEAKER: case SPOKEN: case TRACK_SELECTION: return "toggle";
      case LIMIT: case VOLUME: case NAME: case ART: case CONNECTION: return "edit";
      case OPTION: return "option";
      case FORGET: case DONE: case UPDATE: case RESET: case EMPTY: return "action";
      default: return "open";
    }
  }

  private String current(Choice field) {
    if (field == NAME) return selector.name(device);
    if (field == ART) return selector.art(device);
    return selector.connection(device);
  }

  public String value(int i) {
    String key = page.keys.get(i);
    Choice row = page.rows.get(i);
    switch (row) {
      case DEVICES: return "Audio output, volume, sound check";
      case BLUETOOTH: return "Pair and connect";
      case PARENTS: return "Volume limits, speaker, playback";
      case SYSTEM: return player.updateStatus.isEmpty() ? "Updates and settings" : player.updateStatus;
      case UPDATE: return player.updateStatus;
      case OUTPUT: return player.routes.selected().isEmpty() ? "None" : selector.label(player.routes.selected());
      case DEVICE:
        if (page.type == SAVED) return selector.connection(key);
        return (player.customLimit(key) ? "" : "Default ") + player.limit(key) + "%";
      case LIMIT: return player.limit(page.type == LIMITS ? "" : target) + "%";
      case NAME: return selector.label(device);
      case ART: return picture(selector.art(device));
      case CONNECTION: return selector.connection(device);
      case OPTION: return key.equals(current(page.type)) ? "✓" : "";
      default: return row.value(player);
    }
  }

  private String limitKey() { return page.type == LIMITS ? "" : target; }
  public int level() {
    return focused() == VOLUME ? player.listeningVolume() : player.limit(limitKey());
  }

  void adjustLimit(int delta) {
    player.setLimit(limitKey(), Math.max(0, Math.min(100, level() + delta)));
  }

  String takeForget() {
    String id = forget;
    forget = null;
    return id;
  }

  void select(Choice choice) {
    switch (choice) {
      case DEVICES: push(new Page(choice, OUTPUT, VOLUME, SAVED, SOUND)); break;
      case PARENTS: push(new Page(choice, LIMITS, SPEAKER, SPOKEN, TRACK_SELECTION)); break;
      case SYSTEM:
        Page system = new Page(choice);
        for (Choice row : player.systemChoices()) system.add(row, "");
        push(system);
        break;
      case ANDROID: if (openAndroid != null) openAndroid.run(); break;
      case OUTPUT: player.holdPlay(); break;
      case SOUND: player.soundCheck(); break;
      case SAVED: case LIMITS: push(new Page(choice)); refreshDevices(); break;
      case DEVICE:
        if (page.type == LIMITS) {
          target = key();
          push(new Page(LIMIT, LIMIT, RESET));
        } else {
          device = key();
          push(new Page(DEVICE, NAME, ART, CONNECTION, FORGET));
        }
        break;
      case RESET: player.setLimit(target, -1); back(); break;
      case NAME: case ART: case CONNECTION:
        Page options = new Page(choice);
        for (String option : choice == NAME ? NAMES : choice == ART ? PICTURES : CONNECTIONS)
          options.add(OPTION, option);
        String preset = current(choice);
        if (choice == NAME && !options.keys.contains(preset)) options.add(OPTION, preset);
        options.focus = options.keys.indexOf(preset);
        push(options);
        break;
      case OPTION:
        selector.configure(device, page.type == NAME ? key() : selector.name(device),
            page.type == ART ? key() : selector.art(device),
            page.type == CONNECTION ? key() : selector.connection(device));
        back();
        break;
      case FORGET:
        forget = device.substring(3);
        BLUETOOTH.select(player);
        break;
      default: break;
    }
  }
}
