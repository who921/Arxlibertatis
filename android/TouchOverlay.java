package org.arxlibertatis;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import org.libsdl.app.SDLActivity;

// Kontrol sentuh ala game mobile (gaya Genshin):
//  - joystick MELAYANG di kiri: muncul di tempat jempol mendarat, 8 arah dengan hysteresis,
//    dasar joystick ikut bergeser kalau ditarik terlalu jauh
//  - geser di mana saja di kanan = kamera, di-SMOOTH per frame (bukan per event sentuh),
//    dengan kurva percepatan (pelan = presisi, cepat = lincah) dan sisa sub-piksel disimpan
//  - tombol aksi melengkung di sekitar ATK, animasi tekan + getar halus
// Mode MENU: sentuhan diteruskan ke game (jadi kursor mouse) untuk inventory/buku/menu.
public class TouchOverlay extends View implements Choreographer.FrameCallback {

    // ===== Setelan yang enak diubah-ubah =====
    private static final float LOOK_GAIN = 4.7f;        // sensitivitas dasar kamera (disetel utk mouse_sensitivity=2)
    private static final float LOOK_ACCEL = 0.85f;      // tambahan gain saat swipe cepat (0 = linear)
    private static final float LOOK_SPEED_REF = 2.2f;   // px/ms yang dianggap "cepat"
    private static final float LOOK_SLOP_DP = 2.0f;     // abaikan getar jari di awal sentuhan
    private static final float LOOK_SMOOTH_SEC = 0.032f;// konstanta waktu smoothing (kecil = responsif)
    private static final float JOY_DEAD = 0.22f;        // zona mati joystick (fraksi radius)
    private static final float JOY_ZONE = 0.42f;        // lebar area joystick (fraksi lebar layar)

    private static final int MOUSE_LEFT = -1;
    private static final int TOGGLE = -2;

    private static final int ICON_NONE = 0, ICON_SWORD = 1, ICON_UP = 2, ICON_DOWN = 3, ICON_LEFT = 4, ICON_RIGHT = 5;

    private static final class Btn {
        final String label;
        final float ax, ay, fr;     // jarak dari pojok kanan-bawah (satuan tinggi layar) / fraksi radius
        final int key;
        final int icon;
        final boolean corner;       // true = posisi relatif pojok kanan-bawah, false = fraksi layar
        float cx, cy, r;
        int pointer = -1;
        boolean always = false;     // tetap aktif di mode kursor
        boolean flip = false;       // setelah ditekan, ganti mode GAME <-> kursor
        boolean cursorOnly = false; // hanya aktif/tampil di mode kursor (D-pad kamera saat inventory terbuka)
        float anim = 0f;            // 0 = lepas, 1 = ditekan (untuk animasi)
        boolean latch = false;      // tombol kunci: sekali tekan = aktif, tekan lagi = mati (RUN, WALK)
        boolean latched = false;
        boolean holdAcrossMode = false; // tetap ditahan walau mode game <-> kursor berganti (MAG)
        Btn(String label, boolean corner, float ax, float ay, float fr, int key, int icon) {
            this.label = label; this.corner = corner; this.ax = ax; this.ay = ay;
            this.fr = fr; this.key = key; this.icon = icon;
        }
        Btn top(boolean flip) { this.always = true; this.flip = flip; return this; }
        Btn pad() { this.cursorOnly = true; return this; }
        Btn latch() { this.latch = true; return this; }
        Btn hold() { this.holdAcrossMode = true; return this; }
        boolean hit(float x, float y) {
            float dx = x - cx, dy = y - cy, rr = r * 1.30f;   // area sentuh lebih besar dari gambar
            return dx * dx + dy * dy <= rr * rr;
        }
    }

