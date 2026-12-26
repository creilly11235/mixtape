package app.mixtape.y1;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

final class Web {
  static void serve(Twin twin, int port) throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 8);
    String host = "127.0.0.1:" + server.getAddress().getPort();
    StringBuilder session = new StringBuilder();
    server.createContext("/", x -> {
      try (x) {
        String path = x.getRequestURI().getPath();
        String origin = x.getRequestHeaders().getFirst("Origin");
        if (!host.equals(x.getRequestHeaders().getFirst("Host")) ||
            origin != null && !origin.equals("http://" + host)) {
          x.sendResponseHeaders(403, -1);
          return;
        }
        byte[] data;
        String type;
        try {
          boolean post = x.getRequestMethod().equals("POST") && "1".equals(x.getRequestHeaders().getFirst("X-Twin"));
          if (post && path.equals("/session")) {
            synchronized (twin) {
              data = (Twin.SOURCE + "\n" + session).getBytes(StandardCharsets.UTF_8);
            }
            type = "text/plain";
          } else if (post && path.equals("/event")) {
            byte[] body = x.getRequestBody().readNBytes(80);
            if (body.length == 80) throw new IllegalArgumentException();
            synchronized (twin) {
              String command = new String(body, StandardCharsets.US_ASCII);
              twin.event(command);
              // Only the closed simulator command grammar can reach the recording.
              if (command.equals("reset")) session.setLength(0);
              else if (!command.equals("state"))
                session.append("# elapsed-ms ").append(twin.elapsedMs()).append('\n').append(command).append('\n');
              data = twin.snapshot(true).getBytes(StandardCharsets.UTF_8);
            }
            type = "application/json";
          } else if (x.getRequestMethod().equals("GET") && path.matches("/(app\\.js|style\\.css)?")) {
            data = Files.readAllBytes(Path.of("web", path.equals("/") ? "index.html" : path.substring(1)));
            type = path.equals("/") ? "text/html" : path.endsWith("js") ? "text/javascript" : "text/css";
          } else { x.sendResponseHeaders(404, -1); return; }
        } catch (IllegalArgumentException e) { x.sendResponseHeaders(400, -1); return; }
        catch (Exception e) { e.printStackTrace(); x.sendResponseHeaders(500, -1); return; }
        x.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.getResponseHeaders().set("Content-Security-Policy",
            "default-src 'self'; img-src data:; frame-ancestors 'none'; base-uri 'none'");
        x.sendResponseHeaders(200, data.length);
        x.getResponseBody().write(data);
      }
    });
    server.start();
    System.out.println("Y1 twin • http://" + host + "/  (Ctrl-C to stop)");
  }
}
