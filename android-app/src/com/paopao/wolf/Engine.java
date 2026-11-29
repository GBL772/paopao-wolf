package com.paopao.wolf;

import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * 原生状态机：就位 → 静止校准 → 等待起跑（按钮）→ 起步校准 → 正式跑步 → 结束。
 * 随机模式：停止强度按“上限 80% 均值”的截断正态抽，减速 = 停止 × 减速强度%，只写日志。
 */
public class Engine {

    public enum Phase { IDLE, READY, REST, HOLD, RUN, DONE }
    public enum State { RUN, DECEL, STOP }

    public interface Listener {
        void onOutput(int level);
        void onCue(String key, String text);
        void onLog(String msg, String kind);
        void onHold();
        void onFinish(String reason);
    }

    public static class TrackPoint {
        public final double lat, lon, speed, cadence;
        public final long t;
        public TrackPoint(double lat, double lon, double speed, double cadence, long t) {
            this.lat = lat; this.lon = lon; this.speed = speed; this.cadence = cadence; this.t = t;
        }
    }

    public static class Config {
        public int readySec = 8, restSec = 10, startupSec = 20, runMin = 5;
        public int A = 20, B = 10, max = 60;
        public double speedTh = 0.85, cadenceTh = 0.90, fatigue = 0.015;
        public boolean random = false;
        public int randLow = 10, randHigh = 40, decelRatio = 50;
        public int judgeMode = 0, penaltyMode = 0;
    }

    private static final int PEAK_WINDOW = 2000;
    private static final int PEAK_REFRACTORY = 250;
    private static final double SPEED_ALPHA = 0.35;

    private final Listener listener;
    private final Random rnd = new Random();
    private Config cfg;

    public Phase phase = Phase.IDLE;
    public State state = State.RUN;
    public boolean blind, hardFault, treadmill, judging;
    public boolean randomMode;

    public long phaseEndsAt, phaseTotal, runStartAt, warmupEndsAt, runEndsAt, t0;
    private long stopSince, decelSince, moveSince, recoverSince;

    public double smooth = Double.NaN;
    private long lastSpeedAt, lastFixAt, motionAt, lastPeakAt, cadenceAt;
    private boolean everPeaked;
    public double cadence = Double.NaN;

    public double baselineSpeed = Double.NaN;
    public double baselineCadence = Double.NaN;
    public double speedTh, cadenceTh;
    private double speedThDecay, cadenceThDecay;
    private double restNoise = 0.15, peakTh = 1.5;

    private final List<double[]> accelBuffer = new ArrayList<>();
    private final List<Long> stepIntervals = new ArrayList<>();
    private final List<Double> restSamples = new ArrayList<>();
    private final List<double[]> rampSamples = new ArrayList<>();
    private long lastRestSample;

    private int lastOut = -1;
    private boolean halfSaid, lastSaid, warnedNoPeak;

    public int decelCount, stopCount;
    private double speedSum, cadSum;
    private int speedN, cadN;

    private int curStop = 0, curDecel = 0;

    public int endAttempts = 0;
    private int penaltyLevel = 0;
    private long penaltyUntil = 0;
    private boolean penaltyActive = false;
    private boolean penaltyStop = false;
    private boolean penaltyFinish = false;

    private final List<TrackPoint> track = new ArrayList<>();
    public double distanceMeters = 0;
    public boolean timedOut = false;
    private double lastTrackLat = Double.NaN, lastTrackLon = Double.NaN;
    private long lastTrackAt = 0;

    public Engine(Listener l) { this.listener = l; }

    public void setConfig(Config c) {
        cfg = c;
        randomMode = c != null && c.random;
    }
    public Config config() { return cfg; }
    public int lastOutput() { return lastOut; }
    public static long now() { return SystemClock.elapsedRealtime(); }

    public String phaseName() {
        switch (phase) {
            case READY: return "就位";
            case REST: return "静止校准";
            case HOLD: return "等待起跑";
            case RUN: return timedOut ? (cfg != null && cfg.judgeMode == 1 ? "超时判定" : "记录中") : (judging ? "正式跑步" : "起步校准");
            case DONE: return "结束";
            default: return "待机";
        }
    }

    public String stateName() {
        switch (state) {
            case DECEL: return "减速";
            case STOP: return "停止";
            default: return "跑步中";
        }
    }

