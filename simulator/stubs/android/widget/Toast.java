package android.widget;
import android.app.Activity;
public class Toast {
  public static final int LENGTH_SHORT=0, LENGTH_LONG=1;
  public static volatile String last;
  private String text;
  public static Toast makeText(Activity a,CharSequence s,int n){Toast t=new Toast();t.text=s.toString();return t;}
  public void show(){last=text;}
}
