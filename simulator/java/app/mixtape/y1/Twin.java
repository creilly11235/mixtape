package app.mixtape.y1;

import app.mixtape.y1.Controls.Press;

import android.graphics.Canvas;
import android.os.SystemClock;
import javax.imageio.ImageIO;
import java.io.*;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.stream.Collectors;

/** One sandbox per invocation. CLI and browser share the same event boundary. */
public final class Twin implements AutoCloseable {
  static final String SOURCE = "# source-sha256 " + System.getProperty("twin.source");
  private final Path root;
  private final Engine engine;
  private final Installer installer;
  private MixtapeView view;
  private Player attached;

  private Twin() throws Exception {
    ImageIO.setUseCache(false);
    Path runs = Files.createDirectories(Path.of(".runs"));
    if (Files.isSymbolicLink(runs)) throw new IOException("Linked scratch directory");
    root = Files.createTempDirectory(runs, "session-").toRealPath();
    engine = new Engine(root.resolve("media"));
    installer = new Installer(root);
    refresh();
  }

  private void refresh() {
    SystemClock.now = engine.now;
    if (attached != engine.player) {
      attached = engine.player;
      Profile.NAME = engine.tracks ? "Studio" : "Demo";
      view = new MixtapeView(new android.content.Context(), attached);
      view.setBluetoothMenu(engine.bluetooth);
      view.finishSplash();
    }
    view.battery(engine.battery, engine.charging);
    view.setOutput(engine.output);
    view.refresh(0);
  }

  private static Press button(String command) {
    String[] parts = command.split(" ");
    return switch (parts[0]) {
      case "key" -> {
        int scan = parts.length < 3 ? 0 : Integer.parseInt(parts[2]);
        Press button = Controls.key(Integer.parseInt(parts[1]), scan);
        if (button == Press.OTHER) throw new IllegalArgumentException("Unsupported key");
        yield button;
      }
      case "wheel" -> parts[1].startsWith("-") ? Press.UP : Press.DOWN;
      case "center" -> Press.CENTER;
      case "prev" -> Press.PREVIOUS;
      case "next" -> Press.NEXT;
      case "play" -> Press.PLAY;
      case "menu" -> Press.MENU;
      default -> null;
    };
  }

  private void replay(String mode) throws Exception {
    event("restart");
    installer.replay = mode;
    event("hold");
  }

  void event(String command) throws Exception {
    if (command.equals("state")) return;
    if (command.matches("replay (legacy|current|picker)")) {
      replay(command.substring(7));
      return;
    }
    if (command.matches("candidate (same|new|wrong)")) {
      installer.candidate(command.substring(10));
      return;
    }
    if (command.matches("validation [0-9]{1,5}")) {
      installer.validationMs = Integer.parseInt(command.substring(11));
      return;
    }
    if (command.matches("tick [0-9]{1,6}")) {
      long end = engine.now + Long.parseLong(command.substring(5));
      while (installer.due >= 0 && installer.due <= end) {
        engine.advance(installer.due);
        installer.advance(engine.player);
      }
      engine.advance(end);
    } else {
      if (!command.matches("profile (direct|tracks)|key [0-9]{1,3}( [0-9]{1,4})?|wheel -?[1-9][0-9]{0,2}|center|menu|hold|holdplay|prev|next|play|restart|reset|end|error"
          + "|mixer (speaker|wired|bt) (unknown|[0-9]{1,3}/[1-9][0-9]{0,2})"
          + "|after [0-9]{1,6} (end|error)|noisy|wake|route (auto|wired|bt|mixed|speaker)|(wired|jack|bt|charging) (on|off)|battery ([0-9]{1,2}|100)"))
        throw new IllegalArgumentException("Invalid event");
      boolean restart = command.startsWith("profile ") || command.equals("restart") || command.equals("reset");
      Press button = button(command);
      int steps = command.startsWith("wheel ") ? Integer.parseInt(command.substring(6))
          : button == null ? 0 : button.direction;
      boolean settings = engine.player.screen == Player.SETTINGS;
      if (installer.awaitingResult() && (button != null || command.equals("hold"))) {
        installer.input(button, steps, engine.now);
      } else {
        if (restart) installer.cancel();
        if (command.equals("reset")) {
          installer.replay = "current";
          installer.validationMs = 10000;
          installer.failStage = false;
          installer.candidate("new");
        }
        if (button != null) {
          Press action = button.accept(engine.player);
          if (action == Press.IGNORED) return;
          if ((steps != 0 || action == Press.MENU) && installer.phase.equals("validating")) installer.moveAway();
          if (!engine.player.selector.visible() && settings && installer.modern() && action == Press.CENTER
              && engine.player.focusedSetting() == Player.Choice.UPDATE) {
            if (!installer.phase.equals("validating")) installer.select(engine.player, engine.now);
          } else {
            engine.press(button, action, steps, settings && installer.modern() ? installer.updates : null);
          }
        } else {
          if (command.equals("hold")) engine.player.dismissBatteryWarning();
          engine.command(command);
        }
        if (restart && !command.equals("restart")) installer.profile(engine.tracks);
        if (settings && engine.player.screen != Player.SETTINGS) installer.cancel();
        if (!settings && engine.player.screen == Player.SETTINGS) {
          installer.check(engine.player, engine.now);
        }
        if (engine.player.consumeUpdateRequest() && !installer.phase.equals("validating"))
          installer.select(engine.player, engine.now);
      }
    }
    refresh();
  }