    private final Btn toggle = new Btn("GAME", false, 0.09f, 0.10f, 0.055f, TOGGLE, ICON_NONE);
    private final Btn[] btns = new Btn[] {
        // aksi utama: melengkung di sekitar ATK (a = jarak dari kanan, b = jarak dari bawah, x tinggi layar)
        new Btn("ATK",  true, 0.25f, 0.30f, 0.105f, MOUSE_LEFT,             ICON_SWORD),
        new Btn("JUMP", true, 0.42f, 0.17f, 0.066f, KeyEvent.KEYCODE_SPACE, ICON_UP),
        new Btn("USE",  true, 0.42f, 0.45f, 0.066f, KeyEvent.KEYCODE_F,     ICON_NONE),
        new Btn("MAG",  true, 0.22f, 0.60f, 0.060f, KeyEvent.KEYCODE_CTRL_LEFT, ICON_NONE).hold(),
        new Btn("WPN",  true, 0.55f, 0.31f, 0.057f, KeyEvent.KEYCODE_TAB,   ICON_NONE),
        new Btn("SNK",  true, 0.61f, 0.14f, 0.052f, KeyEvent.KEYCODE_C,     ICON_DOWN),
        // RUN = kunci maju (auto-run): Arx sudah berlari secara default, jadi yang berguna di layar sentuh
        // adalah menahan "maju" tanpa jempol. WALK = mode jalan pelan/mengendap (tombol Shift di Arx).
        new Btn("RUN",  true, 0.78f, 0.16f, 0.055f, KeyEvent.KEYCODE_W,          ICON_NONE).latch(),
        new Btn("WALK", true, 0.70f, 0.31f, 0.050f, KeyEvent.KEYCODE_SHIFT_LEFT, ICON_NONE).latch(),
        // baris atas
        new Btn("INV",  false, 0.60f, 0.10f, 0.050f, KeyEvent.KEYCODE_I,      ICON_NONE).top(true),
        new Btn("BOOK", false, 0.67f, 0.10f, 0.050f, KeyEvent.KEYCODE_DEL,    ICON_NONE).top(false),
        new Btn("HP",   false, 0.74f, 0.10f, 0.050f, KeyEvent.KEYCODE_H,      ICON_NONE).top(false),
        new Btn("MP",   false, 0.81f, 0.10f, 0.050f, KeyEvent.KEYCODE_G,      ICON_NONE).top(false),
        new Btn("ESC",  false, 0.90f, 0.10f, 0.050f, KeyEvent.KEYCODE_ESCAPE, ICON_NONE).top(false),
        // D-pad kamera (hanya mode kursor/inventory): putar kiri-kanan, lihat atas-bawah
        new Btn("<",    false, 0.035f, 0.55f, 0.055f, KeyEvent.KEYCODE_DPAD_LEFT,  ICON_LEFT).pad(),
        new Btn(">",    false, 0.115f, 0.55f, 0.055f, KeyEvent.KEYCODE_DPAD_RIGHT, ICON_RIGHT).pad(),
        new Btn("^",    false, 0.075f, 0.40f, 0.055f, KeyEvent.KEYCODE_PAGE_UP,    ICON_UP).pad(),
        new Btn("v",    false, 0.075f, 0.70f, 0.055f, KeyEvent.KEYCODE_PAGE_DOWN,  ICON_DOWN).pad(),
    };

    private final int[] joyKeys = {
        KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_D };
    private final boolean[] joyDown = new boolean[4];
    private final boolean[] wantBuf = new boolean[4];

    private boolean autoRun = false;
    private float lastRuneX, lastRuneY;
    private int runePointer = -1;       // jari kedua yang menggambar rune saat MAG ditahan (mode kursor)

    private boolean gameMode = false;
    private int joyPointer = -1, lookPointer = -1;
    private float joyHomeX, joyHomeY, joyCx, joyCy, joyR, joyX, joyY, vw, vh;
    private boolean joyActive = false;

