package app.mixtape.y1;

/** The host observes player state without a display. */
public class MixtapeView extends android.view.View {
  MixtapeView(android.content.Context context) { super(context); }
  void finishSplash() {}
  void refresh(int direction) {}
  void refreshBluetooth() {}
  void setOutput(MediaRoute.Output output) {}
}
