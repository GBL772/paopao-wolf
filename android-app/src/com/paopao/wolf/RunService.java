package com.paopao.wolf;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * 前台服务：BLE、传感器、定位、TTS 和判定循环。
 * 流程：就位 → 静止校准 → 等待起跑（Activity 按钮）→ 起步校准 → 正式跑步 → 结束。
 */
public class RunService extends Service implements Engine.Listener, CoyoteBle.Listener {

    public static final String ACTION_CONNECT = "com.paopao.wolf.CONNECT";
    public static final String ACTION_START = "com.paopao.wolf.START";
    public static final String ACTION_STOP = "com.paopao.wolf.STOP";
    public static final String ACTION_DISCONNECT = "com.paopao.wolf.DISCONNECT";

    public static final String E_READY = "ready", E_REST = "rest", E_STARTUP = "startup";
    public static final String E_RUN = "runMin", E_A = "A", E_B = "B", E_MAX = "max";
    public static final String E_STH = "speedTh", E_CTH = "cadenceTh", E_FAT = "fatigue";
    public static final String E_WAVE_A = "waveA", E_WAVE_B = "waveB";
    public static final String E_RANDOM = "random", E_RLOW = "randLow", E_RHIGH = "randHigh",
            E_RATIO = "decelRatio";
    public static final String E_JUDGE = "judgeMode", E_PEN = "penaltyMode";

    private static final String CH = "paopao_run";
    private static final int NID = 7;

    public static class Snapshot {
        public boolean running, connected, blind, random, judging;
        public String phase = "待机", state = "—", device = "", reason = "";
        public int output, battery = -1, decel, stop;
        public long leftMs, totalMs, runMs;
        public double speed = Double.NaN, cadence = Double.NaN, speedTh, cadenceTh;
        public double distance, avgSpeed = Double.NaN, avgCad = Double.NaN;
        public boolean timedOut;
        public int endAttempts, stopLevel, decelLevel, judgeMode, penaltyMode;
        public long penaltyLeftMs;
        public long overtimeMs;
        public java.util.List<Engine.TrackPoint> track;
        public String logText = "";
    }

    private final IBinder binder = new LocalBinder();
    public class LocalBinder extends Binder {
        public RunService get() { return RunService.this; }
    }

    private Engine engine;
    private CoyoteBle ble;
    private SensorHub sensors;
    private Cues cues;
    private PowerManager.WakeLock wake;
    private LocationManager lm;
    private LocationListener locListener;
    private Location lastLoc;
    private boolean locStarted;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private boolean running;
    private long lastNotifAt;
    private String lastReason = "";
    private Wave waveA = Wave.byIndex(7);
    private Wave waveB = Wave.byIndex(2);

    private final ArrayDeque<String> logs = new ArrayDeque<>();

    private final Runnable tickRun = new Runnable() {
        @Override public void run() {
            if (!running) return;
            engine.tick(SystemClock.elapsedRealtime());
            long now = SystemClock.elapsedRealtime();
            if (now - lastNotifAt > 1000) {
                lastNotifAt = now;
                updateNotification();
            }
            ticker.postDelayed(this, 250);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        engine = new Engine(this);
        ble = new CoyoteBle(this, this);
        sensors = new SensorHub(this, engine);
        cues = new Cues(this);
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent != null ? intent.getAction() : null;
        if (ACTION_START.equals(a)) {
            startFg();
            startSession(intent);
        } else if (ACTION_CONNECT.equals(a)) {
            startFg();
            connectDevice();
        } else if (ACTION_STOP.equals(a)) {
            endSession("通知栏结束");
        } else if (ACTION_DISCONNECT.equals(a)) {
            if (running) {
                endSession("断开设备");
            } else {
                ble.disconnect();
                stopFgIfIdle();
                ui.postDelayed(() -> { if (!running) stopSelf(); }, 3000);
            }
        } else {
            startFg();
        }
        return START_NOT_STICKY;
    }

    /* ------------------------- 前台 / 通知 ------------------------- */

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CH, "跑步控制", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        ch.enableVibration(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stop = new Intent(this, RunService.class).setAction(ACTION_STOP);
        PendingIntent spi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title, text;
        if (running) {
            long left = engine.remainingMs();
            boolean strictOver = engine.timedOut && engine.config() != null && engine.config().judgeMode == 1;
            String out = engine.timedOut && !strictOver ? "输出 0"
                    : (engine.randomMode ? "输出 —" : "输出 " + engine.lastOutput());
            title = (engine.phase == Engine.Phase.HOLD ? "等待起跑 · " : "跑步中 · ")
                    + engine.phaseName() + " · " + out;
            text = engine.phase == Engine.Phase.HOLD
                    ? "回到 App 点开始跑步"
                    : engine.timedOut
                    ? "计时结束 · 继续记录 · 点结束结算"
                    : "剩余 " + fmt(left) + " · " + engine.stateName()
                    + (Double.isNaN(engine.smooth) ? "" : String.format(Locale.US, " · %.1f m/s", engine.smooth));
        } else if (ble != null && ble.isConnected()) {
            title = "DG-LAB 已连接 · 待机";
            text = "回到 App 开始校准";
        } else {
            title = "跑跑小狼 · 待机";
            text = lastReason.isEmpty() ? "未连接设备" : ("已结束：" + lastReason);
        }

        return new Notification.Builder(this, CH)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "结束", pi)
                .build();
    }

