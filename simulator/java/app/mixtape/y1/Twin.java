package app.mixtape.y1;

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
    view.battery(engine.battery);
    view.setOutput(engine.output);
    view.refresh(0);
  }

  private static String key(String command) {
    String[] parts = command.split(" ");
    int key = Integer.parseInt(parts[1]);
    int scan = parts.length < 3 ? 0 : Integer.parseInt(parts[2]);
    int wheel = Y1Keys.wheel(key);
    if (key == 21 || key == 22)
      wheel = scan == 103 ? -1 : scan == 108 ? 1 : key == 21 ? -1 : 1;
    if (wheel != 0) return "wheel " + wheel;
    return switch (key) {
      case Y1Keys.PLAY -> "play";
      case Y1Keys.NEXT -> "next";
      case Y1Keys.PREVIOUS -> "prev";
      case Y1Keys.BACK, 82 -> "menu";
      case 23, 66 -> "center";
      default -> throw new IllegalArgumentException("Unsupported key");
    };
  }

  void event(String command) throws Exception {
    if (command.equals("state")) return;
    if (command.matches("replay (legacy|current|picker)")) {
      event("restart");
      installer.replay = command.substring(7);
      event("hold");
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
    if (command.matches("key [0-9]{1,3}( [0-9]{1,4})?")) command = key(command);
    if (command.matches("tick [0-9]{1,6}")) {
      long end = engine.now + Long.parseLong(command.substring(5));
      while (installer.due >= 0 && installer.due <= end) {
        engine.advance(installer.due);
        installer.advance(engine.player);
      }
      engine.advance(end);
    } else {
      if (!command.matches("profile (direct|tracks)|wheel -?[1-9][0-9]{0,2}|center|menu|hold|prev|next|play|restart|reset|end|error"
          + "|noisy|route (auto|wired|bt|mixed|speaker)|(wired|jack|bt|charging) (on|off)|battery ([0-9]{1,2}|100)"))
        throw new IllegalArgumentException("Invalid event");
      boolean restart = command.startsWith("profile ") || command.equals("restart") || command.equals("reset");
      boolean key = command.matches("wheel .*|center|menu|hold|prev|next|play");
      boolean move = command.matches("wheel .*|prev|next");
      boolean settings = engine.player.screen == Player.SETTINGS;
      if (installer.modal() && key) {
        installer.input(command, engine.now);
      } else {
        if (restart) installer.cancel();
        if (command.equals("reset")) {
          installer.replay = "current";
          installer.validationMs = 10000;
          installer.candidate("new");
        }
        if (key && !command.startsWith("wheel ")) engine.player.dismissBatteryWarning();
        if (move && installer.phase.equals("validating")) installer.moveAway();
        boolean updateKey = settings && engine.player.setting == Player.UPDATE_ROW && engine.player.updateAvailable
            && (command.equals("center") || command.equals("play"));
        if (updateKey && installer.modern()) {
          if (!installer.phase.equals("validating")) installer.select(engine.player, engine.now);
        } else engine.command(command);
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
    s.put("updateStatus", installer.updates.status(engine.player));
    s.put("location", installer.modal() ? (installer.location == 1 ? "Storage card" : "Phone") : null);
    s.put("focus", installer.phase.equals("dialog") ? installer.focus : null);
    s.put("validationMs", installer.validationMs);
    s.put("candidate", installer.identity);
    s.put("remainingMs", installer.due == -1 ? 0 : installer.due - engine.now);
    s.put("staged", installer.staged());
    s.put("message", installer.message);
    s.put("code", installer.code);
    if (image) s.put("frame", Base64.getEncoder().encodeToString(frame()));
    return json(s);
  }

  private static String json(Object value) {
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

  private void run() throws Exception {
    BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
    for (String line; (line = in.readLine()) != null;) {
      line = line.trim();
      if (line.isEmpty() || line.startsWith("#")) continue;
      if (line.matches("shot [a-zA-Z0-9_-]{1,64}")) {
        Path dir = Files.createDirectories(Path.of("shots"));
        if (Files.isSymbolicLink(dir)) throw new IOException("Linked capture directory");
        Files.write(dir.resolve(line.substring(5) + ".png"), frame(), StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS);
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
    } else if (args.length == 0 || Arrays.equals(args, new String[]{"run"})) {
      try (Twin twin = new Twin()) { twin.run(); }
    } else throw new IllegalArgumentException("Use ./twin serve [port] or ./twin run < scenario");
  }
}
