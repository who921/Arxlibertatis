package org.arxlibertatis;

import android.content.pm.ActivityInfo;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import java.io.File;
import java.io.FileOutputStream;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        File base = baseDir();
        base.mkdirs();
        new File(base, "user").mkdirs();
        writeDefaultConfig(base);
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
