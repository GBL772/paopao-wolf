import com.paopao.wolf.Wave;

public class WaveTest {
    static int fail = 0;
    static void check(String n, Object got, Object want) {
        boolean ok = String.valueOf(got).equals(String.valueOf(want));
        System.out.println((ok ? "PASS  " : "FAIL  ") + n + " got=" + got + " want=" + want);
        if (!ok) fail++;
    }
    public static void main(String[] a) {
        check("count", Wave.ALL.length, 17);
        check("A default name", Wave.byIndex(7).name, "压缩");
        check("B default name", Wave.byIndex(2).name, "潮汐");
        check("压缩 frames", Wave.byIndex(7).frames.length, 21 * 4);
        check("压缩 first", Wave.byIndex(7).frames[0][0] + "/" + Wave.byIndex(7).frames[0][1], "74/100");
        check("呼吸 frames", Wave.byIndex(1).frames.length, 12 * 4);
        check("呼吸 first", Wave.byIndex(1).frames[0][0] + "/" + Wave.byIndex(1).frames[0][1], "10/0");
        check("信号灯 freq", Wave.byIndex(14).frames[0][0], 190);
        check("挑逗2 frames", Wave.byIndex(16).frames.length, 82 * 4);
        check("steady", Wave.byIndex(0).name, "连续");
        System.out.println(fail == 0 ? "\nWAVE ALL PASS" : "\n" + fail + " WAVE FAILURES");
        System.exit(fail == 0 ? 0 : 1);
    }
}
