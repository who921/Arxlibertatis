package org.arxlibertatis;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import org.libsdl.app.SDLActivity;

// Kontrol sentuh ala game mobile: joystick kiri, geser layar kanan = lihat,
// tombol aksi di kanan. Mode MENU: sentuhan diteruskan ke game (jadi mouse).
public class TouchOverlay extends View {

    private static final int MOUSE_LEFT = -1;
    private static final int TOGGLE = -2;

    private static final class Btn {
        final String label;
        final float fx, fy, fr;
        final int key;
        float cx, cy, r;
        int pointer = -1;
        boolean always = false;   // tetap aktif di mode kursor
        boolean flip = false;     // setelah ditekan, ganti mode GAME <-> kursor
        Btn(String label, float fx, float fy, float fr, int key) {
            this.label = label; this.fx = fx; this.fy = fy; this.fr = fr; this.key = key;
        }
        Btn top(boolean flip) { this.always = true; this.flip = flip; return this; }
        boolean hit(float x, float y) {
            float dx = x - cx, dy = y - cy, rr = r * 1.25f;
            return dx * dx + dy * dy <= rr * rr;
        }
    }

    private final Btn toggle = new Btn("GAME", 0.09f, 0.10f, 0.055f, TOGGLE);
    private final Btn[] btns = new Btn[] {
        new Btn("ATK",  0.90f, 0.68f, 0.115f, MOUSE_LEFT),
        new Btn("JUMP", 0.80f, 0.85f, 0.070f, KeyEvent.KEYCODE_SPACE),
        new Btn("USE",  0.79f, 0.55f, 0.070f, KeyEvent.KEYCODE_F),
        new Btn("MAG",  0.92f, 0.40f, 0.065f, KeyEvent.KEYCODE_CTRL_LEFT),
        new Btn("WPN",  0.70f, 0.70f, 0.060f, KeyEvent.KEYCODE_TAB),
        new Btn("SNK",  0.69f, 0.87f, 0.055f, KeyEvent.KEYCODE_C),
        new Btn("INV",  0.60f, 0.10f, 0.050f, KeyEvent.KEYCODE_I).top(true),
        new Btn("BOOK", 0.67f, 0.10f, 0.050f, KeyEvent.KEYCODE_DEL).top(true),
        new Btn("HP",   0.74f, 0.10f, 0.050f, KeyEvent.KEYCODE_H).top(false),
        new Btn("MP",   0.81f, 0.10f, 0.050f, KeyEvent.KEYCODE_G).top(false),
        new Btn("ESC",  0.90f, 0.10f, 0.050f, KeyEvent.KEYCODE_ESCAPE).top(true),
    };

    private final int[] joyKeys = {
        KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_D };
    private final boolean[] joyDown = new boolean[4];

    private boolean gameMode = false;
    private int joyPointer = -1, lookPointer = -1;
    private float joyCx, joyCy, joyR, joyX, joyY, lastX, lastY, vw, vh;
    private final float lookSens = 1.3f;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TouchOverlay(Context c) {
        super(c);
        setFocusable(false);
        setFocusableInTouchMode(false);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(3f);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        vw = w; vh = h;
        toggle.cx = toggle.fx * w; toggle.cy = toggle.fy * h; toggle.r = toggle.fr * h;
        for (Btn b : btns) { b.cx = b.fx * w; b.cy = b.fy * h; b.r = b.fr * h; }
        joyCx = 0.15f * w; joyCy = 0.70f * h; joyR = 0.17f * h;
    }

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

    private void updateJoystick() {
        float dx = joyX - joyCx, dy = joyY - joyCy;
        float t = joyR * 0.30f;
        boolean[] want = { dy < -t, dy > t, dx < -t, dx > t };
        for (int i = 0; i < 4; i++) {
            if (want[i] != joyDown[i]) { joyDown[i] = want[i]; key(joyKeys[i], want[i]); }
        }
    }

    private void releaseJoystick() {
        for (int i = 0; i < 4; i++) {
            if (joyDown[i]) { joyDown[i] = false; key(joyKeys[i], false); }
        }
        joyPointer = -1;
    }