    // kamera
    private float lastX, lastY, downX, downY, slopPx;
    private long lastMoveTime;
    private boolean lookStarted = false;
    private float pendX, pendY;     // gerakan yang belum dikirim (sudah dikali gain)
    private float remX, remY;       // sisa sub-piksel
    private long lastFrameNs = 0;
    private boolean frameQueued = false;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Mode GAME/MENU otomatis: Arx memanggil SDL_SetRelativeMouseMode(true) saat mouse-look aktif
    // (bermain) dan (false) saat kursor dipakai (menu ESC, buku, inventory). SDLActivity di-patch
    // di workflow supaya setRelativeMouseEnabled() memanggil onRelativeMouse() di bawah.
    // Jadi setelah Resume / tutup menu, kontrol game kembali sendiri tanpa menekan tombol mode.
    private static volatile TouchOverlay sInstance;
    private static volatile int sRelative = -1;     // -1 belum diketahui, 0 kursor, 1 bermain

    public static void onRelativeMouse(final boolean enabled) {
        sRelative = enabled ? 1 : 0;
        final TouchOverlay o = sInstance;
        if (o != null) {
            o.post(new Runnable() { public void run() { o.applyMode(sRelative == 1); } });
        }
    }

    private void applyMode(boolean game) {
        if (game == gameMode) { return; }
        gameMode = game;
        releaseForModeChange();
        if (!game && runePointer == -1) { centerCursor(); }
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sInstance = this;
        if (sRelative != -1) { applyMode(sRelative == 1); }
    }

    public TouchOverlay(Context c) {
        super(c);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setHapticFeedbackEnabled(true);
        line.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setShadowLayer(4f, 0f, 2f, 0xAA000000);
        icon.setStyle(Paint.Style.STROKE);
        icon.setStrokeCap(Paint.Cap.ROUND);
        icon.setStrokeJoin(Paint.Join.ROUND);
        slopPx = LOOK_SLOP_DP * c.getResources().getDisplayMetrics().density;
    }

