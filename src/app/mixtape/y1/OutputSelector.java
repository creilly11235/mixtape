package app.mixtape.y1;

/** Transient listening choices layered over the current browse or playback screen. */
public final class OutputSelector {
  private final Player player;
  private final Routes routes;
  private String focus;

  OutputSelector(Player player) {
    this.player = player;
    routes = player.routes;
  }

  public boolean visible() { return routes.visible(); }
  public String choice() { return visible() ? focus : ""; }

  void open() {
    focus = routes.selected().isEmpty() ? routes.last() : routes.selected();
    if (focus.isEmpty()) focus = "aux";
  }

  void close() {}
  void menu() { routes.cancel(); }
}