    private void startFg() {
        Notification n = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                boolean hasBt = Build.VERSION.SDK_INT < 31
                        || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
                boolean hasLoc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                int types = 0;
                if (hasBt) types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
                if (hasLoc) types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
                if (types != 0) startForeground(NID, n, types);
                else startForeground(NID, n);
            } else {
                startForeground(NID, n);
            }
        } catch (Exception e) {
            try {
                startForeground(NID, n);
            } catch (Exception e2) {
                log("前台服务启动失败（缺少蓝牙/定位权限）：" + e2, "err");
                stopSelf();
            }
        }
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.notify(NID, buildNotification()); } catch (Exception ignored) {}
        }
    }

    private void stopFgIfIdle() {
        if (!running) {
            try { stopForeground(true); } catch (Exception ignored) {}
        }
    }

    /* ------------------------- 会话 ------------------------- */

    private void startSession(Intent it) {
        if (running) return;
        Engine.Config c = new Engine.Config();
        c.readySec = it.getIntExtra(E_READY, 8);
        c.restSec = it.getIntExtra(E_REST, 10);
        c.startupSec = it.getIntExtra(E_STARTUP, 20);
        c.runMin = it.getIntExtra(E_RUN, 5);
        c.max = it.getIntExtra(E_MAX, 60);
        c.A = Math.min(it.getIntExtra(E_A, 20), c.max);
        c.B = Math.min(it.getIntExtra(E_B, 10), c.max);
        c.speedTh = it.getFloatExtra(E_STH, 0.85f);
        c.cadenceTh = it.getFloatExtra(E_CTH, 0.90f);
        c.fatigue = it.getFloatExtra(E_FAT, 0.015f);
        c.random = it.getBooleanExtra(E_RANDOM, false);
        c.randLow = it.getIntExtra(E_RLOW, 10);
        c.randHigh = it.getIntExtra(E_RHIGH, 40);
        c.decelRatio = it.getIntExtra(E_RATIO, 50);
        c.judgeMode = "strict".equals(it.getStringExtra(E_JUDGE)) ? 1 : 0;
        String pen = it.getStringExtra(E_PEN);
        c.penaltyMode = "on".equals(pen) ? 1 : "hell".equals(pen) ? 2 : 0;
        engine.setConfig(c);
        waveA = Wave.byIndex(it.getIntExtra(E_WAVE_A, 7));
        waveB = Wave.byIndex(it.getIntExtra(E_WAVE_B, 2));

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "paopao:run");
            wake.setReferenceCounted(false);
            wake.acquire(6 * 60 * 60 * 1000L);
        }
        sensors.start();
        startLocation();

        lastReason = "";
        running = true;
        log(String.format(Locale.US,
                "会话开始：就位%d 静止%d 起步%d 跑步%d分钟，%s，停止=%d 减速=%d 上限=%d",
                c.readySec, c.restSec, c.startupSec, c.runMin,
                c.random ? "随机" + c.randLow + "-" + c.randHigh + " 减速" + c.decelRatio + "%"
                        : "固定",
                c.A, c.B, c.max), "ok");
        log("模式：判定=" + (c.judgeMode == 1 ? "严格" : "一般")
                + "，结束惩罚=" + (c.penaltyMode == 2 ? "地狱" : c.penaltyMode == 1 ? "开启" : "关闭"), "ok");
        log("波形：停止=" + waveA.name + "，减速=" + waveB.name, "ok");
        if (ble.isConnected()) {
            ble.setLimits(c.max, c.max);
            ble.setWave(waveA.frames);
        } else {
            log("未连接设备，仅记录（不会输出）", "warn");
        }
        engine.start(SystemClock.elapsedRealtime());
        ticker.removeCallbacks(tickRun);
        ticker.post(tickRun);
        updateNotification();
    }

    public void beginRun() {
        if (engine.phase != Engine.Phase.HOLD) return;
        engine.beginRun(SystemClock.elapsedRealtime());
        updateNotification();
    }

    public void resetToIdle() {
        if (running) return;
        engine.reset();
        lastReason = "";
        try { stopForeground(true); } catch (Exception ignored) {}
        updateNotification();
    }

    private void endSession(String reason) {
        if (!running) return;
        engine.finish(reason);
    }

    public void stopSession() { endSession("手动结束"); }

    public void markEndAttempt() { if (engine != null) engine.markEndAttempt(); }
    public void applyPenalty(int level, long ms, boolean stopKind) { if (engine != null) engine.applyPenalty(level, ms, stopKind); }
    public void clearPenalty() { if (engine != null) engine.clearPenalty(); }
    public void finishNow(String reason) { endSession(reason); }

    @Override public void onHold() {
        log("静止校准完成，等待起跑", "ok");
        updateNotification();
    }

    @Override public void onFinish(String reason) {
        if (!running) return;
        running = false;
        ticker.removeCallbacks(tickRun);
        lastReason = reason;
        sensors.stop();
        stopLocation();
        if (wake != null) {
            try { wake.release(); } catch (Exception ignored) {}
            wake = null;
        }
        if (ble.isConnected()) ble.stopOutput();
        cues.play("end", "本次跑步结束。" + reason + "。输出已关闭。");
        updateNotification();
        log("会话结束：" + reason, "ok");

        ui.postDelayed(() -> {
            ble.disconnect();
            try { stopForeground(true); } catch (Exception ignored) {}
            stopFgIfIdle();
        }, 900);
        ui.postDelayed(() -> { if (!running) stopSelf(); }, 60000);
    }

    /* ------------------------- 设备 ------------------------- */

    private void connectDevice() {
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
            log("缺少蓝牙扫描权限，请回到 App 授权", "err");
            return;
        }
        ble.scan();
        updateNotification();
    }

    public void testLevel(int v, int waveIndex) {
        if (!ble.isConnected()) { log("请先连接设备", "warn"); return; }
        Wave w = Wave.byIndex(waveIndex);
        ble.setWave(w.frames);
        ble.setStrength(v);
        log("试输出 " + v + "，波形 " + w.name + "，持续 3 秒", "out");
        ui.postDelayed(() -> { if (!running) ble.setStrength(0); }, 3000);
    }

    public void requestDisconnect() {
        if (running) {
            endSession("手动断开");
        } else {
            ble.disconnect();
            ui.postDelayed(this::stopFgIfIdle, 300);
            ui.postDelayed(() -> { if (!running) stopSelf(); }, 3000);
        }
    }

    /* ------------------------- 定位 ------------------------- */

    private void startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            log("没有定位权限，改用纯步频", "warn");
            return;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null) return;
        locListener = new LocationListener() {
            @Override public void onLocationChanged(Location loc) {
                double v;
                if (loc.hasSpeed()) {
                    v = loc.getSpeed();
                } else if (lastLoc != null) {
                    double d = lastLoc.distanceTo(loc);
                    long dt = loc.getTime() - lastLoc.getTime();
                    v = dt > 0 ? d / (dt / 1000.0) : 0;
                } else {
                    v = 0;
                }
                lastLoc = loc;
                engine.onLocation(SystemClock.elapsedRealtime(), loc.getLatitude(), loc.getLongitude(), v);
            }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
        };
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, locListener, Looper.getMainLooper());
            locStarted = true;
        } catch (Exception e) {
            log("定位启动失败：" + e.getMessage(), "warn");
        }
    }

    private void stopLocation() {
        if (lm != null && locListener != null && locStarted) {
            try { lm.removeUpdates(locListener); } catch (Exception ignored) {}
        }
        locStarted = false;
        lastLoc = null;
    }

    /* ------------------------- Engine.Listener ------------------------- */

    @Override public void onOutput(int level) {
        if (!ble.isConnected()) {
            if (level > 0) log("未连接设备，忽略输出 " + level, "warn");
            return;
        }
        if (level <= 0) { ble.setStrength(0); return; }
        Wave w = (engine.state == Engine.State.STOP || engine.penaltyIsStop()) ? waveA : waveB;
        ble.setWave(w.frames);
        ble.setStrength(level);
    }

    @Override public void onCue(String key, String text) {
        cues.play(key, text);
    }

    @Override public void onLog(String msg, String kind) {
        log(msg, kind);
    }

    /* ------------------------- CoyoteBle.Listener ------------------------- */

    @Override public void onBleConnected(final String name) {
        ui.post(() -> {
            log("设备已连接：" + name, "ok");
            int cap = engine.config() != null ? engine.config().max : 60;
            ble.setLimits(cap, cap);
            ble.setWave(waveA.frames);
            updateNotification();
        });
    }

    @Override public void onBleDisconnected() {
        ui.post(() -> {
            log("设备连接断开", "err");
            if (running) {
                engine.fail("设备断连");
                cues.play("devoff", null);
                endSession("设备断连");
            }
            updateNotification();
        });
    }

    @Override public void onBleBattery(final int pct) {
        ui.post(() -> {
            log("设备电量 " + pct + "%", "ok");
            updateNotification();
        });
    }

    @Override public void onBleError(final String msg) {
        ui.post(() -> {
            log(msg, "err");
            if (running) {
                engine.fail(msg);
                endSession(msg);
            }
        });
    }

    @Override public void onBleLog(final String msg, final String kind) {
        ui.post(() -> log(msg, kind));
    }

    @Override public void onScanResults(java.util.List<CoyoteBle.DeviceEntry> devices) {
        // 结果由 Activity 通过 scanResults() 拉取
    }

    public java.util.List<CoyoteBle.DeviceEntry> scanResults() {
        return ble != null ? ble.getScanResults() : new java.util.ArrayList<>();
    }

    public void connectTo(String address) {
        if (ble != null) ble.connect(address);
    }

    /* ------------------------- 快照 / 清理 ------------------------- */

    public Snapshot snapshot() {
        Snapshot s = new Snapshot();
        s.running = running;
        s.connected = ble.isConnected();
        s.device = ble.getName();
        s.battery = ble.getBattery();
        s.phase = engine.phaseName();
        s.state = engine.stateName();
        s.output = engine.lastOutput();
        s.leftMs = engine.remainingMs();
        s.totalMs = engine.phaseTotalMs();
        s.runMs = engine.runElapsedMs();
        s.speed = engine.smooth;
        s.cadence = engine.cadence;
        s.speedTh = engine.speedTh;
        s.cadenceTh = engine.cadenceTh;
        s.decel = engine.decelCount;
        s.stop = engine.stopCount;
        s.blind = engine.blind;
        s.random = engine.randomMode;
        s.judging = engine.judging;
        s.timedOut = engine.timedOut;
        s.endAttempts = engine.endAttempts;
        s.stopLevel = engine.stopLevel();
        s.decelLevel = engine.decelLevel();
        s.judgeMode = engine.config() != null ? engine.config().judgeMode : 0;
        s.penaltyMode = engine.config() != null ? engine.config().penaltyMode : 0;
        s.overtimeMs = engine.overtimeMs();
        s.penaltyLeftMs = engine.penaltyLeftMs();
        s.distance = engine.distanceMeters;
        s.avgSpeed = engine.avgSpeed();
        s.avgCad = engine.avgCad();
        s.track = engine.trackPoints();
        s.reason = lastReason;
        StringBuilder sb = new StringBuilder();
        for (String line : logs) sb.append(line).append('\n');
        s.logText = sb.toString();
        return s;
    }

    private void log(String msg, String kind) {
        long t = System.currentTimeMillis();
        String line = String.format(Locale.US, "[%02d:%02d:%02d] %s",
                (t / 3600000) % 24, (t / 60000) % 60, (t / 1000) % 60, msg);
        logs.addLast(line);
        while (logs.size() > 200) logs.removeFirst();
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    @Override public boolean onUnbind(Intent intent) {
        if (!running && (ble == null || !ble.isConnected())) {
            try { stopForeground(true); } catch (Exception ignored) {}
            stopSelf();
        }
        return false;
    }

    @Override public void onDestroy() {
        running = false;
        ticker.removeCallbacks(tickRun);
        if (wake != null) { try { wake.release(); } catch (Exception ignored) {} wake = null; }
        sensors.stop();
        stopLocation();
        ble.disconnect();
        cues.shutdown();
        super.onDestroy();
    }
}