    public long remainingMs() {
        long t = now();
        if (phase == Phase.READY || phase == Phase.REST) return Math.max(0, phaseEndsAt - t);
        if (phase == Phase.RUN) {
            if (timedOut) return 0;
            return Math.max(0, (judging ? runEndsAt : warmupEndsAt) - t);
        }
        return 0;
    }

    public long phaseTotalMs() {
        if (phase == Phase.READY) return cfg.readySec * 1000L;
        if (phase == Phase.REST) return cfg.restSec * 1000L;
        if (phase == Phase.RUN) return timedOut || judging ? cfg.runMin * 60000L : cfg.startupSec * 1000L;
        return 0;
    }

    public long runElapsedMs() {
        if ((phase != Phase.RUN && phase != Phase.DONE) || (!judging && !timedOut)) return 0;
        return Math.max(0, now() - warmupEndsAt);
    }

    public List<TrackPoint> trackPoints() {
        return new ArrayList<>(track);
    }

    public void start(long t) {
        t0 = t;
        phase = Phase.READY;
        phaseEndsAt = t + cfg.readySec * 1000L;
        phaseTotal = Math.max(1, cfg.readySec * 1000L);
        state = State.RUN; blind = false; hardFault = false; treadmill = false;
        judging = false; warmupEndsAt = 0; runEndsAt = 0; runStartAt = 0;
        curStop = 0; curDecel = 0;
        endAttempts = 0; penaltyActive = false; penaltyLevel = 0;
        timedOut = false; distanceMeters = 0; track.clear();
        lastTrackLat = Double.NaN; lastTrackLon = Double.NaN; lastTrackAt = 0;
        stopSince = decelSince = moveSince = recoverSince = 0;
        halfSaid = lastSaid = warnedNoPeak = false;
        decelCount = stopCount = 0; speedSum = cadSum = 0; speedN = cadN = 0;
        smooth = Double.NaN; cadence = Double.NaN; cadenceAt = 0;
        lastSpeedAt = 0; lastFixAt = 0; motionAt = 0; lastPeakAt = 0; everPeaked = false;
        baselineSpeed = baselineCadence = Double.NaN;
        speedTh = cfg.speedTh; cadenceTh = cfg.cadenceTh;
        speedThDecay = cfg.fatigue; cadenceThDecay = cfg.fatigue;
        restNoise = 0.15; peakTh = 1.5;
        accelBuffer.clear(); stepIntervals.clear(); restSamples.clear(); rampSamples.clear();
        lastRestSample = 0; lastOut = -1;
        cue("ready", null);
        sync();
    }

    /** 用户在“等待起跑”页点了开始跑步 */
    public void beginRun(long t) {
        if (phase != Phase.HOLD) return;
        phase = Phase.RUN;
        runStartAt = t;
        warmupEndsAt = t + cfg.startupSec * 1000L;
        runEndsAt = warmupEndsAt + cfg.runMin * 60000L;
        judging = false;
        state = State.RUN;
        stopSince = decelSince = moveSince = recoverSince = 0;
        halfSaid = lastSaid = false;
        curStop = 0; curDecel = 0;
        endAttempts = 0; penaltyActive = false; penaltyLevel = 0;
        timedOut = false; distanceMeters = 0; track.clear();
        lastTrackLat = Double.NaN; lastTrackLon = Double.NaN; lastTrackAt = 0;
        rampSamples.clear();
        lastOut = -1;
        cue("run", null);
        log(String.format(Locale.US, "开始跑步，前 %d 秒自动完成起步校准", cfg.startupSec), "ok");
        sync();
    }