    private void releaseAll() {
        releaseJoystick();
        lookPointer = -1;
        for (Btn b : btns) {
            if (b.pointer != -1) { press(b, false); b.pointer = -1; }
        }
    }

    private boolean pointerDown(int id, float x, float y) {
        if (toggle.hit(x, y)) {
            gameMode = !gameMode;
            toggle.pointer = id;
            if (!gameMode) { releaseAll(); }
            invalidate();
            return true;
        }
        for (Btn b : btns) {
            if (!gameMode && !b.always) { continue; }
            if (b.pointer == -1 && b.hit(x, y)) { b.pointer = id; press(b, true); invalidate(); return true; }
        }
        if (!gameMode) { return false; }
        if (joyPointer == -1 && x < vw * 0.40f) {
            joyPointer = id; joyX = x; joyY = y; updateJoystick(); invalidate(); return true;
        }
        if (lookPointer == -1) { lookPointer = id; lastX = x; lastY = y; }
        return true;
    }

    private void pointerUp(int id) {
        if (toggle.pointer == id) { toggle.pointer = -1; }
        if (id == joyPointer) { releaseJoystick(); invalidate(); }
        if (id == lookPointer) { lookPointer = -1; }
        for (Btn b : btns) {
            if (b.pointer == id) {
                b.pointer = -1;
                press(b, false);
                if (b.flip) {
                    // INV/BOOK/ESC membuka layar yang butuh kursor (inventory, buku, menu):
                    // otomatis pindah ke mode kursor (sentuhan = mouse), tekan lagi untuk kembali.
                    gameMode = !gameMode;
                    if (!gameMode) { releaseJoystick(); lookPointer = -1; }
                }
                invalidate();
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        int idx = e.getActionIndex();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            return pointerDown(e.getPointerId(idx), e.getX(idx), e.getY(idx));
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
            pointerUp(e.getPointerId(idx));
            return true;
        }
        if (a == MotionEvent.ACTION_CANCEL) {
            releaseAll();
            return true;
        }
        if (a == MotionEvent.ACTION_MOVE && gameMode) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                int id = e.getPointerId(i);
                float x = e.getX(i), y = e.getY(i);
                if (id == joyPointer) {
                    joyX = x; joyY = y; updateJoystick(); invalidate();
                } else if (id == lookPointer) {
                    SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE,
                        (x - lastX) * lookSens, (y - lastY) * lookSens, true);
                    lastX = x; lastY = y;
                }
            }
            return true;
        }
        return gameMode;
    }

    private void drawBtn(Canvas c, Btn b, String label, boolean active) {
        fill.setColor(active ? 0x99FFFFFF : 0x44FFFFFF);
        c.drawCircle(b.cx, b.cy, b.r, fill);
        line.setColor(0xAAFFFFFF);
        c.drawCircle(b.cx, b.cy, b.r, line);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(b.r * 0.55f);
        c.drawText(label, b.cx, b.cy + b.r * 0.2f, text);
    }

    @Override
    protected void onDraw(Canvas c) {
        drawBtn(c, toggle, gameMode ? "MENU" : "GAME", false);
        for (Btn b : btns) {
            if (gameMode || b.always) { drawBtn(c, b, b.label, b.pointer != -1); }
        }
        if (!gameMode) { return; }
        fill.setColor(0x33FFFFFF);
        c.drawCircle(joyCx, joyCy, joyR, fill);
        line.setColor(0x88FFFFFF);
        c.drawCircle(joyCx, joyCy, joyR, line);
        float kx = joyCx, ky = joyCy;
        if (joyPointer != -1) {
            float dx = joyX - joyCx, dy = joyY - joyCy;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d > joyR) { dx = dx / d * joyR; dy = dy / d * joyR; }
            kx = joyCx + dx; ky = joyCy + dy;
        }
        fill.setColor(0x88FFFFFF);
        c.drawCircle(kx, ky, joyR * 0.38f, fill);
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseAll();
        super.onDetachedFromWindow();
    }
}