    // ---------------------------------------------------------------- layout
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        vw = w; vh = h;
        place(toggle);
        for (Btn b : btns) { place(b); }
        joyR = 0.17f * h;
        joyHomeX = 0.15f * w; joyHomeY = 0.70f * h;
        if (joyPointer == -1) { joyCx = joyHomeX; joyCy = joyHomeY; }
    }

    private void place(Btn b) {
        b.r = b.fr * vh;
        if (b.corner) { b.cx = vw - b.ax * vh; b.cy = vh - b.ay * vh; }
        else { b.cx = b.ax * vw; b.cy = b.ay * vh; }
    }

    // ------------------------------------------------------------ input -> game
    private void key(int code, boolean down) {
        if (down) { SDLActivity.onNativeKeyDown(code); } else { SDLActivity.onNativeKeyUp(code); }
    }

    private void mouseButton(boolean down) {
        // state=1 (primary) saat ditekan, 0 saat dilepas; relative=true dengan x=y=0 -> kursor tidak geser
        SDLActivity.onNativeMouse(down ? 1 : 0, down ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP, 0f, 0f, true);
    }

    private void press(Btn b, boolean down) {
        if (b.key == MOUSE_LEFT) { mouseButton(down); } else { key(b.key, down); }
    }

    // Gerakan kamera (relatif) ikut menggeser posisi mouse absolut di SDL sampai mentok di pojok layar.
    // Saat pindah ke mode kursor, Arx mengira kursor di tepi -> kamera ikut berputar. Jadi kursor
    // dipindah ke tengah layar setiap masuk mode kursor.
    private void centerCursor() {
        SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE, vw * 0.5f, vh * 0.5f, false);
    }

    private void buzz() {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private boolean visible(Btn b) {
        if (b.cursorOnly) { return !gameMode; }
        return gameMode || b.always || (b.holdAcrossMode && b.pointer != -1);
    }

    private Btn magHeld() {
        for (Btn b : btns) { if (b.holdAcrossMode && b.pointer != -1) { return b; } }
        return null;
    }

    private void applyLatch(Btn b) {
        if (b.key == KeyEvent.KEYCODE_W) {
            autoRun = b.latched;
            key(KeyEvent.KEYCODE_W, autoRun || joyDown[0]);
        } else {
            key(b.key, b.latched);
        }
    }

    private void unlatchAll() {
        for (Btn b : btns) {
            if (b.latched) { b.latched = false; applyLatch(b); }
        }
    }

    private void mouseAbs(int state, int action, float x, float y) {
        SDLActivity.onNativeMouse(state, action, x, y, false);
    }

    // Pergantian mode (menu, inventory, sihir): lepas joystick/kamera/kunci, tapi MAG yang sedang ditahan
    // JANGAN dilepas -- kalau dilepas, Ctrl ikut terlepas dan sihir langsung batal.
    private void releaseForModeChange() {
        releaseJoystick();
        clearLook();
        unlatchAll();
        for (Btn b : btns) {
            if (b.pointer != -1 && !b.holdAcrossMode) { press(b, false); b.pointer = -1; }
        }
        if (runePointer != -1 && magHeld() == null) {
            mouseAbs(0, MotionEvent.ACTION_UP, vw * 0.5f, vh * 0.5f);
            runePointer = -1;
        }
        invalidate();
    }

    // ---------------------------------------------------------------- joystick
    // 8 arah: tiap tombol WASD aktif kalau komponen arahnya cukup besar (hysteresis supaya
    // tidak berkedip di batas sektor). Selain itu dasar joystick ikut jempol kalau ditarik jauh.
    private void updateJoystick() {
        float dx = joyX - joyCx, dy = joyY - joyCy;
        float mag = (float) Math.sqrt(dx * dx + dy * dy);

        if (mag > joyR) {   // dasar mengikuti jari
            float k = (mag - joyR) / mag;
            joyCx += dx * k; joyCy += dy * k;
            float m = joyR * 1.1f;
            joyCx = Math.max(m, Math.min(vw * JOY_ZONE, joyCx));
            joyCy = Math.max(m, Math.min(vh - m, joyCy));
            dx = joyX - joyCx; dy = joyY - joyCy;
            mag = (float) Math.sqrt(dx * dx + dy * dy);
        }

        boolean[] want = wantBuf;
        want[0] = want[1] = want[2] = want[3] = false;
        float dead = joyR * (joyActive ? JOY_DEAD * 0.7f : JOY_DEAD);
        if (mag > dead) {
            float nx = dx / mag, ny = dy / mag;
            float[] comp = { -ny, ny, -nx, nx };        // maju, mundur, kiri, kanan
            for (int i = 0; i < 4; i++) {
                float th = joyDown[i] ? 0.30f : 0.42f;
                want[i] = comp[i] > th;
            }
        }
        joyActive = want[0] || want[1] || want[2] || want[3];
        for (int i = 0; i < 4; i++) {
            if (want[i] != joyDown[i]) {
                joyDown[i] = want[i];
                if (i == 1 && want[1] && autoRun) { cancelAutoRun(); }   // tarik mundur = batalkan auto-run
                key(joyKeys[i], i == 0 ? (want[0] || autoRun) : want[i]);
            }
        }
    }

    private void cancelAutoRun() {
        for (Btn b : btns) {
            if (b.latch && b.key == KeyEvent.KEYCODE_W && b.latched) { b.latched = false; autoRun = false; }
        }
        invalidate();
    }

    private void releaseJoystick() {
        for (int i = 0; i < 4; i++) {
            if (joyDown[i]) {
                joyDown[i] = false;
                if (i == 0 && autoRun) { continue; }      // auto-run: tombol maju tetap ditahan
                key(joyKeys[i], false);
            }
        }
        joyActive = false;
        joyPointer = -1;
        joyCx = joyHomeX; joyCy = joyHomeY;
    }

    // ------------------------------------------------------------------ kamera
    // Gerakan jari tidak langsung dikirim. Ditampung di pend*, lalu tiap frame (Choreographer)
    // sebagian dikirim dengan peluruhan eksponensial -> gerakan merata di semua frame meski event
    // sentuh datang tidak teratur, dan berhenti halus saat jari dilepas. SDL hanya menerima
    // integer, jadi sisa pecahan disimpan di rem* (sebelumnya gerakan kecil terpotong jadi 0 = kaku).
    private void addLook(float dx, float dy, long dtMs) {
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        float speed = dist / Math.max(4, dtMs);                 // px/ms
        float t = Math.min(speed / LOOK_SPEED_REF, 1.5f);
        float gain = LOOK_GAIN * (0.85f + LOOK_ACCEL * t * t / (1f + t));
        pendX += dx * gain;
        pendY += dy * gain;
        scheduleFrame();
    }

    private void scheduleFrame() {
        if (!frameQueued && isAttachedToWindow()) {
            frameQueued = true;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        frameQueued = false;
        float dt = lastFrameNs == 0 ? 0.016f : (frameTimeNanos - lastFrameNs) / 1e9f;
        lastFrameNs = frameTimeNanos;
        dt = Math.max(0.004f, Math.min(dt, 0.05f));

        boolean more = false;

        // look
        if (Math.abs(pendX) > 0.02f || Math.abs(pendY) > 0.02f) {
            float k = 1f - (float) Math.exp(-dt / LOOK_SMOOTH_SEC);
            float ox = pendX * k, oy = pendY * k;
            pendX -= ox; pendY -= oy;
            remX += ox; remY += oy;
            int ix = (int) remX, iy = (int) remY;
            remX -= ix; remY -= iy;
            if (ix != 0 || iy != 0) {
                SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE, ix, iy, true);
            }
            more = true;
        } else {
            pendX = pendY = 0f;
            if (lookPointer == -1) { remX = remY = 0f; }
        }

        // animasi tombol
        boolean animating = false;
        for (Btn b : btns) {
            float target = (b.pointer != -1 || b.latched) ? 1f : 0f;
            if (b.anim != target) {
                b.anim += (target - b.anim) * Math.min(1f, dt * 22f);
                if (Math.abs(target - b.anim) < 0.02f) { b.anim = target; }
                animating = true;
            }
        }
        if (animating) { invalidate(); more = true; }

        if (more || lookPointer != -1) {
            lastFrameNs = frameTimeNanos;
            scheduleFrame();
        } else {
            lastFrameNs = 0;
        }
    }

    private void clearLook() {
        pendX = pendY = remX = remY = 0f;
        lookPointer = -1;
        lookStarted = false;
    }

    // ------------------------------------------------------------------ sentuhan
    private void releaseAll() {
        releaseJoystick();
        clearLook();
        unlatchAll();
        if (runePointer != -1) { mouseAbs(0, MotionEvent.ACTION_UP, vw * 0.5f, vh * 0.5f); runePointer = -1; }
        for (Btn b : btns) {
            if (b.pointer != -1) {
                if (!b.latch) { press(b, false); }
                b.pointer = -1;
            }
        }
        invalidate();
    }

    private boolean pointerDown(int id, float x, float y, long t) {
        if (toggle.hit(x, y)) {
            gameMode = !gameMode;
            toggle.pointer = id;
            buzz();
            releaseAll();
            if (!gameMode) { centerCursor(); }
            invalidate();
            return true;
        }
        for (Btn b : btns) {
            if (!visible(b)) { continue; }
            if (b.pointer == -1 && b.hit(x, y)) {
                b.pointer = id;
                if (b.latch) { b.latched = !b.latched; applyLatch(b); } else { press(b, true); }
                buzz(); scheduleFrame(); invalidate(); return true;
            }
        }
        if (!gameMode && magHeld() != null && runePointer == -1) {
            // MAG ditahan: jari kedua menggambar rune. Diteruskan ke Arx sebagai mouse absolut (tombol kiri ditahan).
            runePointer = id;
            lastRuneX = x; lastRuneY = y;
            mouseAbs(1, MotionEvent.ACTION_DOWN, x, y);
            return true;
        }
        if (!gameMode) { return false; }
        if (joyPointer == -1 && x < vw * JOY_ZONE) {
            joyPointer = id;
            float m = joyR * 1.1f;       // joystick melayang di tempat jempol mendarat
            joyCx = Math.max(m, Math.min(vw * JOY_ZONE, x));
            joyCy = Math.max(m, Math.min(vh - m, y));
            joyX = x; joyY = y;
            updateJoystick(); invalidate();
            return true;
        }
        if (lookPointer == -1) {
            lookPointer = id; lastX = downX = x; lastY = downY = y; lastMoveTime = t;
            lookStarted = false;
            scheduleFrame();
        }
        return true;
    }

    private void pointerUp(int id) {
        if (toggle.pointer == id) { toggle.pointer = -1; }
        if (id == joyPointer) { releaseJoystick(); invalidate(); }
        if (id == runePointer) { runePointer = -1; mouseAbs(0, MotionEvent.ACTION_UP, lastRuneX, lastRuneY); }
        if (id == lookPointer) { lookPointer = -1; lookStarted = false; }  // sisa pend* tetap meluruh halus
        for (Btn b : btns) {
            if (b.pointer == id) {
                b.pointer = -1;
                if (b.latch) { scheduleFrame(); invalidate(); continue; }   // tombol kunci: tidak ada "lepas"
                press(b, false);
                if (b.flip) {
                    // INV/BOOK/ESC membuka layar yang butuh kursor (inventory, buku, menu):
                    // otomatis pindah ke mode kursor (sentuhan = mouse), tekan lagi untuk kembali.
                    gameMode = !gameMode;
                    if (!gameMode) { releaseJoystick(); clearLook(); centerCursor(); }
                }
                scheduleFrame();
                invalidate();
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        int idx = e.getActionIndex();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            return pointerDown(e.getPointerId(idx), e.getX(idx), e.getY(idx), e.getEventTime());
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            pointerUp(e.getPointerId(idx));
            return true;
        }
        if (a == MotionEvent.ACTION_CANCEL) {
            releaseAll();
            return true;
        }
        if (a == MotionEvent.ACTION_MOVE && !gameMode && runePointer != -1) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                if (e.getPointerId(i) == runePointer) {
                    lastRuneX = e.getX(i); lastRuneY = e.getY(i);
                    mouseAbs(1, MotionEvent.ACTION_MOVE, lastRuneX, lastRuneY);
                }
            }
            return true;
        }
        if (a == MotionEvent.ACTION_MOVE && gameMode) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                int id = e.getPointerId(i);
                float x = e.getX(i), y = e.getY(i);
                if (id == joyPointer) {
                    joyX = x; joyY = y; updateJoystick(); invalidate();
                } else if (id == lookPointer) {
                    if (!lookStarted) {
                        float sx = x - downX, sy = y - downY;
                        if (sx * sx + sy * sy < slopPx * slopPx) { continue; }
                        lookStarted = true;
                        lastX = x; lastY = y; lastMoveTime = e.getEventTime();
                        continue;
                    }
                    long t = e.getEventTime();
                    addLook(x - lastX, y - lastY, t - lastMoveTime);
                    lastX = x; lastY = y; lastMoveTime = t;
                }
            }
            return true;
        }
        return gameMode;
    }

    // ------------------------------------------------------------------ gambar
    private void drawIcon(Canvas c, Btn b, float scale) {
        float r = b.r * scale;
        icon.setColor(0xFFFFFFFF);
        icon.setStrokeWidth(Math.max(3f, r * 0.11f));
        float cx = b.cx, cy = b.cy;
        switch (b.icon) {
            case ICON_SWORD: {
                float s = r * 0.42f;
                c.drawLine(cx - s, cy + s, cx + s, cy - s, icon);                 // bilah
                c.drawLine(cx - s * 0.15f - s * 0.55f, cy + s * 0.15f - s * 0.55f,
                           cx - s * 0.15f + s * 0.55f, cy + s * 0.15f + s * 0.55f, icon); // pelindung
                c.drawLine(cx - s, cy + s, cx - s * 1.3f, cy + s * 1.3f, icon);   // gagang
                break;
            }
            case ICON_UP: {
                float s = r * 0.36f;
                c.drawLine(cx - s, cy + s * 0.25f, cx, cy - s * 0.55f, icon);
                c.drawLine(cx, cy - s * 0.55f, cx + s, cy + s * 0.25f, icon);
                c.drawLine(cx - s, cy + s * 0.85f, cx, cy, icon);
                c.drawLine(cx, cy, cx + s, cy + s * 0.85f, icon);
                break;
            }
            case ICON_DOWN: {
                float s = r * 0.36f;
                c.drawLine(cx - s, cy - s * 0.25f, cx, cy + s * 0.55f, icon);
                c.drawLine(cx, cy + s * 0.55f, cx + s, cy - s * 0.25f, icon);
                break;
            }
            case ICON_LEFT: {
                float s = r * 0.34f;
                c.drawLine(cx + s * 0.45f, cy - s, cx - s * 0.55f, cy, icon);
                c.drawLine(cx - s * 0.55f, cy, cx + s * 0.45f, cy + s, icon);
                break;
            }
            case ICON_RIGHT: {
                float s = r * 0.34f;
                c.drawLine(cx - s * 0.45f, cy - s, cx + s * 0.55f, cy, icon);
                c.drawLine(cx + s * 0.55f, cy, cx - s * 0.45f, cy + s, icon);
                break;
            }
            default: break;
        }
    }

    private void drawBtn(Canvas c, Btn b, String label, boolean showIcon, float anim, float alpha) {
        float scale = 1f - 0.10f * anim;
        float r = b.r * scale;
        int a = (int) (alpha * 255);
        // bayangan lembut
        fill.setColor((a * 0x60 / 255) << 24);
        c.drawCircle(b.cx, b.cy + r * 0.06f, r * 1.05f, fill);
        // badan tombol
        int body = (int) ((0x4A + 0x58 * anim) * alpha);
        fill.setColor((body << 24) | 0xFFFFFF);
        c.drawCircle(b.cx, b.cy, r, fill);
        // cincin
        line.setStrokeWidth(Math.max(2f, r * 0.05f));
        line.setColor(((int) ((0x99 + 0x66 * anim) * alpha) << 24) | 0xFFFFFF);
        c.drawCircle(b.cx, b.cy, r, line);
        // isi
        if (showIcon && b.icon != ICON_NONE) {
            drawIcon(c, b, scale);
        } else {
            text.setColor((a << 24) | 0xFFFFFF);
            text.setTextSize(r * (label.length() > 3 ? 0.40f : 0.48f));
            c.drawText(label, b.cx, b.cy + r * 0.17f, text);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        drawBtn(c, toggle, gameMode ? "MENU" : "GAME", false, toggle.pointer != -1 ? 1f : 0f, 0.80f);
        for (Btn b : btns) {
            if (visible(b)) {
                float alpha = b.corner ? 1.00f : 0.90f;
                drawBtn(c, b, b.label, b.corner || b.cursorOnly, b.anim, alpha);
            }
        }
        if (!gameMode) { return; }

        // joystick melayang: cincin hantu di posisi awal saat tidak disentuh
        boolean on = joyPointer != -1;
        fill.setColor(on ? 0x26FFFFFF : 0x14FFFFFF);
        c.drawCircle(joyCx, joyCy, joyR, fill);
        line.setStrokeWidth(on ? 3f : 2f);
        line.setColor(on ? 0x99FFFFFF : 0x44FFFFFF);
        c.drawCircle(joyCx, joyCy, joyR, line);
        float kx = joyCx, ky = joyCy;
        if (on) {
            float dx = joyX - joyCx, dy = joyY - joyCy;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d > joyR) { dx = dx / d * joyR; dy = dy / d * joyR; }
            kx = joyCx + dx; ky = joyCy + dy;
        }
        fill.setColor(on ? 0xAAFFFFFF : 0x55FFFFFF);
        c.drawCircle(kx, ky, joyR * 0.36f, fill);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (sInstance == this) { sInstance = null; }
        Choreographer.getInstance().removeFrameCallback(this);
        frameQueued = false;
        releaseAll();
        super.onDetachedFromWindow();
    }
}