    public void tick(long t) {
        if (phase == Phase.IDLE || phase == Phase.DONE || phase == Phase.HOLD) return;

        if (phase == Phase.READY) {
            if (t >= phaseEndsAt) enterRest(t);
            return;
        }
        if (phase == Phase.REST) {
            if (t >= phaseEndsAt) hold(t);
            return;
        }

        // 到点判定放在惩罚/确认之前：三次确认或惩罚期间训练时长照样会到点
        if (!timedOut && t >= runEndsAt) {
            timedOut = true;
            if (cfg.judgeMode == 1) {
                log("计时结束，严格模式：继续判定", "ok");
            } else {
                judging = false;
                state = State.RUN;
                log("计时结束，继续记录；点结束结算", "ok");
            }
            sync();
        }

        if (penaltyActive) {
            if (t >= penaltyUntil) {
                penaltyActive = false;
                boolean hellEnd = penaltyFinish;
                penaltyFinish = false;
                sync();
                if (hellEnd) finish("停止惩罚结束");
            }
            return;
        }

        if (!judging) {
            if (timedOut) return;
            if (t < warmupEndsAt) return;
            finalizeWarmup();
            judging = true;
            cue("warmupDone", null);
            return;
        }
        if (timedOut) {
            if (cfg.judgeMode != 1) return;
            judge(t);
            if (!Double.isNaN(smooth)) { speedSum += smooth; speedN++; }
            if (!Double.isNaN(cadence) && t - cadenceAt < 3000) { cadSum += cadence; cadN++; }
            return;
        }
        if (t >= runEndsAt) {
            timedOut = true;
            if (cfg.judgeMode == 1) {
                log("计时结束，严格模式：继续判定", "ok");
            } else {
                judging = false;
                state = State.RUN;
                log("计时结束，继续记录；点结束结算", "ok");
            }
            sync();
            return;
        }
        judge(t);
        if (!Double.isNaN(smooth)) { speedSum += smooth; speedN++; }
        if (!Double.isNaN(cadence) && t - cadenceAt < 3000) { cadSum += cadence; cadN++; }
        long left = runEndsAt - t;
        if (!halfSaid && left < cfg.runMin * 30000L) { halfSaid = true; cue("half", null); }
        if (!lastSaid && left < 60000) { lastSaid = true; cue("last", null); }
    }

    private void enterRest(long t) {
        phase = Phase.REST;
        phaseEndsAt = t + cfg.restSec * 1000L;
        phaseTotal = Math.max(1, cfg.restSec * 1000L);
        restSamples.clear();
        lastRestSample = 0;
        cue("rest", null);
    }

    private void hold(long t) {
        phase = Phase.HOLD;
        phaseEndsAt = 0;
        phaseTotal = 0;
        finalizeRest();
        cue("hold", null);
        log("静止校准完成，等待起跑", "ok");
        listener.onHold();
    }

    public void finish(String reason) {
        if (phase == Phase.DONE || phase == Phase.IDLE) return;
        phase = Phase.DONE;
        penaltyActive = false;
        penaltyFinish = false;
        endAttempts = 0;
        sync();
        listener.onFinish(reason);
    }

    public void fail(String why) {
        if (hardFault) return;
        hardFault = true;
        log("故障：" + why + "，输出归零", "err");
        cue("fault", null);
        sync();
    }

    public void reset() {
        phase = Phase.IDLE;
        judging = false;
        timedOut = false;
        halfSaid = lastSaid = false;
        sync();
    }

    private void sync() {
        int want = desiredLevel();
        if (want == lastOut) return;
        lastOut = want;
        listener.onOutput(want);
    }

    private int desiredLevel() {
        if (penaltyActive) return penaltyLevel;
        if (phase != Phase.RUN || cfg == null) return 0;
        if (hardFault || blind) return 0;
        if (!judging) return 0;
        if (timedOut && cfg.judgeMode != 1) return 0;
        if (state == State.STOP) return cfg.random ? curStop : cfg.A;
        if (state == State.DECEL) return cfg.random ? curDecel : cfg.B;
        return 0;
    }

    /* ------------------------- 结束/惩罚 ------------------------- */

    public void markEndAttempt() { endAttempts++; }
    public int stopLevel() { return cfg == null ? 0 : (cfg.random ? curStop : cfg.A); }
    public int decelLevel() { return cfg == null ? 0 : (cfg.random ? curDecel : cfg.B); }
    public long overtimeMs() { return timedOut && runEndsAt > 0 ? Math.max(0, now() - runEndsAt) : 0; }
    public long penaltyLeftMs() { return penaltyActive ? Math.max(0, penaltyUntil - now()) : 0; }
    public int penaltyLevel() { return penaltyLevel; }
    public boolean isPenaltyActive() { return penaltyActive; }
    public boolean penaltyIsStop() { return penaltyStop; }

