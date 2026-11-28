package com.paopao.wolf;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/** 加速度计 → 线性幅值 → 引擎的峰值/步频检测。 */
public class SensorHub implements SensorEventListener {

    private final SensorManager sm;
    private final Sensor accel;
    private final Engine engine;

    public SensorHub(Context c, Engine e) {
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        accel = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        engine = e;
    }

    public boolean available() { return accel != null; }

    public void start() {
        if (sm != null && accel != null) {
            sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    public void stop() {
        if (sm != null) sm.unregisterListener(this);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        double x = e.values[0], y = e.values[1], z = e.values[2];
        double mag = Math.sqrt(x * x + y * y + z * z);
        double lin = Math.abs(mag - 9.81);
        long ms = e.timestamp / 1000000L;
        engine.onAccel(ms, lin);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
