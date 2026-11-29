package com.paopao.wolf;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int BG = 0xFF131312;
    private static final int SURFACE = 0xFF1A1916;
    private static final int SURFACE2 = 0xFF22201B;
    private static final int TEXT = 0xFFF4EEDF;
    private static final int MUTED = 0xFFA79F8A;
    private static final int FAINT = 0xFF7C7564;
    private static final int LINE = 0xFF2E2B24;
    private static final int LINE2 = 0xFF403C31;
    private static final int GOLD = 0xFFFFE99D;
    private static final int GOLD_SOFT = 0xFFFFF3C4;
    private static final int INK = 0xFF0B0A07;
    private static final int SILVER = 0xFFC9C2B0;

    private static final int REQ_PERM = 10;
    private static final String PLAY = "\u25B6\uFE0E  ";

    private final Handler h = new Handler(Looper.getMainLooper());
    private RunService svc;
    private boolean bound;
    private String currentScreen = "";
    private int aValue = 20, bValue = 10;
    private String mode = "fixed";
    private String judgeMode = "normal", penaltyMode = "off";
    private int sessionStartup = 20;
    private Runnable endTimer;

    private TextView judgeNormal, judgeStrict, penOff, penOn, penHell, modeHint;
    private TextView runNext;
    private FrameLayout endOverlay;
    private TextView endStep, endTitle, endBody, endCount, endCancel, endOk;
    private int endAttempts = 0, endStage = 0;
    private boolean endFlowActive = false;
    private Runnable endCountdown;

    private ScrollView prepScroll;
    private LinearLayout holdView, runView, doneView;

    private TextView connText;
    private View connDot;
    private TextView deviceName, deviceMeta;
    private Button connectBtn, startBtn;
    private TextView startHint;

    private TextView aVal, bVal, capLabel;
    private TextView segFixed, segRandom;
    private LinearLayout fixedBlock, randomBlock;
    private EditText randLow, randHigh;
    private SeekBar ratioBar;
    private TextView ratioVal;

    private LinearLayout settingsHeader, settingsContent;
    private EditText capInput, etReady, etRest, etStartup, etRun;
    private Spinner waveASpinner, waveBSpinner;
    private SeekBar speedBar, cadenceBar, fatigueBar;
    private TextView speedVal, cadenceVal, fatigueVal;

    private LinearLayout logHeader, logBody;
    private ScrollView logScroll;
    private TextView logText, logCount;
    private String lastLog = "";

    private TextView holdHint;

    private TextView phaseText, modeText, countText, stateText, outText, speedText, cadenceText;
    private Button endBtn;
    private TextView runHint;
    private ProgressBar progressBar;

    private TextView doneDist, doneSpeed, doneCad, doneDecel, doneStop, doneReason;
    private RouteView routeView;
    private TextView btnPlay;
    private AlertDialog scanDialog;
    private ValueAnimator playAnimator;
    private TextView metricSpeed, metricCadence;
    private String metric = "speed";
    private int lastTrackSize = -1;
    private long lastTrackT = -1;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            svc = ((RunService.LocalBinder) binder).get();
            bound = true;
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            svc = null;
            bound = false;
        }
    };

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (svc != null) render(svc.snapshot());
            h.postDelayed(this, 300);
        }
    };

    private int dp(float v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private GradientDrawable round(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    private TextView tv(String text, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private LinearLayout card() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(16), dp(16), dp(16), dp(16));
        v.setBackground(round(SURFACE, LINE, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout hrow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private Button primaryBtn(String text, int heightDp) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTypeface(null, Typeface.BOLD);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(16), 0, dp(16), 0);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{-android.R.attr.state_enabled}, round(SURFACE2, LINE, 10));
        bg.addState(new int[]{}, round(GOLD, GOLD, 10));
        b.setBackground(bg);
        b.setTextColor(new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{FAINT, INK}));
        b.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)));
        return b;
    }

    private Button secondaryBtn(String text, int heightDp, int widthDp) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setBackground(round(SURFACE, LINE2, 10));
        b.setTextColor(TEXT);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                widthDp <= 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(widthDp), dp(heightDp)));
        return b;
    }

    private Button textBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setTextColor(GOLD);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(44)));
        return b;
    }

    private EditText numInput(String value, int widthDp) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextSize(14);
        e.setTextColor(TEXT);
        e.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setSingleLine(true);
        e.setPadding(dp(8), 0, dp(8), 0);
        e.setBackground(round(SURFACE2, LINE, 8));
        e.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), dp(44)));
        return e;
    }

    private LinearLayout fieldRow(String label, EditText input, String unit) {
        LinearLayout r = hrow();
        TextView l = tv(label, 12, MUTED, false);
        l.setSingleLine(true);
        r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(input);
        if (unit != null) {
            TextView u = tv(unit, 12, MUTED, false);
            u.setPadding(dp(4), 0, 0, 0);
            r.addView(u);
        }
        return r;
    }

    private LinearLayout sliderField(String label, int min, int max, int progress, String suffix, float scale) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout head = hrow();
        TextView l = tv(label, 12, MUTED, false);
        l.setSingleLine(true);
        TextView val = tv(fmtScale(min + progress, scale) + suffix, 14, TEXT, true);
        head.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(val);
        v.addView(head);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(progress);
        bar.setProgressTintList(ColorStateList.valueOf(GOLD));
        bar.setThumbTintList(ColorStateList.valueOf(GOLD));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(LINE2));
        bar.setPadding(0, 0, 0, 0);
        v.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                val.setText(fmtScale(min + p, scale) + suffix);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        v.setTag(new Object[]{bar, val});
        if (label.startsWith("速度")) speedBar = bar;
        else if (label.startsWith("步频")) cadenceBar = bar;
        else if (label.startsWith("疲劳")) fatigueBar = bar;
        if (label.startsWith("速度")) speedVal = val;
        else if (label.startsWith("步频")) cadenceVal = val;
        else if (label.startsWith("疲劳")) fatigueVal = val;
        return v;
    }

    private void addGroupTitle(LinearLayout parent, String text) {
        TextView t = tv(text, 12, MUTED, false);
        t.setPadding(0, dp(14), 0, dp(8));
        parent.addView(t);
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        buildUi();
        requestPerms();
        showScreen("prep");
    }

    /* ------------------------- 构建界面 ------------------------- */

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        prepScroll = new ScrollView(this);
        prepScroll.setFillViewport(true);
        prepScroll.setBackground(new GridDrawable(this));
        LinearLayout prep = new LinearLayout(this);
        prep.setOrientation(LinearLayout.VERTICAL);
        prep.setPadding(dp(20), dp(16), dp(20), dp(40));
        prepScroll.addView(prep);
        root.addView(prepScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部
        LinearLayout top = hrow();
        TextView brand = tv("跑跑小狼", 18, TEXT, true);
        top.addView(brand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout stateBox = hrow();
        connDot = new View(this);
        connDot.setBackground(round(FAINT, 0, 99));
        stateBox.addView(connDot, new LinearLayout.LayoutParams(dp(6), dp(6)));
        connText = tv("未连接", 12, MUTED, false);
        LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctLp.leftMargin = dp(6);
        stateBox.addView(connText, ctLp);
        top.addView(stateBox);
        prep.addView(top);

        // 设备卡
        LinearLayout deviceCard = card();
        LinearLayout deviceRow = hrow();
        deviceRow.setGravity(Gravity.TOP);
        LinearLayout deviceLeft = new LinearLayout(this);
        deviceLeft.setOrientation(LinearLayout.VERTICAL);
        deviceLeft.addView(tv("设备", 12, MUTED, false));
        deviceName = tv("DG-LAB", 18, TEXT, true);
        deviceName.setPadding(0, dp(6), 0, 0);
        deviceLeft.addView(deviceName);
        deviceMeta = tv("未连接", 12, MUTED, false);
        deviceMeta.setPadding(0, dp(2), 0, 0);
        deviceLeft.addView(deviceMeta);
        deviceRow.addView(deviceLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        connectBtn = secondaryBtn("连接", 44, 0);
        deviceRow.addView(connectBtn);
        deviceCard.addView(deviceRow);
        LinearLayout.LayoutParams topMargin = (LinearLayout.LayoutParams) deviceCard.getLayoutParams();
        topMargin.topMargin = dp(22);
        prep.addView(deviceCard);

        // 模式卡
        LinearLayout modeCard = card();
        modeCard.addView(tv("模式", 12, MUTED, false));

        LinearLayout judgeRow = hrow();
        judgeRow.setPadding(0, dp(10), 0, 0);
        TextView judgeLabel = tv("判定", 13, MUTED, false);
        judgeRow.addView(judgeLabel, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout judgeSeg = segBox();
        judgeNormal = segBtn("一般");
        judgeStrict = segBtn("严格");
        judgeSeg.addView(judgeNormal, new LinearLayout.LayoutParams(0, dp(44), 1f));
        judgeSeg.addView(judgeStrict, new LinearLayout.LayoutParams(0, dp(44), 1f));
        judgeRow.addView(judgeSeg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        modeCard.addView(judgeRow);

        LinearLayout penRow = hrow();
        penRow.setPadding(0, dp(8), 0, 0);
        TextView penLabel = tv("结束惩罚", 13, MUTED, false);
        penRow.addView(penLabel, new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout penSeg = segBox();
        penOff = segBtn("关闭");
        penOn = segBtn("开启");
        penHell = segBtn("地狱");
        penSeg.addView(penOff, new LinearLayout.LayoutParams(0, dp(44), 1f));
        penSeg.addView(penOn, new LinearLayout.LayoutParams(0, dp(44), 1f));
        penSeg.addView(penHell, new LinearLayout.LayoutParams(0, dp(44), 1f));
        penRow.addView(penSeg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        modeCard.addView(penRow);

        modeHint = tv("", 12, MUTED, false);
        modeHint.setPadding(0, dp(10), 0, 0);
        modeHint.setLineSpacing(dp(2), 1f);
        modeCard.addView(modeHint);
        prep.addView(modeCard);

        // 强度卡
        LinearLayout strengthCard = card();
        LinearLayout strengthHead = hrow();
        strengthHead.addView(tv("强度", 12, MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        capLabel = tv("上限 60 ›", 12, MUTED, false);
        capLabel.setPadding(dp(8), dp(12), 0, dp(12));
        strengthHead.addView(capLabel);
        strengthCard.addView(strengthHead);

        // 固定/随机
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(round(SURFACE2, LINE, 8));
        seg.setPadding(dp(2), dp(2), dp(2), dp(2));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.topMargin = dp(8);
        seg.setLayoutParams(segLp);
        segFixed = segBtn("固定");
        segRandom = segBtn("随机");
        seg.addView(segFixed, new LinearLayout.LayoutParams(dp(72), dp(44)));
        seg.addView(segRandom, new LinearLayout.LayoutParams(dp(72), dp(44)));
        strengthCard.addView(seg);

        // 固定两行
        fixedBlock = new LinearLayout(this);
        fixedBlock.setOrientation(LinearLayout.VERTICAL);
        fixedBlock.addView(strengthRow("停下时", true));
        fixedBlock.addView(strengthRow("掉速时", false));
        strengthCard.addView(fixedBlock);

        // 随机块
        randomBlock = new LinearLayout(this);
        randomBlock.setOrientation(LinearLayout.VERTICAL);
        randomBlock.setVisibility(View.GONE);
        TextView rTitle = tv("随机范围", 12, MUTED, false);
        rTitle.setPadding(0, dp(8), 0, dp(4));
        randomBlock.addView(rTitle);
        LinearLayout rangeRow = hrow();
        randLow = numInput("10", 48);
        randHigh = numInput("40", 48);
        LinearLayout lowField = fieldRow("下限", randLow, null);
        LinearLayout highField = fieldRow("上限", randHigh, null);
        rangeRow.addView(lowField, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rangeRow.addView(highField, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        randomBlock.addView(rangeRow);

        LinearLayout ratioHead = hrow();
        ratioHead.setPadding(0, dp(8), 0, 0);
        ratioHead.addView(tv("减速强度", 12, MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ratioVal = tv("50%", 14, TEXT, true);
        ratioHead.addView(ratioVal);
        randomBlock.addView(ratioHead);
        ratioBar = new SeekBar(this);
        ratioBar.setMax(180);
        ratioBar.setProgress(30);
        ratioBar.setProgressTintList(ColorStateList.valueOf(GOLD));
        ratioBar.setThumbTintList(ColorStateList.valueOf(GOLD));
        ratioBar.setProgressBackgroundTintList(ColorStateList.valueOf(LINE2));
        ratioBar.setPadding(0, 0, 0, 0);
        randomBlock.addView(ratioBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        ratioBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                ratioVal.setText((20 + p) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        strengthCard.addView(randomBlock);
        prep.addView(strengthCard);

        // 主按钮
        startBtn = primaryBtn("开始校准", 52);
        startBtn.setEnabled(false);
        prep.addView(startBtn);
        startHint = tv("先连接设备", 12, MUTED, false);
        startHint.setGravity(Gravity.CENTER);
        startHint.setPadding(0, dp(8), 0, dp(18));
        prep.addView(startHint);

        // 设置
        LinearLayout settingsCard = card();
        settingsCard.setPadding(0, 0, 0, 0);
        settingsHeader = hrow();
        settingsHeader.setPadding(dp(16), dp(14), dp(16), dp(14));
        settingsHeader.addView(tv("设置", 14, TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView plus = tv("+", 16, FAINT, false);
        settingsHeader.addView(plus);
        settingsCard.addView(settingsHeader);

        settingsContent = new LinearLayout(this);
        settingsContent.setOrientation(LinearLayout.VERTICAL);
        settingsContent.setVisibility(View.GONE);
        settingsContent.setPadding(dp(16), 0, dp(16), dp(16));
        settingsContent.addView(divider());

        addGroupTitle(settingsContent, "训练");
        etRun = numInput("5", 48);
        settingsContent.addView(fieldRow("总训练时长", etRun, "分"));

        addGroupTitle(settingsContent, "流程");
        LinearLayout flow1 = hrow();
        etReady = numInput("8", 48);
        etRest = numInput("10", 48);
        flow1.addView(fieldRow("就位", etReady, "秒"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        flow1.addView(fieldRow("静止", etRest, "秒"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsContent.addView(flow1);
        LinearLayout flow2 = hrow();
        flow2.setPadding(0, dp(10), 0, 0);
        etStartup = numInput("20", 48);
        flow2.addView(fieldRow("起步校准", etStartup, "秒"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        settingsContent.addView(flow2);

        addGroupTitle(settingsContent, "强度");
        capInput = numInput("60", 48);
        settingsContent.addView(fieldRow("上限", capInput, null));

        addGroupTitle(settingsContent, "波形");
        LinearLayout waveA = hrow();
        waveA.addView(tv("停止时", 14, TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        waveASpinner = spinner(Wave.names(), 7);
        waveA.addView(waveASpinner);
        settingsContent.addView(waveA);
        LinearLayout waveB = hrow();
        waveB.setPadding(0, dp(8), 0, 0);
        waveB.addView(tv("减速时", 14, TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        waveBSpinner = spinner(Wave.names(), 2);
        waveB.addView(waveBSpinner);
        settingsContent.addView(waveB);

        addGroupTitle(settingsContent, "判定");
        LinearLayout sliders = hrow();
        sliders.addView(sliderField("速度阈值", 50, 100, 35, "%", 1f));
        sliders.addView(sliderField("步频阈值", 50, 100, 40, "%", 1f));
        sliders.addView(sliderField("疲劳衰减", 0, 10, 3, "%", 0.5f));
        settingsContent.addView(sliders);

        Button battery = secondaryBtn("加入电池优化白名单", 40, 0);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        bLp.topMargin = dp(14);
        battery.setLayoutParams(bLp);
        settingsContent.addView(battery);
        settingsCard.addView(settingsContent);
        prep.addView(settingsCard);

        // 日志
        LinearLayout logCard = card();
        logCard.setPadding(0, 0, 0, 0);
        logHeader = hrow();
        logHeader.setPadding(dp(16), dp(14), dp(16), dp(14));
        logHeader.addView(tv("日志", 14, TEXT, false));
        logCount = tv("0", 12, MUTED, false);
        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lcLp.leftMargin = dp(6);
        logHeader.addView(logCount, lcLp);
        logHeader.addView(new Space(this),
                new LinearLayout.LayoutParams(0, 1, 1f));
        logHeader.addView(tv("+", 16, FAINT, false));
        logCard.addView(logHeader);
        logBody = new LinearLayout(this);
        logBody.setOrientation(LinearLayout.VERTICAL);
        logBody.setVisibility(View.GONE);
        logScroll = new ScrollView(this);
        logScroll.setBackgroundColor(0xFF121110);
        logText = new TextView(this);
        logText.setTextSize(12);
        logText.setTextColor(MUTED);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setPadding(dp(16), dp(10), dp(16), dp(14));
        logText.setTextIsSelectable(true);
        logScroll.addView(logText);
        logBody.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(180)));
        logCard.addView(logBody);
        prep.addView(logCard);

        // hold
        holdView = new LinearLayout(this);
        holdView.setOrientation(LinearLayout.VERTICAL);
        holdView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        holdView.setBackground(new GridDrawable(this));
        holdView.setPadding(dp(24), dp(54), dp(24), dp(34));
        holdView.setVisibility(View.GONE);
        holdView.addView(tv("静止校准完成", 12, MUTED, false));
        TextView holdTitle = tv("站定，准备起跑", 34, TEXT, true);
        holdTitle.setPadding(0, dp(8), 0, dp(18));
        holdView.addView(holdTitle);
        Button go = primaryBtn("开始跑步", 52);
        holdView.addView(go);
        holdHint = tv("起步后的前 20 秒会自动完成走动和加速校准", 12, MUTED, false);
        holdHint.setPadding(0, dp(16), 0, 0);
        holdHint.setLineSpacing(dp(2), 1f);
        holdView.addView(holdHint);

        // run
        runView = new LinearLayout(this);
        runView.setOrientation(LinearLayout.VERTICAL);
        runView.setBackground(new GridDrawable(this));
        runView.setPadding(dp(24), dp(54), dp(24), dp(34));
        runView.setVisibility(View.GONE);
        LinearLayout runHead = hrow();
        phaseText = tv("就位", 12, MUTED, false);
        runHead.addView(phaseText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        modeText = tv("GPS + 步频", 12, MUTED, false);
        runHead.addView(modeText);
        runView.addView(runHead);
        countText = tv("0:00", 112, TEXT, true);
        countText.setGravity(Gravity.CENTER);
        countText.setFontFeatureSettings("tnum");
        countText.setPadding(0, dp(24), 0, 0);
        countText.setVisibility(View.GONE);
        runView.addView(countText);
        stateText = tv("跑步中", 22, TEXT, true);
        stateText.setGravity(Gravity.CENTER);
        stateText.setPadding(0, dp(6), 0, 0);
        runView.addView(stateText);
        outText = tv("输出 0", 12, MUTED, false);
        outText.setGravity(Gravity.CENTER);
        outText.setPadding(0, dp(6), 0, 0);
        runView.addView(outText);
        runNext = tv("", 13, GOLD, false);
        runNext.setGravity(Gravity.CENTER);
        runNext.setPadding(0, dp(10), 0, 0);
        runView.addView(runNext);

        LinearLayout stats = hrow();
        stats.setPadding(0, dp(36), 0, 0);
        LinearLayout s1 = miniStat("速度", "—");
        LinearLayout s2 = miniStat("步频", "—");
        speedText = (TextView) s1.getChildAt(1);
        cadenceText = (TextView) s2.getChildAt(1);
        LinearLayout.LayoutParams st1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        st1.rightMargin = dp(10);
        stats.addView(s1, st1);
        stats.addView(s2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        runView.addView(stats);

        runView.addView(new Space(this), new LinearLayout.LayoutParams(1, 0, 1f));
        endBtn = secondaryBtn("结束", 44, 0);
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        endLp.gravity = Gravity.CENTER_HORIZONTAL;
        endBtn.setLayoutParams(endLp);
        runView.addView(endBtn);
        runHint = tv("长按屏幕 2 秒也可以结束", 12, MUTED, false);
        runHint.setGravity(Gravity.CENTER);
        runHint.setPadding(0, dp(10), 0, 0);
        runView.addView(runHint);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(ColorStateList.valueOf(GOLD));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        pbLp.topMargin = dp(18);
        runView.addView(progressBar, pbLp);

        // done / 结算
        doneView = new LinearLayout(this);
        doneView.setOrientation(LinearLayout.VERTICAL);
        doneView.setBackground(new GridDrawable(this));
        doneView.setPadding(dp(24), dp(48), dp(24), dp(24));
        doneView.setVisibility(View.GONE);
        doneView.addView(tv("本次结束", 12, MUTED, false));
        TextView doneTitle = tv("结算", 30, TEXT, true);
        doneTitle.setPadding(0, dp(6), 0, dp(14));
        doneView.addView(doneTitle);

        LinearLayout routeCard = card();
        routeCard.setPadding(0, 0, 0, 0);
        routeView = new RouteView(this);
        routeCard.addView(routeView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190)));
        LinearLayout routeFoot = hrow();
        routeFoot.setGravity(Gravity.END);
        routeFoot.setPadding(dp(4), dp(4), dp(12), dp(10));
        btnPlay = tv(PLAY + "播放", 13, GOLD, false);
        btnPlay.setGravity(Gravity.CENTER);
        btnPlay.setPadding(dp(16), 0, dp(16), 0);
        btnPlay.setBackground(round(SURFACE2, LINE2, 999));
        btnPlay.setOnClickListener(v -> startPlayback());
        routeFoot.addView(btnPlay, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        routeCard.addView(routeFoot);
        doneView.addView(routeCard);

        LinearLayout metricRow = hrow();
        metricRow.setPadding(0, 0, 0, dp(10));
        metricRow.addView(tv("染色", 12, MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout metricSeg = new LinearLayout(this);
        metricSeg.setOrientation(LinearLayout.HORIZONTAL);
        metricSeg.setBackground(round(SURFACE2, LINE, 8));
        metricSeg.setPadding(dp(2), dp(2), dp(2), dp(2));
        metricSpeed = tv("速度", 14, GOLD, false);
        metricCadence = tv("步频", 14, MUTED, false);
        metricSpeed.setGravity(Gravity.CENTER);
        metricCadence.setGravity(Gravity.CENTER);
        metricSpeed.setBackground(round(SURFACE, LINE, 6));
        metricSeg.addView(metricSpeed, new LinearLayout.LayoutParams(dp(64), dp(44)));
        metricSeg.addView(metricCadence, new LinearLayout.LayoutParams(dp(64), dp(44)));
        metricRow.addView(metricSeg);
        doneView.addView(metricRow);

        LinearLayout statsCard = card();
        LinearLayout stats1 = hrow();
        doneDist = doneStat(stats1, "距离", "0.00 km");
        doneSpeed = doneStat(stats1, "均速", "—");
        doneCad = doneStat(stats1, "均步频", "—");
        statsCard.addView(stats1);
        LinearLayout stats2 = hrow();
        stats2.setPadding(0, dp(10), 0, 0);
        doneDecel = doneStat(stats2, "减速", "0");
        doneStop = doneStat(stats2, "停止", "0");
        statsCard.addView(stats2);
        doneView.addView(statsCard);

        doneReason = tv("", 12, MUTED, false);
        doneReason.setPadding(0, dp(10), 0, 0);
        doneView.addView(doneReason);

        Button again = primaryBtn("再来一次", 52);
        LinearLayout.LayoutParams againLp = (LinearLayout.LayoutParams) again.getLayoutParams();
        againLp.topMargin = dp(16);
        again.setLayoutParams(againLp);
        doneView.addView(again);

        metricSpeed.setOnClickListener(v -> {
            setMetric("speed");
            if (btnPlay != null) btnPlay.setText(PLAY + "重播");
        });
        metricCadence.setOnClickListener(v -> {
            setMetric("cadence");
            if (btnPlay != null) btnPlay.setText(PLAY + "重播");
        });
        setMetric("speed");

        root.addView(holdView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(runView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(doneView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 结束确认弹层
        endOverlay = new FrameLayout(this);
        endOverlay.setBackgroundColor(0xB8000000);
        endOverlay.setVisibility(View.GONE);
        endOverlay.setClickable(true);
        LinearLayout endCard = new LinearLayout(this);
        endCard.setOrientation(LinearLayout.VERTICAL);
        endCard.setPadding(dp(20), dp(20), dp(20), dp(18));
        endCard.setBackground(round(SURFACE, LINE2, 14));
        FrameLayout.LayoutParams endCardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        endCardLp.gravity = Gravity.CENTER;
        endCardLp.leftMargin = dp(24);
        endCardLp.rightMargin = dp(24);
        endStep = tv("结束确认 1/3", 12, GOLD, false);
        endCard.addView(endStep);
        endTitle = tv("提前结束规则", 20, TEXT, true);
        endTitle.setPadding(0, dp(6), 0, 0);
        endCard.addView(endTitle);
        endBody = tv("", 13, MUTED, false);
        endBody.setPadding(0, dp(10), 0, 0);
        endBody.setLineSpacing(dp(3), 1f);
        endCard.addView(endBody);
        endCount = tv("5", 56, TEXT, true);
        endCount.setGravity(Gravity.CENTER);
        endCount.setPadding(0, dp(14), 0, dp(14));
        endCard.addView(endCount);
        LinearLayout endActions = hrow();
        endCancel = secondaryBtn("继续跑", 44, 0);
        endOk = primaryBtn("确认", 44);
        endCancel.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        okLp.leftMargin = dp(10);
        endOk.setLayoutParams(okLp);
        endActions.addView(endCancel);
        endActions.addView(endOk);
        endCard.addView(endActions);
        endOverlay.addView(endCard, endCardLp);
        root.addView(endOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        endOk.setOnClickListener(v -> confirmEnd());
        endCancel.setOnClickListener(v -> cancelEndFlow());

        setContentView(root);

        connectBtn.setOnClickListener(v -> {
            if (svc != null && svc.snapshot().connected) { svc.requestDisconnect(); return; }
            if (!hasBtPerms()) {
                requestPerms();
                toast("先允许“附近的设备”权限");
                return;
            }
            startSvc(RunService.ACTION_CONNECT, null);
            h.postDelayed(this::showDevicePicker, 2000);
        });
        startBtn.setOnClickListener(v -> {
            if (svc == null || !svc.snapshot().connected) { toast("先连接设备"); return; }
            doStart();
        });
        go.setOnClickListener(v -> { if (svc != null) svc.beginRun(); });
        endBtn.setOnClickListener(v -> startEndAttempt());
        again.setOnClickListener(v -> {
            stopPlayback();
            if (svc != null) svc.resetToIdle();
            showScreen("prep");
        });
        settingsHeader.setOnClickListener(v -> {
            boolean open = settingsContent.getVisibility() == View.VISIBLE;
            settingsContent.setVisibility(open ? View.GONE : View.VISIBLE);
        });
        logHeader.setOnClickListener(v -> {
            boolean open = logBody.getVisibility() == View.VISIBLE;
            logBody.setVisibility(open ? View.GONE : View.VISIBLE);
            if (!open) logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        });
        capLabel.setOnClickListener(v -> {
            settingsContent.setVisibility(View.VISIBLE);
            capInput.requestFocus();
            prepScroll.post(() -> prepScroll.smoothScrollTo(0, settingsCard.getTop() + settingsContent.getTop()));
        });
        battery.setOnClickListener(v -> openBattery());
        segFixed.setOnClickListener(v -> applyMode("fixed"));
        segRandom.setOnClickListener(v -> applyMode("random"));
        judgeNormal.setOnClickListener(v -> applyJudgeMode("normal"));
        judgeStrict.setOnClickListener(v -> applyJudgeMode("strict"));
        penOff.setOnClickListener(v -> applyPenaltyMode("off"));
        penOn.setOnClickListener(v -> applyPenaltyMode("on"));
        penHell.setOnClickListener(v -> applyPenaltyMode("hell"));
        capInput.setOnFocusChangeListener((v, has) -> { if (!has) updateCap(); });

        runView.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                endTimer = () -> startEndAttempt();
                h.postDelayed(endTimer, 2000);
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP
                    || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                if (endTimer != null) { h.removeCallbacks(endTimer); endTimer = null; }
            }
            return false;
        });

        applyMode("fixed");
        applyJudgeMode("normal");
        applyPenaltyMode("off");
    }

    private TextView segBtn(String text) {
        TextView t = tv(text, 14, MUTED, false);
        t.setGravity(Gravity.CENTER);
        t.setBackgroundColor(Color.TRANSPARENT);
        return t;
    }

    private LinearLayout strengthRow(String title, boolean isA) {
        LinearLayout row = hrow();
        row.setPadding(0, dp(12), 0, dp(12));
        TextView t = tv(title, 16, TEXT, false);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout stepper = hrow();
        stepper.setBackground(round(SURFACE2, LINE, 9));
        TextView minus = stepperBtn("−");
        TextView val = tv(isA ? String.valueOf(aValue) : String.valueOf(bValue), 16, TEXT, true);
        val.setGravity(Gravity.CENTER);
        TextView plus = stepperBtn("+");
        stepper.addView(minus);
        stepper.addView(val, new LinearLayout.LayoutParams(dp(44), dp(44)));
        stepper.addView(plus);
        row.addView(stepper);

        Button test = textBtn("试一下");
        row.addView(test);

        minus.setOnClickListener(v -> {
            if (isA) aValue = Math.max(0, aValue - 1); else bValue = Math.max(0, bValue - 1);
            val.setText(String.valueOf(isA ? aValue : bValue));
        });
        plus.setOnClickListener(v -> {
            int cap = capValue();
            if (isA) aValue = Math.min(cap, aValue + 1); else bValue = Math.min(cap, bValue + 1);
            val.setText(String.valueOf(isA ? aValue : bValue));
        });
        test.setOnClickListener(v -> {
            if (svc == null) { toast("服务未就绪"); return; }
            int wave = isA ? waveASpinner.getSelectedItemPosition() : waveBSpinner.getSelectedItemPosition();
            svc.testLevel(isA ? aValue : bValue, wave);
        });
        if (isA) aVal = val; else bVal = val;
        return row;
    }

    private TextView stepperBtn(String text) {
        TextView t = tv(text, 16, MUTED, false);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        t.setOnClickListener(v -> {});
        return t;
    }

    private LinearLayout miniStat(String label, String value) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(14), dp(12), dp(14), dp(12));
        v.setBackground(round(SURFACE, LINE, 12));
        v.addView(tv(label, 12, MUTED, false));
        TextView val = tv(value, 20, TEXT, true);
        val.setPadding(0, dp(4), 0, 0);
        v.addView(val);
        return v;
    }

    private TextView doneStat(LinearLayout parent, String label, String value) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        v.addView(tv(label, 12, MUTED, false));
        TextView val = tv(value, 20, TEXT, true);
        val.setPadding(0, dp(4), 0, 0);
        v.addView(val);
        parent.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return val;
    }

    private Spinner spinner(String[] items, int def) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setSelection(def);
        sp.setBackground(round(SURFACE2, LINE, 8));
        sp.setPadding(dp(10), 0, dp(10), 0);
        sp.setLayoutParams(new LinearLayout.LayoutParams(dp(150), dp(44)));
        return sp;
    }

    /* ------------------------- 交互 ------------------------- */

    private int capValue() {
        int v = intOf(capInput, 60);
        return clamp(v, 10, 200);
    }

    private void updateCap() {
        int v = capValue();
        capInput.setText(String.valueOf(v));
        capLabel.setText("上限 " + v + " ›");
        if (aValue > v) { aValue = v; if (aVal != null) aVal.setText(String.valueOf(v)); }
        if (bValue > v) { bValue = v; if (bVal != null) bVal.setText(String.valueOf(v)); }
        if (intOf(randHigh, 40) > v) randHigh.setText(String.valueOf(v));
    }

    private void applyMode(String m) {
        mode = m;
        boolean random = "random".equals(m);
        segFixed.setBackground(random ? null : round(SURFACE, LINE, 8));
        segRandom.setBackground(random ? round(SURFACE, LINE, 8) : null);
        segFixed.setTextColor(random ? MUTED : GOLD);
        segRandom.setTextColor(random ? GOLD : MUTED);
        fixedBlock.setVisibility(random ? View.GONE : View.VISIBLE);
        randomBlock.setVisibility(random ? View.VISIBLE : View.GONE);
    }

    private LinearLayout segBox() {
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(round(SURFACE2, LINE, 8));
        seg.setPadding(dp(2), dp(2), dp(2), dp(2));
        return seg;
    }

    private void applyJudgeMode(String m) {
        judgeMode = m;
        boolean strict = "strict".equals(m);
        judgeNormal.setBackground(strict ? null : round(SURFACE, LINE, 6));
        judgeStrict.setBackground(strict ? round(SURFACE, LINE, 6) : null);
        judgeNormal.setTextColor(strict ? MUTED : GOLD);
        judgeStrict.setTextColor(strict ? GOLD : MUTED);
        updateModeHint();
    }

    private void applyPenaltyMode(String m) {
        penaltyMode = m;
        penOff.setBackground("off".equals(m) ? round(SURFACE, LINE, 6) : null);
        penOn.setBackground("on".equals(m) ? round(SURFACE, LINE, 6) : null);
        penHell.setBackground("hell".equals(m) ? round(SURFACE, LINE, 6) : null);
        penOff.setTextColor("off".equals(m) ? GOLD : MUTED);
        penOn.setTextColor("on".equals(m) ? GOLD : MUTED);
        penHell.setTextColor("hell".equals(m) ? GOLD : MUTED);
        updateModeHint();
    }

    private void updateModeHint() {
        String j = "strict".equals(judgeMode)
                ? "严格：训练时长结束后依旧判定停下和掉速。"
                : "一般：训练时长结束后不再判定停下和掉速。";
        String p = "hell".equals(penaltyMode)
                ? "地狱：结束后前 60 秒、或超出分钟数为 3 的奇数倍时不罚直接结束；停止惩罚仍按超出分钟计算。"
                : "on".equals(penaltyMode)
                ? "开启：三次确认的减速惩罚保留；时长满后没有结束惩罚，提前结束接受惩罚。"
                : "关闭：三次确认的减速惩罚保留；提前结束和停止都没有惩罚。";
        modeHint.setText(j + "\n" + p);
    }

    /* ------------------------- 结束确认流程 ------------------------- */

    private void startEndAttempt() {
        if (!"run".equals(currentScreen) || endFlowActive || svc == null) return;
        RunService.Snapshot s = svc.snapshot();
        if (!(s.timedOut || "正式跑步".equals(s.phase))) return;
        endFlowActive = true;
        endAttempts++;
        svc.markEndAttempt();
        showEndStage(1, 5);
    }

    private void showEndStage(int stage, int left) {
        endStage = stage;
        endFlowActive = true;
        endOverlay.setVisibility(View.VISIBLE);
        endStep.setText("结束确认 " + stage + "/3");
        endCount.setText(String.valueOf(left));
        int attempts = Math.max(1, endAttempts);
        int stop = svc != null ? svc.snapshot().stopLevel : aValue;
        if (stage == 1) {
            endTitle.setText("提前结束规则");
            endBody.setText("提前结束惩罚 = ((剩余秒数 ÷ 30) + 停止强度) × 尝试次数 秒的停止强度。\n"
                    + "每次确认都会让尝试次数 +1；5 秒内不确认就退出本次结束。");
            endOk.setText("接受尝试惩罚");
        } else if (stage == 2) {
            endTitle.setText("还要继续吗");
            endBody.setText("当前尝试次数：" + attempts + "\n"
                    + "规则同第一次：提前结束惩罚 = ((剩余秒数 ÷ 30) + 停止强度) × 尝试次数 秒的停止强度。\n"
                    + "5 秒内不确认就退出本次结束。");
            endOk.setText("接受尝试惩罚");
        } else {
            int min = Math.max(1, (10 + stop) * attempts);
            String p = "off".equals(penaltyMode) ? "当前模式：关闭，提前结束没有惩罚。"
                    : "hell".equals(penaltyMode) ? "当前模式：地狱，结束后前 60 秒或超出分钟数为 3 的奇数倍时不罚。"
                    : "当前模式：开启，确认后接受停止惩罚。";
            endTitle.setText("最后确认");
            endBody.setText("惩罚强度：" + stop + "\n"
                    + "最短惩罚时长：" + fmtDuration(min * 1000L) + "（(10 + 停止强度) × 尝试次数）\n"
                    + p + "\n5 秒内不确认则继续跑。");
            endOk.setText("off".equals(penaltyMode) ? "直接结束" : "接受惩罚并结束");
        }
        startEndCountdown(left);
    }

    private void startEndCountdown(int left) {
        if (endCountdown != null) h.removeCallbacks(endCountdown);
        final int[] n = {left};
        endCountdown = new Runnable() {
            @Override public void run() {
                n[0]--;
                if (n[0] <= 0) { cancelEndFlow(); return; }
                endCount.setText(String.valueOf(n[0]));
                h.postDelayed(this, 1000);
            }
        };
        h.postDelayed(endCountdown, 1000);
    }

    private void cancelEndFlow() {
        if (endCountdown != null) h.removeCallbacks(endCountdown);
        endCountdown = null;
        endFlowActive = false;
        endOverlay.setVisibility(View.GONE);
        if (svc != null) svc.clearPenalty();
        if (runNext != null) runNext.setText("");
        toast("已取消结束，继续跑步");
    }

    private void confirmEnd() {
        if (endCountdown != null) h.removeCallbacks(endCountdown);
        endCountdown = null;
        endOverlay.setVisibility(View.GONE);
        if (endStage == 1 || endStage == 2) {
            int secs = 2 + endAttempts;
            int level = svc != null ? svc.snapshot().decelLevel : bValue;
            if (svc != null) svc.applyPenalty(level, secs * 1000L, false);
            startPenaltyCountdown("尝试停止惩罚", secs, this::startNextWait);
        } else {
            startEarlyEnd();
        }
    }

    private void startPenaltyCountdown(String label, int secs, Runnable after) {
        final int[] n = {secs};
        runNext.setText(label + " · " + secs + " 秒");
        Runnable r = new Runnable() {
            @Override public void run() {
                n[0]--;
                if (n[0] <= 0) { after.run(); return; }
                runNext.setText(label + " · " + n[0] + " 秒");
                h.postDelayed(this, 1000);
            }
        };
        h.postDelayed(r, 1000);
    }

    private void startNextWait() {
        if (svc != null) svc.clearPenalty();
        int wait = 3 + new java.util.Random().nextInt(8);
        final int[] n = {wait};
        runNext.setText("下一次确认 · " + wait + " 秒");
        Runnable r = new Runnable() {
            @Override public void run() {
                n[0]--;
                if (n[0] <= 0) {
                    endAttempts++;
                    if (svc != null) svc.markEndAttempt();
                    showEndStage(endStage + 1, 5);
                    return;
                }
                runNext.setText("下一次确认 · " + n[0] + " 秒");
                h.postDelayed(this, 1000);
            }
        };
        h.postDelayed(r, 1000);
    }

    private void startEarlyEnd() {
        if ("off".equals(penaltyMode)) { finishEnd(); return; }
        int stop = svc != null ? svc.snapshot().stopLevel : aValue;
        long secs;
        if ("hell".equals(penaltyMode)) {
            boolean ended = svc != null && svc.snapshot().timedOut;
            long ot = svc != null ? svc.snapshot().overtimeMs : 0;
            int mins = (int) (ot / 60000);
            if (!ended) {
                long left = svc != null ? svc.snapshot().leftMs : 0;
                double rem = Math.max(left / 30000.0, 10);
                secs = Math.max(1, Math.round((rem + stop) * endAttempts));
            } else if (ot < 60000 || (mins % 3 == 0 && mins % 2 == 1)) {
                finishEnd(); return;
            } else {
                secs = Math.max(1, Math.round((ot / 60000.0) * endAttempts * stop));
            }
        } else {
            long left = svc != null ? svc.snapshot().leftMs : 0;
            double rem = Math.max(left / 30000.0, 10);
            secs = Math.max(1, Math.round((rem + stop) * endAttempts));
        }
        if (svc != null) svc.applyPenalty(stop, secs * 1000L, true);
        startPenaltyCountdown("停止惩罚", (int) secs, this::finishEnd);
    }

    private void finishEnd() {
        endFlowActive = false;
        if (runNext != null) runNext.setText("");
        if (svc != null) svc.finishNow("提前结束");
    }

    private void doStart() {
        int ready = clamp(intOf(etReady, 8), 0, 60);
        int rest = clamp(intOf(etRest, 10), 3, 60);
        int startup = clamp(intOf(etStartup, 20), 5, 120);
        int runMin = clamp(intOf(etRun, 5), 1, 120);
        int cap = capValue();
        int a = Math.min(aValue, cap);
        int b = Math.min(bValue, cap);
        int rlow = clamp(intOf(randLow, 10), 0, cap);
        int rhigh = clamp(intOf(randHigh, 40), rlow, cap);
        int ratio = 20 + ratioBar.getProgress();
        int speed = 50 + speedBar.getProgress();
        int cadence = 50 + cadenceBar.getProgress();
        float fatigue = (fatigueBar.getProgress() * 0.5f) / 100f;

        sessionStartup = startup;
        Intent i = new Intent(this, RunService.class).setAction(RunService.ACTION_START);
        i.putExtra(RunService.E_READY, ready);
        i.putExtra(RunService.E_REST, rest);
        i.putExtra(RunService.E_STARTUP, startup);
        i.putExtra(RunService.E_RUN, runMin);
        i.putExtra(RunService.E_MAX, cap);
        i.putExtra(RunService.E_A, a);
        i.putExtra(RunService.E_B, b);
        i.putExtra(RunService.E_STH, speed / 100f);
        i.putExtra(RunService.E_CTH, cadence / 100f);
        i.putExtra(RunService.E_FAT, fatigue);
        i.putExtra(RunService.E_WAVE_A, waveASpinner.getSelectedItemPosition());
        i.putExtra(RunService.E_WAVE_B, waveBSpinner.getSelectedItemPosition());
        i.putExtra(RunService.E_RANDOM, "random".equals(mode));
        i.putExtra(RunService.E_RLOW, rlow);
        i.putExtra(RunService.E_RHIGH, rhigh);
        i.putExtra(RunService.E_RATIO, ratio);
        i.putExtra(RunService.E_JUDGE, judgeMode);
        i.putExtra(RunService.E_PEN, penaltyMode);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        logLocal("开始校准请求已发出");
    }

    private void startSvc(String action, Intent extra) {
        Intent i = new Intent(this, RunService.class).setAction(action);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    private void openBattery() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                toast("请到系统设置里允许后台运行");
            }
        }
    }

    private void logLocal(String s) {
        if (logText != null) {
            String time = String.format(Locale.US, "%02d:%02d:%02d",
                    (System.currentTimeMillis() / 3600000) % 24,
                    (System.currentTimeMillis() / 60000) % 60,
                    (System.currentTimeMillis() / 1000) % 60);
            logText.append("[" + time + "] " + s + "\n");
        }
    }

    private void showScreen(String screen) {
        currentScreen = screen;
        prepScroll.setVisibility("prep".equals(screen) ? View.VISIBLE : View.GONE);
        holdView.setVisibility("hold".equals(screen) ? View.VISIBLE : View.GONE);
        runView.setVisibility("run".equals(screen) ? View.VISIBLE : View.GONE);
        doneView.setVisibility("done".equals(screen) ? View.VISIBLE : View.GONE);
        if (!"run".equals(screen)) {
            endFlowActive = false;
            if (endCountdown != null) { h.removeCallbacks(endCountdown); endCountdown = null; }
            if (endOverlay != null) endOverlay.setVisibility(View.GONE);
            if (runNext != null) runNext.setText("");
        }
        if ("done".equals(screen)) endAttempts = 0;
        boolean lock = "hold".equals(screen) || "run".equals(screen);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(lock);
            if (lock) setTurnScreenOn(true);
        }
    }

    /* ------------------------- 渲染 ------------------------- */

    private void render(RunService.Snapshot s) {
        connText.setText(s.connected ? "已连接" : "未连接");
        connDot.setBackground(round(s.connected ? GOLD : FAINT, 0, 99));
        deviceName.setText(s.connected ? s.device : "DG-LAB");
        deviceMeta.setText(s.connected
                ? (s.battery >= 0 ? "电量 " + s.battery + "%" : "已连接")
                : "未连接");
        connectBtn.setText(s.connected ? "断开" : "连接");
        if (s.connected && scanDialog != null && scanDialog.isShowing()) {
            scanDialog.dismiss();
            scanDialog = null;
        }
        startBtn.setEnabled(s.connected);
        startHint.setText(s.connected ? "开始后站定，校准完成再起跑" : "先连接设备");

        String screen;
        if ("等待起跑".equals(s.phase)) screen = "hold";
        else if ("结束".equals(s.phase)) screen = "done";
        else if ("待机".equals(s.phase)) screen = "prep";
        else screen = "run";
        if (!screen.equals(currentScreen)) showScreen(screen);

        if ("hold".equals(screen)) {
            holdHint.setText("起步后的前 " + sessionStartup + " 秒会自动完成走动和加速校准");
        } else if ("run".equals(screen)) {
            phaseText.setText(s.state);
            modeText.setText(s.random ? "随机模式" : "GPS + 步频");
            if (s.timedOut) {
                stateText.setText(s.judgeMode == 1 ? "超时判定" : "记录中");
                stateText.setTextColor(MUTED);
                outText.setText(s.random ? "输出 —" : "输出 " + s.output);
            } else {
                stateText.setText(s.phase);
                stateText.setTextColor("减速".equals(s.state) ? SILVER : "停止".equals(s.state) ? GOLD : TEXT);
                outText.setText(s.random ? "输出 —" : "输出 " + s.output);
            }
            speedText.setText(Double.isNaN(s.speed) ? "—" : String.format(Locale.US, "%.2f", s.speed));
            cadenceText.setText(Double.isNaN(s.cadence) ? "—" : String.format(Locale.US, "%.0f", s.cadence));
            boolean canEnd = s.timedOut || "正式跑步".equals(s.phase);
            endBtn.setVisibility(canEnd ? View.VISIBLE : View.GONE);
            runHint.setVisibility(canEnd ? View.VISIBLE : View.GONE);
            // 跑步中不显示进度；超时后每分钟一条记满的进度
            progressBar.setVisibility(s.timedOut ? View.VISIBLE : View.INVISIBLE);
            progressBar.setProgress(s.timedOut
                    ? (int) ((s.overtimeMs % 60000L) * 100 / 60000L)
                    : 0);
            if (!endFlowActive) {
                if (s.penaltyLeftMs > 0) {
                    runNext.setText(("停止".equals(s.state) ? "停止惩罚 · " : "尝试停止惩罚 · ") + fmtDuration(s.penaltyLeftMs));
                } else {
                    runNext.setText("");
                }
            }
        } else if ("done".equals(screen)) {
            doneDist.setText(String.format(Locale.US, "%.2f km", s.distance / 1000));
            doneSpeed.setText(Double.isNaN(s.avgSpeed) ? "—" : String.format(Locale.US, "%.2f", s.avgSpeed));
            doneCad.setText(Double.isNaN(s.avgCad) ? "—" : String.format(Locale.US, "%.0f", s.avgCad));
            doneDecel.setText(String.valueOf(s.decel));
            doneStop.setText(String.valueOf(s.stop));
            doneReason.setText(s.reason);
            long lastT = (s.track != null && !s.track.isEmpty()) ? s.track.get(s.track.size() - 1).t : -1;
            if (s.track != null && (s.track.size() != lastTrackSize || lastT != lastTrackT)) {
                lastTrackSize = s.track.size();
                lastTrackT = lastT;
                routeView.setData(s.track, metric);
                routeView.setProgress(1f);
                if (btnPlay != null) btnPlay.setText(PLAY + "播放");
            }
        }

        if (!s.logText.equals(lastLog)) {
            lastLog = s.logText;
            logText.setText(s.logText);
            logCount.setText(String.valueOf(s.logText.isEmpty() ? 0 : s.logText.split("\n").length));
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void showDevicePicker() {
        if (isFinishing() || isDestroyed()) return;
        if (svc != null && svc.snapshot().connected) return;
        java.util.List<CoyoteBle.DeviceEntry> list = svc != null ? svc.scanResults() : null;
        if (list == null || list.isEmpty()) {
            toast("还没扫到设备，稍等一下再点连接");
            return;
        }
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            CoyoteBle.DeviceEntry e = list.get(i);
            String nm = e.name == null || e.name.isEmpty() ? "未知设备" : e.name;
            items[i] = nm + "  " + e.address + "  " + e.rssi + "dBm" + (e.likely ? "  DG-LAB" : "");
        }
        if (scanDialog != null && scanDialog.isShowing()) scanDialog.dismiss();
        scanDialog = new AlertDialog.Builder(this)
                .setTitle("选择 DG-LAB")
                .setItems(items, (d, which) -> {
                    if (svc != null) svc.connectTo(list.get(which).address);
                })
                .setNegativeButton("重新扫描", (d, w) -> {
                    startSvc(RunService.ACTION_CONNECT, null);
                    h.postDelayed(this::showDevicePicker, 2000);
                })
                .setNeutralButton("取消", null)
                .show();
    }

    private void setMetric(String m) {
        metric = m;
        boolean speed = "speed".equals(m);
        metricSpeed.setTextColor(speed ? GOLD : MUTED);
        metricCadence.setTextColor(speed ? MUTED : GOLD);
        metricSpeed.setBackground(speed ? round(SURFACE, LINE, 6) : null);
        metricCadence.setBackground(speed ? null : round(SURFACE, LINE, 6));
        if (routeView != null) {
            stopPlayback();
            routeView.setMetric(m);
            routeView.setProgress(1f);
        }
    }

    private void startPlayback() {
        if (routeView == null) return;
        stopPlayback();
        routeView.setProgress(0f);
        if (btnPlay != null) btnPlay.setText(PLAY + "播放中");
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(5000L);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(anim -> routeView.setProgress((float) anim.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator anim) {
                if (playAnimator == anim) {
                    playAnimator = null;
                    if (btnPlay != null) btnPlay.setText(PLAY + "重播");
                }
            }
        });
        playAnimator = a;
        a.start();
    }

    private void stopPlayback() {
        ValueAnimator a = playAnimator;
        playAnimator = null;
        if (a != null) a.cancel();
    }

    private static String fmtDuration(long ms) {
        long sec = Math.max(0, ms / 1000);
        long hh = sec / 3600, mm = (sec % 3600) / 60, ss = sec % 60;
        return hh > 0
                ? String.format(Locale.US, "%d:%02d:%02d", hh, mm, ss)
                : String.format(Locale.US, "%d:%02d", mm, ss);
    }

    private static String fmt(long ms) {
        long sec = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    /* ------------------------- 生命周期 / 权限 ------------------------- */

    @Override protected void onStart() {
        super.onStart();
        bindService(new Intent(this, RunService.class), conn, Context.BIND_AUTO_CREATE);
        h.post(poll);
    }

    @Override protected void onStop() {
        h.removeCallbacks(poll);
        if (scanDialog != null) { scanDialog.dismiss(); scanDialog = null; }
        if (bound) { unbindService(conn); bound = false; svc = null; }
        super.onStop();
    }

    @Override protected void onDestroy() {
        stopPlayback();
        super.onDestroy();
    }

    private boolean hasBtPerms() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPerms() {
        java.util.List<String> p = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            p.add(Manifest.permission.BLUETOOTH_SCAN);
            p.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            p.add(Manifest.permission.BLUETOOTH);
            p.add(Manifest.permission.BLUETOOTH_ADMIN);
        }
        p.add(Manifest.permission.ACCESS_FINE_LOCATION);
        p.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS);
        requestPermissions(p.toArray(new String[0]), REQ_PERM);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
    }

    private int intOf(EditText e, int def) {
        try { return Integer.parseInt(e.getText().toString().trim()); }
        catch (Exception x) { return def; }
    }

    private static String fmtScale(int v, float scale) {
        if (scale == 1f) return String.valueOf(v);
        return String.valueOf(Math.round(v * scale * 10) / 10.0);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /* ------------------------- 轨迹绘制 ------------------------- */

    static class RouteView extends View {
        private List<Engine.TrackPoint> points = new ArrayList<>();
        private String metric = "speed";
        private float progress = 1f;
        private float[] cumW = new float[0];
        private float totalW = 1f;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final int pad;

        RouteView(Context c) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            pad = Math.round(16 * density);
            label.setColor(0xFFA79F8A);
            label.setTextSize(12 * c.getResources().getDisplayMetrics().scaledDensity);
            label.setTextAlign(Paint.Align.CENTER);
            line.setStrokeWidth(3 * density);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
        }

        void setData(List<Engine.TrackPoint> pts, String m) {
            points = pts != null ? pts : new ArrayList<>();
            metric = m;
            progress = 1f;
            computeWeights();
            invalidate();
        }

        void setMetric(String m) { metric = m; invalidate(); }

        void setProgress(float p) {
            progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        private void computeWeights() {
            int n = points.size();
            cumW = new float[Math.max(0, n - 1)];
            totalW = 0;
            for (int i = 0; i < n - 1; i++) {
                float v = (float) points.get(i).speed;
                float w = 1f / Math.max(v, 0.4f);
                totalW += w;
                cumW[i] = totalW;
            }
        }

        private float posFromProgress(float p) {
            if (points.size() < 2) return 0;
            if (p <= 0) return 0;
            if (p >= 1) return points.size() - 1;
            float target = p * totalW;
            int i = 0;
            while (i < cumW.length && cumW[i] < target) i++;
            if (i >= cumW.length) return points.size() - 1;
            float prev = i == 0 ? 0 : cumW[i - 1];
            float span = cumW[i] - prev;
            return i + (span > 0 ? (target - prev) / span : 0);
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), hh = getHeight();
            if (points == null || points.size() < 2) {
                canvas.drawText("没有轨迹数据", w / 2f, hh / 2f, label);
                return;
            }
            double minLat = 1e9, maxLat = -1e9, minLon = 1e9, maxLon = -1e9;
            for (Engine.TrackPoint p : points) {
                minLat = Math.min(minLat, p.lat); maxLat = Math.max(maxLat, p.lat);
                minLon = Math.min(minLon, p.lon); maxLon = Math.max(maxLon, p.lon);
            }
            double spanLat = maxLat - minLat, spanLon = maxLon - minLon;
            if (spanLat < 1e-7 && spanLon < 1e-7) {
                line.setColor(0xFFFFE99D);
                canvas.drawCircle(w / 2f, hh / 2f, 4 * density, line);
                return;
            }
            double sx = (w - 2.0 * pad) / Math.max(spanLon, 1e-9);
            double sy = (hh - 2.0 * pad) / Math.max(spanLat, 1e-9);
            double scale = Math.min(sx, sy);
            double drawW = spanLon * scale, drawH = spanLat * scale;
            double ox = (w - drawW) / 2, oy = (hh - drawH) / 2;

            double minV = 1e9, maxV = -1e9;
            for (Engine.TrackPoint p : points) {
                double v = "cadence".equals(metric) ? p.cadence : p.speed;
                if (!Double.isNaN(v)) { minV = Math.min(minV, v); maxV = Math.max(maxV, v); }
            }
            if (maxV <= minV) { maxV = minV + 1; }

            float pos = posFromProgress(progress);
            int totalSeg = points.size() - 1;
            int full = (int) Math.floor(pos);
            float frac = pos - full;
            for (int i = 1; i <= full && i <= totalSeg; i++) {
                drawSeg(canvas, i, 1f, minLat, minLon, scale, ox, oy, drawH, minV, maxV);
            }
            if (full < totalSeg && frac > 0) {
                drawSeg(canvas, full + 1, frac, minLat, minLon, scale, ox, oy, drawH, minV, maxV);
            }

            line.setColor(0xFF7C7564);
            Engine.TrackPoint first = points.get(0);
            canvas.drawCircle((float) (ox + (first.lon - minLon) * scale),
                    (float) (oy + drawH - (first.lat - minLat) * scale), 3.5f * density, line);

            float headPos = Math.min(pos, totalSeg);
            int i0 = (int) Math.floor(headPos);
            float t0 = headPos - i0;
            Engine.TrackPoint a0 = points.get(Math.min(i0, totalSeg));
            Engine.TrackPoint b0 = points.get(Math.min(i0 + 1, totalSeg));
            float hx = (float) (ox + (a0.lon - minLon) * scale);
            float hy = (float) (oy + drawH - (a0.lat - minLat) * scale);
            float hx2 = (float) (ox + (b0.lon - minLon) * scale);
            float hy2 = (float) (oy + drawH - (b0.lat - minLat) * scale);
            line.setColor(0xFFFFE99D);
            canvas.drawCircle(hx + (hx2 - hx) * t0, hy + (hy2 - hy) * t0, 4.5f * density, line);
        }

        private void drawSeg(Canvas canvas, int i, float t,
                             double minLat, double minLon, double scale,
                             double ox, double oy, double drawH, double minV, double maxV) {
            Engine.TrackPoint a = points.get(i - 1), b = points.get(i);
            float x1 = (float) (ox + (a.lon - minLon) * scale);
            float y1 = (float) (oy + drawH - (a.lat - minLat) * scale);
            float x2 = (float) (ox + (b.lon - minLon) * scale);
            float y2 = (float) (oy + drawH - (b.lat - minLat) * scale);
            double v = "cadence".equals(metric) ? b.cadence : b.speed;
            if (Double.isNaN(v)) v = minV;
            float k = (float) ((v - minV) / (maxV - minV));
            line.setColor(lerpColor(0xFF5A4A1E, 0xFFFFE99D, k));
            canvas.drawLine(x1, y1, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, line);
        }

        private static int lerpColor(int a, int b, float t) {
            t = Math.max(0f, Math.min(1f, t));
            int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
            int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
            int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
            return Color.rgb(r, g, bl);
        }
    }

    /* ------------------------- 背景网格 ------------------------- */

    static class GridDrawable extends Drawable {
        private final Paint paint = new Paint();
        private final int step;
        GridDrawable(Context c) {
            paint.setColor(0x09FFE99D);
            paint.setStrokeWidth(1f);
            step = Math.max(8, Math.round(c.getResources().getDisplayMetrics().density * 26));
        }
        @Override public void draw(Canvas canvas) {
            int w = getBounds().width();
            int hgt = getBounds().height();
            for (int x = 0; x < w; x += step) canvas.drawLine(x, 0, x, hgt, paint);
            for (int y = 0; y < hgt; y += step) canvas.drawLine(0, y, w, y, paint);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
