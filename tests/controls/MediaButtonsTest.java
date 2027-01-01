package app.mixtape.y1;

import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;
import java.util.*;

public final class MediaButtonsTest {
  public static void main(String[] args) {
    Context context = new Context();
    List<Player.Command> received = new ArrayList<>();
    MediaButtons.Listener listener = received::add;
    MediaButtons.listen(context, listener);
    if (!context.music.registered) throw new AssertionError("no registration");
    MediaButtons receiver = new MediaButtons();
    for (int key : new int[] {126, 127, 85, 79, 87, 88, 86, 66}) {
      for (KeyEvent event : new KeyEvent[] {
          new KeyEvent(0, key, 0), new KeyEvent(0, key, 1), new KeyEvent(1, key, 0)}) {
        receiver.onReceive(context, new Intent("android.intent.action.MEDIA_BUTTON", event));
      }
    }
    MediaButtons.release(context, listener);
    receiver.onReceive(context, new Intent("android.intent.action.MEDIA_BUTTON", new KeyEvent(0, 85, 0)));
    if (context.music.registered) throw new AssertionError("still registered");
    if (!received.equals(Arrays.asList(Player.Command.PLAY, Player.Command.PAUSE,
        Player.Command.TOGGLE, Player.Command.TOGGLE, Player.Command.NEXT, Player.Command.PREVIOUS,
        Player.Command.PAUSE)))
      throw new AssertionError(received);
  }
}