    public void applyPenalty(int level, long ms, boolean stopKind) {
        if (cfg == null) return;
        penaltyLevel = Math.max(0, Math.min(cfg.max, level));
        penaltyUntil = now() + Math.max(0, ms);
        penaltyActive = ms > 0;
        penaltyStop = stopKind;
        penaltyFinish = false;
        sync();
    }

    public void clearPenalty() {
        if (!penaltyActive) return;
        penaltyActive = false;
        penaltyFinish = false;
        sync();
    }

    /** 地狱模式：训练结束后停下，按超出分钟赌博 */
    private void startHellPenalty() {
        if (!timedOut || cfg == null || cfg.penaltyMode != 2) return;
        long ot = now() - runEndsAt;
        if (ot < 60000 || endAttempts <= 0) return;
        int mins = (int) (ot / 60000);
        if (mins % 3 == 0 && mins % 2 == 1) return;
        int stop = cfg.random ? curStop : cfg.A;
        long secs = Math.max(1, Math.round((ot / 60000.0) * endAttempts * stop));
        penaltyLevel = stop;
        penaltyUntil = now() + secs * 1000L;
        penaltyActive = true;
        penaltyStop = true;
        penaltyFinish = true;
        log("地狱 · 超出 " + mins + " 分钟，停止惩罚 " + secs + " 秒", "out");
        sync();
    }

    private int pickStop() {
        int hi = Math.min(Math.max(cfg.randLow, cfg.randHigh), cfg.max);
        int lo = Math.min(Math.max(0, cfg.randLow), hi);
        double mean = Math.max(lo, Math.min(hi, hi * 0.8));
        double sigma = Math.max(1, (hi - lo) / 5.0);
        double v = mean + rnd.nextGaussian() * sigma;
        return (int) Math.round(Math.max(lo, Math.min(hi, v)));
    }

    private int calcDecel(int stop) {
        return Math.min(cfg.max, (int) Math.round(stop * cfg.decelRatio / 100.0));
    }

    private void applyState(State next) {
        if (state == next) return;
        state = next;
        if (next == State.STOP) {
            stopCount++;
            if (cfg.random) {
                curStop = pickStop();
                curDecel = calcDecel(curStop);
                log(String.format(Locale.US, "随机 · 停止 %d，减速 %d（减速强度 %d%%）",
                        curStop, curDecel, cfg.decelRatio), "out");
            } else {
                log("状态 → 停止，输出停止强度=" + cfg.A, "out");
            }
            cue("stopvib", null);
            startHellPenalty();
        } else if (next == State.DECEL) {
            decelCount++;
            if (cfg.random) {
                if (curStop <= 0) curStop = pickStop();
                curDecel = calcDecel(curStop);
                log(String.format(Locale.US, "随机 · 停止 %d，减速 %d（减速强度 %d%%）",
                        curStop, curDecel, cfg.decelRatio), "out");
            }
            speedTh = Math.max(0.55, speedTh - speedThDecay);
            cadenceTh = Math.max(0.60, cadenceTh - cadenceThDecay);
            if (!cfg.random) {
                log(String.format(Locale.US, "状态 → 减速，输出减速强度=%d；阈值下调为 %.0f%% / %.0f%%",
                        cfg.B, speedTh * 100, cadenceTh * 100), "out");
            }
        } else {
            log("状态 → 跑步，输出归零", "out");
        }
        sync();
    }

    /* ------------------------- 传感器 ------------------------- */

