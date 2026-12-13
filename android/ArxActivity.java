package org.arxlibertatis;

import android.content.pm.ActivityInfo;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import org.libsdl.app.SDLActivity;

public class ArxActivity extends SDLActivity {

    // Folder = /storage/emulated/0/Android/data/org.arxlibertatis (tanpa izin storage)
    private File baseDir() {
        File f = getExternalFilesDir(null);
        File base = (f != null) ? f.getParentFile() : getFilesDir();
        if (base == null) { base = getFilesDir(); }
        return base;
    }

    @Override
    protected String[] getLibraries() {
        return new String[] { "openal", "epoxy", "ArxIO", "SDL2", "main" };
    }

    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        super.setOrientationBis(w, h, false, "LandscapeLeft LandscapeRight");
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    @Override
    protected String[] getArguments() {
        String b = baseDir().getAbsolutePath();
        return new String[] {
            "--data-dir=" + b,
            "--user-dir=" + b + "/user",
            "--config-dir=" + b + "/config"
        };
    }

    private void writeDefaultConfig(File base) {
        try {
            File cfgDir = new File(base, "config");
            cfgDir.mkdirs();
            File cfg = new File(cfgDir, "cfg.ini");
            if (cfg.exists()) { return; }
            String ini = "[video]\n"
                + "renderer=OpenGL ES\n"
                + "resolution=auto\n"
                + "full_screen=true\n"
                + "vsync=1\n"
                + "antialiasing=false\n"
                + "fog=6\n";
            FileOutputStream o = new FileOutputStream(cfg);
            o.write(ini.getBytes("UTF-8"));
            o.close();
        } catch (Exception e) { }
    }


    // Atur satu key di cfg.ini (buat section/key kalau belum ada). Dipakai sekali untuk default mobile.
    private static String setIniKey(String ini, String section, String key, String value) {
        String[] lines = ini.split("\n", -1);
        StringBuilder out = new StringBuilder();
        boolean inSec = false, secFound = false, done = false;
        for (int i = 0; i < lines.length; i++) {
            String ln = lines[i];
            String t = ln.trim();
            if (t.startsWith("[") && t.endsWith("]")) {
                if (inSec && !done) { out.append(key).append("=").append(value).append("\n"); done = true; }
                inSec = t.substring(1, t.length() - 1).equalsIgnoreCase(section);
                if (inSec) { secFound = true; }
            } else if (inSec && !done && t.replace(" ", "").startsWith(key + "=")) {
                out.append(key).append("=").append(value).append(i < lines.length - 1 ? "\n" : "");
                done = true;
                continue;
            }
            out.append(ln);
            if (i < lines.length - 1) { out.append("\n"); }
        }
        String r = out.toString();
        if (!done) {
            if (!secFound) { r = r + (r.endsWith("\n") || r.isEmpty() ? "" : "\n") + "[" + section + "]\n"; }
            else if (!r.endsWith("\n")) { r = r + "\n"; }
            r = r + key + "=" + value + "\n";
        }
        return r;
    }

    // Default khusus HP (sekali saja; setelah itu pengaturan di menu game dihormati):
    //  - border_turning=false : tanpa ini, kursor yang nyangkut di tepi layar memutar kamera terus
    //  - hud_scale_integer=false : skala HUD halus, bukan lompat 1x/1.5x/2x
    private void applyMobileDefaults(File base) {
        try {
            File cfgDir = new File(base, "config");
            File marker = new File(cfgDir, ".mobile_v3");
            if (marker.exists()) { return; }
            File cfg = new File(cfgDir, "cfg.ini");
            String ini = "";
            if (cfg.exists()) {
                FileInputStream in = new FileInputStream(cfg);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); }
                in.close();
                ini = new String(bo.toByteArray(), "UTF-8");
            }
            ini = setIniKey(ini, "input", "border_turning", "false");
            ini = setIniKey(ini, "interface", "hud_scale_integer", "false");
            // langkah rotasi kamera lebih halus (0.134 derajat per unit, bukan 0.406) + tanpa akselerasi bawaan;
            // TouchOverlay.LOOK_GAIN sudah disesuaikan
            ini = setIniKey(ini, "input", "mouse_sensitivity", "2");
            ini = setIniKey(ini, "input", "mouse_acceleration", "0");
            // tekstur lebih tajam di sudut miring (otomatis dibatasi ke maksimum yang didukung GPU)
            ini = setIniKey(ini, "video", "max_anisotropic_filtering", "8");
            FileOutputStream o = new FileOutputStream(cfg);
            o.write(ini.getBytes("UTF-8"));
            o.close();
            marker.createNewFile();
        } catch (Exception e) { }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        File base = baseDir();
        base.mkdirs();
        new File(base, "user").mkdirs();
        writeDefaultConfig(base);
        applyMobileDefaults(base);
        try {
            Runtime.getRuntime().exec(new String[] { "logcat", "-c" });
            Runtime.getRuntime().exec(new String[] {
                "logcat", "-v", "time", "-f", new File(base, "arx_logcat.txt").getAbsolutePath() });
        } catch (Exception e) { }
        // Pakai seluruh layar termasuk area notch/poni, supaya ukuran surface = ukuran layar
        // (sebelumnya 1545x720 vs 1600x720 -> gambar geser).
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            | WindowManager.LayoutParams.FLAG_FULLSCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        addContentView(new TouchOverlay(this),
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
}
