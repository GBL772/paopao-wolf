package android.os;

public class SystemClock {
    public static long t = 0;
    public static long elapsedRealtime() { return t; }
}