    public void onAccel(long t, double lin) {
        motionAt = t;
        if (phase == Phase.REST && t - lastRestSample > 50) {
            lastRestSample = t;
            restSamples.add(lin);
        }

        accelBuffer.add(new double[]{t, lin});
        while (!accelBuffer.isEmpty() && t - (long) accelBuffer.get(0)[0] > PEAK_WINDOW) {
            accelBuffer.remove(0);
        }

        if (accelBuffer.size() > 25) {
            double sum = 0, sum2 = 0;
            for (double[] o : accelBuffer) { sum += o[1]; sum2 += o[1] * o[1]; }
            double n = accelBuffer.size();
            double mean = sum / n;
            double std = Math.sqrt(Math.max(0, sum2 / n - mean * mean));
            peakTh = Math.max(0.8, Math.max(restNoise, mean + 0.5 * std));
        }

        if (accelBuffer.size() >= 2) {
            double prev = accelBuffer.get(accelBuffer.size() - 2)[1];
            if (lin > peakTh && lin > prev && t - lastPeakAt > PEAK_REFRACTORY) {
                long old = lastPeakAt;
                long gap = t - old;
                lastPeakAt = t;
                everPeaked = true;
                if (old > 0 && gap > 2000) stepIntervals.clear();
                if (old > 0 && gap >= 250 && gap < 1500) {
                    stepIntervals.add(gap);
                    if (stepIntervals.size() > 5) stepIntervals.remove(0);
                    List<Long> sorted = new ArrayList<>(stepIntervals);
                    Collections.sort(sorted);
                    long med = sorted.get(sorted.size() / 2);
                    if (med > 0) {
                        cadence = 60000.0 / med;
                        cadenceAt = t;
                        if (phase == Phase.RUN && !judging) {
                            double sp = Double.isNaN(smooth) ? 0 : smooth;
                            rampSamples.add(new double[]{cadence, sp, t});
                        }
                    }
                }
            }
        }
    }

    public void onLocation(long t, double speed) {
        onLocation(t, Double.NaN, Double.NaN, speed);
    }

    public void onLocation(long t, double lat, double lon, double speed) {
        lastFixAt = t;
        if (!Double.isNaN(lat) && !Double.isNaN(lon) && phase == Phase.RUN) {
            if (!Double.isNaN(lastTrackLat)) {
                double d = haversine(lastTrackLat, lastTrackLon, lat, lon);
                if (d > 0.3 && d < 50) distanceMeters += d;
            }
            if (t - lastTrackAt >= 900) {
                double cad = (Double.isNaN(cadence) || t - cadenceAt > 3000) ? Double.NaN : cadence;
                track.add(new TrackPoint(lat, lon, speed, cad, t));
                lastTrackLat = lat; lastTrackLon = lon; lastTrackAt = t;
            }
        }
        if (Double.isNaN(speed) || speed < 0) return;
        long gap = lastSpeedAt == 0 ? Long.MAX_VALUE : t - lastSpeedAt;
        smooth = (Double.isNaN(smooth) || gap > 5000) ? speed : SPEED_ALPHA * speed + (1 - SPEED_ALPHA) * smooth;
        lastSpeedAt = t;
    }

    /* ------------------------- 校准 ------------------------- */

    private void finalizeRest() {
        if (restSamples.size() < 10) { log("静止校准样本不足，沿用默认噪声阈值", "warn"); return; }
        double sum = 0, sum2 = 0;
        for (double v : restSamples) { sum += v; sum2 += v * v; }
        double n = restSamples.size();
        double mean = sum / n;
        double std = Math.sqrt(Math.max(0, sum2 / n - mean * mean));
        restNoise = Math.max(0.08, std * 3);
        log(String.format(Locale.US, "静止校准：σ=%.3f，噪声阈值=%.3f", std, restNoise), "ok");
        if (std > 0.8) log("静止校准噪声偏大，可能没有站定；步频阈值会偏宽松", "warn");
    }

    private void finalizeWarmup() {
        long t = now();
        List<double[]> recent = new ArrayList<>();
        for (double[] s : rampSamples) {
            if (t - (long) s[2] <= cfg.startupSec * 1000L + 2000) recent.add(s);
        }
        double spSum = 0;
        int spN = 0;
        for (double[] s : recent) if (s[1] > 0.8) { spSum += s[1]; spN++; }
        if (spN >= 2) baselineSpeed = spSum / spN;
        else if (!Double.isNaN(smooth) && smooth > 0.5) baselineSpeed = smooth;
        else baselineSpeed = 2.5;

        if (recent.size() >= 2) {
            double c = 0;
            for (double[] s : recent) c += s[0];
            baselineCadence = c / recent.size();
        } else if (!Double.isNaN(cadence)) {
            baselineCadence = cadence;
        } else {
            baselineCadence = 160;
        }

        if (recent.size() < 2) log("起步校准数据不足，使用当前值/默认基线", "warn");
        log(String.format(Locale.US, "起步校准完成：基线 %.2f m/s / %.0f 步/分",
                baselineSpeed, baselineCadence), "ok");
    }

