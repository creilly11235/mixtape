package android.content;
import android.net.Uri;
import java.util.*;
public class Intent {
  public static final String ACTION_INSTALL_PACKAGE="install", EXTRA_RETURN_RESULT="return";
  public Uri data; public String pkg, type; public boolean returnResult;
  private final Map<String,Integer> ints=new HashMap<String,Integer>();
  public Intent(){} public Intent(String s){}
  public Intent setPackage(String s){pkg=s;return this;}
  public Intent setDataAndType(Uri u,String s){data=u;type=s;return this;}
  public Intent putExtra(String k,boolean b){returnResult=b;return this;}
  public Intent putExtra(String k,int v){ints.put(k,v);return this;}
  public boolean hasExtra(String k){return ints.containsKey(k);}
  public int getIntExtra(String k,int fallback){Integer v=ints.get(k);return v==null?fallback:v;}
}
