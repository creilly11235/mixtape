package android.os;
import java.util.*;
public class Handler {
  public static volatile boolean hold;
  public static final List<Runnable> pending = new ArrayList<Runnable>();
  public Handler() {} public Handler(Looper l) {}
  public boolean post(Runnable r) { synchronized(pending) { if(hold) {pending.add(r); return true;} } r.run(); return true; }
  public boolean postDelayed(Runnable r,long delay) { return true; }
  public static void flush() { List<Runnable> copy; synchronized(pending) {copy=new ArrayList<Runnable>(pending); pending.clear(); hold=false;} for(Runnable r:copy) r.run(); }
}