  long elapsedMs() { return engine.now; }

  byte[] frame() throws IOException {
    BufferedImage bitmap = new BufferedImage(480, 360, BufferedImage.TYPE_INT_RGB);
    Canvas canvas = new Canvas(bitmap);
    try { view.draw(canvas); } finally { canvas.dispose(); }
    Overlay.paint(bitmap, installer);
    ByteArrayOutputStream png = new ByteArrayOutputStream();
    ImageIO.write(bitmap, "png", png);
    return png.toByteArray();
  }

  String snapshot(boolean image) throws IOException {
    Map<String,Object> s = engine.state();
    s.put("phase", installer.phase);
    s.put("api", Updates.API);
    s.put("replay", installer.replay);
    s.put("mounted", installer.mounted());
    s.put("updateStatus", installer.updates.status(engine.player));
    s.put("location", installer.selectedLocation());
    s.put("focus", installer.focusedRow());
    s.put("validationMs", installer.validationMs);
    s.put("candidate", installer.identity);
    s.put("remainingMs", installer.due == -1 ? 0 : installer.due - engine.now);
    s.put("staged", installer.staged());
    s.put("sourceIntact", installer.sourceIntact());
    s.put("stagePresent", installer.stagePresent());
    s.put("message", installer.message);
    s.put("code", installer.code);
    if (image) s.put("frame", Base64.getEncoder().encodeToString(frame()));
    return json(s);
  }

  static String json(Object value) {
    if (value instanceof Map<?,?> map)
      return map.entrySet().stream().map(e -> json(e.getKey()) + ":" + json(e.getValue()))
          .collect(Collectors.joining(",", "{", "}"));
    if (value instanceof List<?> list)
      return list.stream().map(Twin::json).collect(Collectors.joining(",", "[", "]"));
    if (value instanceof String s)
      return "\"" + s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")
          .replace("\r","\\r").replace("\t","\\t") + "\"";
    return String.valueOf(value);
  }

  private void run(Path shots) throws Exception {
    BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
    for (String line; (line = in.readLine()) != null;) {
      line = line.trim();
      if (line.startsWith("# source-sha256 ") && !line.equals(SOURCE))
        throw new IllegalArgumentException("Session source mismatch. Use the simulator revision that recorded it.");
      if (line.isEmpty() || line.startsWith("#")) continue;
      if (line.matches("shot [a-zA-Z0-9_-]{1,64}")) {
        Path dir = Files.createDirectories(shots);
        if (Files.isSymbolicLink(dir)) throw new IOException("Linked capture directory");
        Files.write(dir.resolve(line.substring(5) + ".png"), frame(), StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS);
      } else if (line.matches("replay (mounts-[12]|unknown-focus|missing-result)")) {
        replay(line.substring(7));
      } else if (line.equals("interrupt")) {
        Runnable handoff = installer.holdHandoff();
        event("menu");
        event("menu");
        handoff.run();
      } else if (line.matches("stage (fail|normal)")) {
        installer.failStage = line.equals("stage fail");
      } else if (line.matches("radio [0-9]{1,6}"
          + "|fixture (remove|restore) [a-z0-9]{1,16}")) {
        engine.command(line);
        refresh();
      } else event(line);
      System.out.println(snapshot(false));
    }
  }

  public synchronized void close() throws IOException {
    if (!Files.exists(root)) return;
    installer.close();
    try (var files = Files.walk(root)) {
      for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
    }
  }

  public static void main(String[] args) throws Exception {
    if (args.length > 0 && args[0].equals("serve")) {
      Twin twin = new Twin();
      Runtime.getRuntime().addShutdownHook(new Thread(() -> {
        try { twin.close(); } catch (IOException e) { e.printStackTrace(); }
      }));
      try { Web.serve(twin, args.length == 2 ? Integer.parseInt(args[1]) : 4817); }
      catch (Exception failure) { twin.close(); throw failure; }
    } else if (args.length == 0 || (args.length <= 2 && args[0].equals("run"))) {
      try (Twin twin = new Twin()) { twin.run(Path.of(args.length == 2 ? args[1] : "shots")); }
    } else throw new IllegalArgumentException("Use ./twin serve [port] or ./twin run [capture-directory] < scenario");
  }
}
