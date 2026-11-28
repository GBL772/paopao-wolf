import com.paopao.wolf.Engine;

import java.util.ArrayList;
import java.util.List;

/** JVM 里跑新状态机：就位 → 静止 → 等待起跑 → 起步校准 → 跑 → 减速/停止/恢复；随机模式。 */
public class EngineTest {

    static class Sink implements Engine.Listener {
        final List<Integer> outs = new ArrayList<>();
        final List<String> cues = new ArrayList<>();
        final List<String> logs = new ArrayList<>();
        boolean held;
        String finish;
        @Override public void onOutput(int level) { outs.add(level); }
        @Override public void onCue(String key, String text) { cues.add(key); }
        @Override public void onLog(String msg, String kind) { logs.add(msg); }
        @Override public void onHold() { held = true; }
        @Override public void onFinish(String reason) { finish = reason; }
        int out() { return outs.isEmpty() ? -1 : outs.get(outs.size() - 1); }
    }

    static int failures = 0;

    static void check(String name, Object got, Object want) {
        boolean ok = String.valueOf(got).equals(String.valueOf(want));
        System.out.println((ok ? "PASS  " : "FAIL  ") + name + "  got=" + got + " want=" + want);
        if (!ok) failures++;
    }

    static void run(Engine e, long from, long to, long accelPeriod, double speed) {
        for (long t = from; t <= to; t += 250) {
            android.os.SystemClock.t = t;
            for (long s = t; s < t + 250; s += 20) {
                boolean spike = accelPeriod > 0 && (s % accelPeriod) < 20;
                e.onAccel(s, spike ? 3.0 : 0.1);
            }
            if (speed >= 0 && t % 1000 < 250) e.onLocation(t, speed);
            e.tick(t);
        }
    }

    static Engine fresh(Sink sink, boolean random, int startup) {
        Engine e = new Engine(sink);
        Engine.Config c = new Engine.Config();
        c.readySec = 8; c.restSec = 10; c.startupSec = startup; c.runMin = 1;
        c.A = 20; c.B = 10; c.max = 60;
        c.random = random; c.randLow = 10; c.randHigh = 40; c.decelRatio = 50;
        e.setConfig(c);
        android.os.SystemClock.t = 0;
        e.start(0);
        return e;
    }

    static void toRun(Engine e, boolean random) {
        run(e, 0, 8000, 0, -1);
        run(e, 8000, 18000, 0, -1);
        check("reached HOLD", e.phase, Engine.Phase.HOLD);
        e.beginRun(18000);
        run(e, 18000, 22000, 350, 3.0);   // 4 秒起步校准
    }

    public static void main(String[] args) {
        // ---------- 固定模式 ----------
        Sink s1 = new Sink();
        Engine e1 = fresh(s1, false, 4);
        check("start phase", e1.phase, Engine.Phase.READY);
        toRun(e1, false);
        check("judging after warmup", e1.judging, true);
        check("baseline speed>2.5", e1.baselineSpeed > 2.5, true);
        check("baseline cadence>150", e1.baselineCadence > 150, true);

        run(e1, 22000, 27000, 350, 3.0);
        check("running state", e1.state, Engine.State.RUN);
        check("running out", s1.out(), 0);

        run(e1, 27000, 33000, 450, 2.0);
        check("decel state", e1.state, Engine.State.DECEL);
        check("decel out", s1.out(), 10);

        run(e1, 33000, 40000, 0, 0.0);
        check("stop state", e1.state, Engine.State.STOP);
        check("stop out", s1.out(), 20);

        run(e1, 40000, 46000, 350, 3.0);
        check("resume state", e1.state, Engine.State.RUN);
        check("resume out", s1.out(), 0);

        // ---------- 随机模式 ----------
        Sink s2 = new Sink();
        Engine e2 = fresh(s2, true, 4);
        toRun(e2, true);
        run(e2, 22000, 27000, 350, 3.0);
        run(e2, 27000, 33000, 450, 2.0);
        int decel = s2.out();
        check("random decel in 0..20", decel >= 0 && decel <= 20, true);
        run(e2, 33000, 40000, 0, 0.0);
        int stop = s2.out();
        check("random stop in 10..40", stop >= 10 && stop <= 40, true);
        boolean logged = false;
        for (String l : s2.logs) if (l.contains("随机")) logged = true;
        check("random logged", logged, true);

        // ---------- 时间到 ----------
        Sink s3 = new Sink();
        Engine e3 = fresh(s3, false, 4);
        toRun(e3, false);
        run(e3, 22000, 83000, 350, 3.0);
        check("timer -> timedOut", e3.timedOut, true);
        check("still RUN after timer", e3.phase, Engine.Phase.RUN);
        check("output 0 after timer", s3.out(), 0);
        e3.finish("手动结束");
        check("manual finish", e3.phase, Engine.Phase.DONE);
        check("finish reason", s3.finish, "手动结束");
        check("finish out", s3.out(), 0);

        System.out.println(failures == 0 ? "\nENGINE ALL PASS" : "\n" + failures + " ENGINE FAILURES");
        System.exit(failures == 0 ? 0 : 1);
    }
}