    /* ------------------------- 判定 ------------------------- */

    private void judge(long t) {
        if (phase != Phase.RUN || !judging || cfg == null) return;
        if (Double.isNaN(baselineSpeed) || Double.isNaN(baselineCadence)
                || baselineSpeed <= 0 || baselineCadence <= 0) return;

        boolean hasSpeed = !Double.isNaN(smooth) && (t - lastSpeedAt) < 5000;
        boolean hasCadence = !Double.isNaN(cadence) && (t - cadenceAt) < 3000;
        boolean hasMotion = (t - motionAt) < 2000;

        if (!hasSpeed && !hasCadence && !hasMotion) {
            if (!blind) {
                blind = true;
                log("传感器无数据，输出归零", "err");
                cue("fault", null);
                sync();
            }
            return;
        }
        if (blind) {
            blind = false;
            state = State.RUN;
            log("传感器恢复，输出保持归零", "ok");
            sync();
        }

        long lastPeakAgo = everPeaked ? t - lastPeakAt : Long.MAX_VALUE / 4;
        boolean peakMoving = hasMotion && lastPeakAgo < 1200;

        boolean treadmillNow = hasSpeed && hasCadence && smooth < 0.6 && cadence > 110;
        if (treadmillNow && !treadmill) log("检测到原地跑/跑步机：本局忽略 GPS 速度，改用步频判定", "warn");
        treadmill = treadmillNow;
        boolean useSpeed = hasSpeed && !treadmill;

        if (!hasSpeed && !everPeaked && !warnedNoPeak) {
            warnedNoPeak = true;
            log("没有速度数据、也检测不到步频，本局无法判定（输出保持 0）", "err");
        }

        if (state != State.STOP) {
            boolean speedStopped = useSpeed && smooth < 0.5
                    && (!hasMotion || !everPeaked || lastPeakAgo > 1500);
            boolean accelStopped = !useSpeed && everPeaked && hasMotion && lastPeakAgo > 3000;
            if (speedStopped || accelStopped) {
                if (stopSince == 0) stopSince = t;
                if (t - stopSince > 3000) { stopSince = 0; applyState(State.STOP); }
            } else {
                stopSince = 0;
            }
        } else {
            boolean speedMoving = useSpeed && smooth > 0.6;
            if (peakMoving || speedMoving) {
                if (moveSince == 0) moveSince = t;
                if (t - moveSince > 2000) { moveSince = 0; applyState(State.RUN); }
            } else {
                moveSince = 0;
            }
        }

        if (state != State.STOP) {
            double sr = useSpeed ? smooth / baselineSpeed : Double.NaN;
            double cr = hasCadence ? cadence / baselineCadence : Double.NaN;
            boolean hasSr = !Double.isNaN(sr), hasCr = !Double.isNaN(cr);
            boolean below;
            if (hasSr && hasCr) below = sr < speedTh && cr < cadenceTh;
            else if (hasCr) below = cr < cadenceTh;
            else if (hasSr) below = sr < speedTh;
            else below = false;

            if (below) {
                if (decelSince == 0) decelSince = t;
                if (t - decelSince > 2000) { decelSince = 0; applyState(State.DECEL); }
            } else {
                decelSince = 0;
                if (state == State.DECEL) {
                    boolean up = (hasSr && sr > speedTh * 1.05) || (hasCr && cr > cadenceTh * 1.05);
                    if (up) {
                        if (recoverSince == 0) recoverSince = t;
                        if (t - recoverSince > 1500) { recoverSince = 0; applyState(State.RUN); }
                    } else {
                        recoverSince = 0;
                    }
                }
            }
        }
    }

    private void cue(String key, String text) { listener.onCue(key, text); }
    private void log(String m, String k) { listener.onLog(m, k); }

    private static double haversine(double lat1, double lon1, double lat2, double lon2) {
        double R = 6371000, rad = Math.PI / 180;
        double dLat = (lat2 - lat1) * rad, dLon = (lon2 - lon1) * rad;
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1 * rad) * Math.cos(lat2 * rad)
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    public double avgSpeed() { return speedN == 0 ? Double.NaN : speedSum / speedN; }
    public double avgCad() { return cadN == 0 ? Double.NaN : cadSum / cadN; }
}
