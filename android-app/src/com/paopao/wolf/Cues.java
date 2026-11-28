package com.paopao.wolf;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/** 语音 + 震动提示。 */
public class Cues {

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private String pending;
    private final Vibrator vib;

    public Cues(Context c) {
        tts = new TextToSpeech(c, status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                int r = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.CHINA);
                }
                tts.setSpeechRate(1.08f);
                ttsReady = true;
                if (pending != null) {
                    String p = pending; pending = null;
                    try { tts.speak(p, TextToSpeech.QUEUE_FLUSH, null, "pp"); } catch (Exception ignored) {}
                }
            }
        });
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            vib = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            vib = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        }
    }

    public void say(String text) {
        if (text == null || text.isEmpty()) return;
        if (!ttsReady || tts == null) { pending = text; return; }
        try {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pp");
        } catch (Exception ignored) {}
    }

    public void vibrate(long[] pattern) {
        if (vib == null || !vib.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                vib.vibrate(pattern, -1);
            }
        } catch (Exception ignored) {}
    }

    public void shutdown() {
        ttsReady = false;
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {}
            tts = null;
        }
    }

    /* 与 Engine 的 cue key 对应 */
    public void play(String key, String text) {
        switch (key) {
            case "ready":
                say("请把手机放好，站定，即将开始校准");
                vibrate(new long[]{200, 100, 200});
                break;
            case "rest":
                say("开始静止校准，请站好不要动");
                vibrate(new long[]{300, 120, 300});
                break;
            case "walk":
                say("静止校准完成，现在开始走动");
                vibrate(new long[]{120, 80, 120, 80, 120});
                break;
            case "ramp":
                say("走动完成，请加速到跑步配速");
                vibrate(new long[]{120, 80, 120, 80, 120, 80, 120});
                break;
            case "run":
                say("开始跑步，前几秒自动完成起步校准");
                vibrate(new long[]{500, 150, 500});
                break;
            case "hold":
                say("静止校准完成，站定，准备起跑");
                vibrate(new long[]{300, 120, 300});
                break;
            case "warmupDone":
                say("起步校准完成，开始正式跑步");
                vibrate(new long[]{200, 100, 200, 100, 200});
                break;
            case "half":
                say("已经完成一半");
                vibrate(new long[]{200, 100, 200});
                break;
            case "last":
                say("还剩一分钟");
                vibrate(new long[]{200, 100, 200, 100, 200});
                break;
            case "fault":
                say(text != null ? text : "传感器异常，输出已归零");
                vibrate(new long[]{500, 150, 500, 150, 500});
                break;
            case "devoff":
                say("设备已断开，输出已归零");
                vibrate(new long[]{500, 150, 500, 150, 500});
                break;
            case "stopvib":
                vibrate(new long[]{120, 60, 120, 60, 120});
                break;
            case "end":
                say(text != null ? text : "本次跑步结束，输出已关闭");
                vibrate(new long[]{700, 200, 700, 200, 700});
                break;
            default:
                if (text != null) say(text);
                break;
        }
    }
}
