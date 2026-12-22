package android.net; import java.io.File; public class Uri { public final File file; private Uri(File f){file=f;} public static Uri fromFile(File f){return new Uri(f);} }
