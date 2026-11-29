package com.paopao.wolf;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelUuid;
import android.os.SystemClock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DG-LAB Coyote V3 的原生 BLE 实现，按 DG-LAB 公开的 B0/BF 包格式。
 * 不依赖浏览器，前台服务里 100ms 一包，息屏也不停。
 */
public class CoyoteBle {

    public interface Listener {
        void onBleConnected(String name);
        void onBleDisconnected();
        void onBleBattery(int pct);
        void onBleError(String msg);
        void onBleLog(String msg, String kind);
        void onScanResults(List<DeviceEntry> devices);
    }

    public static class DeviceEntry {
        public final String name, address;
        public final int rssi;
        public final boolean likely;
        public DeviceEntry(String name, String address, int rssi, boolean likely) {
            this.name = name; this.address = address; this.rssi = rssi; this.likely = likely;
        }
    }

    private static final UUID SVC = UUID.fromString("0000180c-0000-1000-8000-00805f9b34fb");
    private static final UUID WRITE = UUID.fromString("0000150a-0000-1000-8000-00805f9b34fb");
    private static final UUID NOTIFY = UUID.fromString("0000150b-0000-1000-8000-00805f9b34fb");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final UUID BATT_SVC = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID BATT_CHR = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");

    // 只认 Coyote 3.0 的名字前缀；V2 的协议不同，连上也控不了
    private static final String[] PREFIXES = {"47L121"};
    private static final String[] OTHER_PREFIXES = {"47L120", "D-LAB ESTIM", "47L124", "47L127"};

    private final Context ctx;
    private final Listener listener;
    private final HandlerThread thread;
    private final Handler handler;

    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar, notifyChar, battChar;

    private volatile boolean connected;
    private String name = "";
    private int battery = -1;
    private boolean warnedOther = false;
    private final Map<String, DeviceEntry> found = new LinkedHashMap<>();
    private boolean autoConnecting = false;

    private int strA = 0, strB = 0;
    private int pendingMode = 0;
    private volatile int seq = 0;
    private volatile boolean awaitingAck = false;
    private long ackAt = 0;
    private final ArrayDeque<byte[]> controlQueue = new ArrayDeque<>();

    private void enqueueControl(byte[] p) {
        synchronized (controlQueue) {
            if (controlQueue.size() > 4) controlQueue.pollFirst();
            controlQueue.addLast(p);
        }
    }

    private byte[] peekControl() {
        synchronized (controlQueue) { return controlQueue.peekFirst(); }
    }

    private void dropControl() {
        synchronized (controlQueue) { controlQueue.pollFirst(); }
    }

    private boolean loopRunning = false;
    private int writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
    private volatile int[][] pendingWave = null;
    private int[][] waveFrames = {{120, 100}};
    private int waveCursor = 0;
    private final Runnable ticker = new Runnable() {
        @Override public void run() { tick(); }
    };

    private final Runnable scanTimeout = new Runnable() {
        @Override public void run() {
            stopScan();
            listener.onBleLog("扫描超时：没找到 DG-LAB 设备", "warn");
        }
    };

    public CoyoteBle(Context c, Listener l) {
        this.ctx = c.getApplicationContext();
        this.listener = l;
        thread = new HandlerThread("coyote-ble");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    public boolean isConnected() { return connected; }
    public String getName() { return name; }
    public int getBattery() { return battery; }

    /* ------------------------- 扫描 ------------------------- */

    @SuppressLint("MissingPermission")
    public void scan() {
        stopScan();
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null) { listener.onBleError("本机没有蓝牙适配器"); return; }
        if (!adapter.isEnabled()) { listener.onBleError("蓝牙未开启，请先打开蓝牙"); return; }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) { listener.onBleError("BLE 扫描不可用"); return; }
        try {
            warnedOther = false;
            found.clear();
            autoConnecting = false;
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build();
            scanner.startScan(null, settings, scanCb);
            listener.onBleLog("正在扫描 DG-LAB…", "ok");
            handler.removeCallbacks(scanTimeout);
            handler.postDelayed(scanTimeout, 20000);
        } catch (SecurityException e) {
            listener.onBleError("缺少蓝牙扫描权限");
        } catch (Exception e) {
            listener.onBleError("扫描失败：" + e.getMessage());
        }
    }

    @SuppressLint("MissingPermission")
    private void stopScan() {
        try {
            if (scanner != null) scanner.stopScan(scanCb);
        } catch (Exception ignored) {}
    }

    private final ScanCallback scanCb = new ScanCallback() {
        @SuppressLint("MissingPermission")
        @Override public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice d = result.getDevice();
            String n = null;
            try { n = d.getName(); } catch (SecurityException ignored) {}
            if (n == null && result.getScanRecord() != null) n = result.getScanRecord().getDeviceName();
            String addr = "";
            try { addr = d.getAddress(); } catch (SecurityException ignored) {}
            boolean hasSvc = false;
            try {
                hasSvc = result.getScanRecord() != null
                        && result.getScanRecord().getServiceUuids() != null
                        && result.getScanRecord().getServiceUuids().contains(new ParcelUuid(SVC));
            } catch (Exception ignored) {}
            boolean likely = hasSvc || (n != null && n.startsWith("47L121"));
            if (!addr.isEmpty()) {
                found.put(addr, new DeviceEntry(n != null ? n : "", addr, result.getRssi(), likely));
                listener.onScanResults(getScanResults());
            }
            if (likely && !autoConnecting && !connected) {
                autoConnecting = true;
                stopScan();
                handler.removeCallbacks(scanTimeout);
                listener.onBleLog("找到 DG-LAB：" + (n != null ? n : addr) + "，正在连接…", "ok");
                connect(d);
                return;
            }
            if (!warnedOther && n != null) {
                for (String p : OTHER_PREFIXES) {
                    if (n.startsWith(p)) {
                        warnedOther = true;
                        listener.onBleLog("检测到 " + n + "：不是 Coyote 3.0（47L121）", "warn");
                        break;
                    }
                }
            }
        }
        @Override public void onScanFailed(int errorCode) {
            listener.onBleError("扫描失败：" + errorCode);
        }
    };

    /* ------------------------- 连接 ------------------------- */

    @SuppressLint("MissingPermission")
    public void connect(BluetoothDevice device) {
        try {
            closeGatt();
            gatt = device.connectGatt(ctx, false, gattCb, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) listener.onBleError("connectGatt 返回空，请重试");
        } catch (SecurityException e) {
            listener.onBleError("缺少蓝牙连接权限");
        } catch (Exception e) {
            listener.onBleError("连接失败：" + e.getMessage());
        }
    }

    public List<DeviceEntry> getScanResults() {
        List<DeviceEntry> list = new ArrayList<>(found.values());
        Collections.sort(list, (a, b) -> {
            if (a.likely != b.likely) return a.likely ? -1 : 1;
            return Integer.compare(b.rssi, a.rssi);
        });
        return list;
    }

    @SuppressLint("MissingPermission")
    public void connect(String address) {
        try {
            BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm != null ? bm.getAdapter() : null;
            if (ad == null) { listener.onBleError("本机没有蓝牙适配器"); return; }
            autoConnecting = true;
            connect(ad.getRemoteDevice(address));
        } catch (Exception e) {
            listener.onBleError("连接失败：" + e.getMessage());
        }
    }

    private final BluetoothGattCallback gattCb = new BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                listener.onBleLog("BLE 已连接，发现服务…", "ok");
                try { g.discoverServices(); } catch (SecurityException ignored) {}
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                boolean was = connected;
                if (!was) listener.onBleError("连接失败或已断开（状态码 " + status + "）");
                connected = false;
                autoConnecting = false;
                loopRunning = false;
                closeGatt();
                if (was) listener.onBleDisconnected();
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) { listener.onBleError("服务发现失败：" + status); return; }
            BluetoothGattService svc = g.getService(SVC);
            if (svc == null) { listener.onBleError("没有找到 Coyote 3.0 服务（本 App 只支持 V3）"); closeGatt(); return; }
            writeChar = svc.getCharacteristic(WRITE);
            notifyChar = svc.getCharacteristic(NOTIFY);
            if (writeChar == null || notifyChar == null) {
                listener.onBleError("DG-LAB 特征值不完整");
                closeGatt();
                return;
            }
            int props = writeChar.getProperties();
            // 官方库优先 no-response；按特征值实际支持的类型来，别硬写 DEFAULT
            writeType = (props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                    ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;

            try {
                g.setCharacteristicNotification(notifyChar, true);
                BluetoothGattDescriptor d = notifyChar.getDescriptor(CCCD);
                if (d != null) {
                    d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    g.writeDescriptor(d);
                }
                BluetoothGattService bs = g.getService(BATT_SVC);
                if (bs != null) {
                    battChar = bs.getCharacteristic(BATT_CHR);
                    if (battChar != null) g.readCharacteristic(battChar);
                }
            } catch (SecurityException ignored) {}

            // 按官方协议：先写 V3 初始化包 50 02 ...，再进 100ms 循环
            enqueueControl(new byte[]{0x50, 0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
            try { g.requestMtu(144); } catch (Exception ignored) {}
            pendingMode = 15;
            strA = 0;
            strB = 0;
            connected = true;
            try {
                String n = g.getDevice().getName();
                name = n != null ? n : "DG-LAB";
            } catch (SecurityException e) {
                name = "DG-LAB";
            }
            listener.onBleConnected(name);
            pendingMode = 0;
            seq = 0;
            awaitingAck = false;
            startLoop();
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch) {
            byte[] v = ch.getValue();
            if (v == null || v.length < 4) return;
            if ((v[0] & 0xFF) != 0xB1) return;
            // 设备回报的 seq 可能在低 4 位，也可能整字节；两种都认
            int lo = v[1] & 0x0F, hi = (v[1] >> 4) & 0x0F;
            if (awaitingAck && (lo == seq || hi == seq)) { awaitingAck = false; seq = 0; }
        }

        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic ch, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS && ch.getValue() != null && ch.getValue().length > 0) {
                battery = ch.getValue()[0] & 0xFF;
                listener.onBleBattery(battery);
            }
        }

        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
        }
    };

    /* ------------------------- 输出 ------------------------- */

    /** 切换波形：由 tick 在 BLE 线程上生效，并触发一次模式重发。 */
    public void setWave(int[][] frames) {
        if (frames != null && frames.length > 0) pendingWave = frames;
    }

    public void setStrength(int v) {
        v = Math.max(0, Math.min(200, v));
        if (v == strA && v == strB) return;
        strA = v;
        strB = v;   // A/B 同步输出
        pendingMode = (pendingMode & 3) | 12;
        if (connected && !loopRunning) startLoop();
    }

    public void setLimits(int limitA, int limitB) {
        enqueueControl(buildBF(limitA, limitB));
    }

    public void stopOutput() {
        strA = 0;
        strB = 0;
        pendingMode = 15;
        synchronized (controlQueue) { controlQueue.clear(); }
        enqueueControl(buildImmediate(0, 0));
        if (connected && !loopRunning) {
            loopRunning = true;
            handler.post(ticker);
        }
    }

    @SuppressLint("MissingPermission")
    public void disconnect() {
        connected = false;
        loopRunning = false;
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(scanTimeout);
        try { stopScan(); } catch (Exception ignored) {}
        closeGatt();
    }

    private void closeGatt() {
        if (gatt != null) {
            try { gatt.disconnect(); } catch (Exception ignored) {}
            try { gatt.close(); } catch (Exception ignored) {}
            gatt = null;
        }
        writeChar = null;
        notifyChar = null;
        battChar = null;
        waveCursor = 0;
    }

    private void startLoop() {
        if (loopRunning) return;
        loopRunning = true;
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, 100);
    }

    private void tick() {
        if (!connected) { loopRunning = false; return; }
        int[][] pw = pendingWave;
        if (pw != null) {
            pendingWave = null;
            waveFrames = pw;
            waveCursor = 0;
            pendingMode = (pendingMode & 3) | 12;
        }
        // 控制包（初始化/BF/急停）优先，发失败就留在队列里下一拍重试
        byte[] pkt = peekControl();
        if (pkt != null) {
            if (writeRaw(pkt)) dropControl();
        } else {
            writeRaw(buildB0());
        }
        handler.postDelayed(ticker, 100);
    }

    @SuppressLint("MissingPermission")
    private boolean writeRaw(byte[] data) {
        if (gatt == null || writeChar == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                return gatt.writeCharacteristic(writeChar, data, writeType)
                        == BluetoothStatusCodes.SUCCESS;
            } else {
                writeChar.setWriteType(writeType);
                writeChar.setValue(data);
                return gatt.writeCharacteristic(writeChar);
            }
        } catch (SecurityException e) {
            listener.onBleError("缺少蓝牙写入权限");
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private byte[] buildB0() {
        byte[] p = new byte[20];
        p[0] = (byte) 0xB0;
        int mode = 0;
        long t = SystemClock.elapsedRealtime();
        if (awaitingAck && t - ackAt > 1000) { awaitingAck = false; seq = 0; }
        if (!awaitingAck && pendingMode != 0) {
            seq = seq >= 15 ? 1 : seq + 1;
            mode = pendingMode;
            awaitingAck = true;
            ackAt = t;
            pendingMode = 0;
        }
        p[1] = (byte) (((seq & 15) << 4) | (mode & 15));
        p[2] = (byte) clamp(strA);
        p[3] = (byte) clamp(strB);
        if (strA > 0) {
            for (int i = 0; i < 4; i++) {
                int[] f = waveFrames[waveCursor % waveFrames.length];
                waveCursor++;
                int freq = Math.max(10, Math.min(240, f[0]));
                int intensity = Math.max(0, Math.min(100, f[1]));
                p[4 + i] = (byte) freq;
                p[8 + i] = (byte) intensity;
                p[12 + i] = (byte) freq;   // B 通道跟随 A
                p[16 + i] = (byte) intensity;
            }
        } else {
            for (int i = 0; i < 4; i++) { p[4 + i] = 0; p[8 + i] = 0; p[12 + i] = 0; p[16 + i] = 0; }
            p[11] = 101;
            p[19] = 101;
        }
        return p;
    }

    private byte[] buildImmediate(int a, int b) {
        byte[] p = new byte[20];
        p[0] = (byte) 0xB0;
        p[1] = 15;
        p[2] = (byte) clamp(a);
        p[3] = (byte) clamp(b);
        for (int i = 4; i < 20; i++) p[i] = 0;
        p[11] = 101;
        p[19] = 101;
        return p;
    }

    private byte[] buildBF(int a, int b) {
        byte[] p = new byte[7];
        p[0] = (byte) 0xBF;
        p[1] = (byte) clamp(a);
        p[2] = (byte) clamp(b);
        p[3] = (byte) 0xA0;
        p[4] = (byte) 0xA0;
        return p;
    }

    private static int clamp(int v) { return Math.max(0, Math.min(200, v)); }
}
