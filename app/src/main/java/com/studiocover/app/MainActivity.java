package com.studiocover.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.studiocover.app.audio.Engine;
import com.studiocover.app.audio.Importer;
import com.studiocover.app.audio.Project;
import com.studiocover.app.dsp.Mixer;
import com.studiocover.app.dsp.Settings;
import com.studiocover.app.dsp.Take;
import com.studiocover.app.dsp.Wav;

import java.io.File;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    private static final int PICK_SONG = 1, SAVE_MIX = 2, SAVE_VOCAL = 3, ASK_MIC = 4;
    private static final String[] TABS = {"Cover", "EQ", "Reverb", "Master", "Export"};
    private static final int BG = 0xFF14161C, ACCENT = 0xFFFF5C5C, DIM = 0xFF9AA0AE;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Project project;
    private Engine engine;
    private LinearLayout content, tabRow;
    private SeekBar seek;
    private TextView time;
    private Button play, rec;
    private int tab;
    private AlertDialog busy;
    private boolean ready;

    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (engine.isRunning()) {
                engine.stop();
                toast("Headphone dicabut, dihentikan");
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateTransport();
            ui.postDelayed(this, 200);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        project = new Project(getFilesDir());
        engine = new Engine(getApplicationContext(), project);
        buildScreen();
        showBusy("Membuka proyek...");
        worker.execute(() -> {
            String error = null;
            try { project.load(); } catch (Exception | OutOfMemoryError e) { error = e.getMessage(); }
            final String message = error;
            ui.post(() -> {
                hideBusy();
                ready = true;
                showTab(0);
                if (message != null) toast("Proyek lama gagal dibuka: " + message);
            });
        });
    }

    @Override protected void onStart() {
        super.onStart();
        registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        ui.post(tick);
    }

    @Override protected void onStop() {
        super.onStop();
        engine.stop();
        if (ready) project.save();
        unregisterReceiver(unplugged);
        ui.removeCallbacks(tick);
    }

    @Override protected void onDestroy() {
        hideBusy();
        worker.shutdown();
        super.onDestroy();
    }

    // ---------- Tampilan ----------

    private void buildScreen() {
        LinearLayout root = column();
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);

        TextView title = text("Studio Cover", 22, Color.WHITE);
        title.setPadding(dp(16), dp(12), dp(16), dp(8));
        root.addView(title);

        tabRow = row();
        for (int i = 0; i < TABS.length; i++) {
            final int index = i;
            Button b = button(TABS[i], v -> showTab(index));
            b.setBackgroundColor(Color.TRANSPARENT);
            b.setAllCaps(false);
            tabRow.addView(b, weight());
        }
        root.addView(tabRow);

        ScrollView scroll = new ScrollView(this);
        content = column();
        content.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout transport = column();
        transport.setPadding(dp(12), dp(4), dp(12), dp(12));
        time = text("0:00 / 0:00", 14, DIM);
        time.setGravity(Gravity.CENTER);
        transport.addView(time);
        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(onSeek(v -> {
            engine.seek(v);
            updateTransport();
        }));
        transport.addView(seek);
        LinearLayout buttons = row();
        play = button("▶ Play", v -> togglePlay());
        rec = button("● Rekam Vokal", v -> toggleRecord());
        rec.setTextColor(ACCENT);
        buttons.addView(button("⏮", v -> {
            engine.seek(0);
            updateTransport();
        }), weight());
        buttons.addView(play, weight());
        buttons.addView(rec, new LinearLayout.LayoutParams(0, -2, 2));
        transport.addView(buttons);
        root.addView(transport);
        setContentView(root);
    }

    private void showTab(int index) {
        if (!ready) return;
        tab = index;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            ((Button) tabRow.getChildAt(i)).setTextColor(i == index ? ACCENT : DIM);
        }
        content.removeAllViews();
        Settings s = project.settings;
        switch (index) {
            case 0: showCover(s); break;
            case 1:
                header("EQ Vokal");
                check("Low cut 90 Hz (buang gemuruh)", s.lowCut, v -> s.lowCut = v);
                slider("Low (200 Hz)", -12, 12, s.vocLow, " dB", v -> s.vocLow = v);
                slider("Mid (1,5 kHz)", -12, 12, s.vocMid, " dB", v -> s.vocMid = v);
                slider("High (6 kHz)", -12, 12, s.vocHigh, " dB", v -> s.vocHigh = v);
                header("EQ Musik");
                slider("Low (200 Hz)", -12, 12, s.musLow, " dB", v -> s.musLow = v);
                slider("Mid (1,5 kHz)", -12, 12, s.musMid, " dB", v -> s.musMid = v);
                slider("High (6 kHz)", -12, 12, s.musHigh, " dB", v -> s.musHigh = v);
                break;
            case 2:
                header("Reverb Vokal");
                slider("Jumlah (mix)", 0, 100, s.reverbMix * 100, " %", v -> s.reverbMix = v / 100);
                slider("Ukuran ruangan", 0, 100, s.reverbSize * 100, " %", v -> s.reverbSize = v / 100);
                slider("Damping (redam treble)", 0, 100, s.reverbDamp * 100, " %", v -> s.reverbDamp = v / 100);
                break;
            case 3:
                header("Mastering");
                check("Aktifkan mastering", s.masterOn, v -> s.masterOn = v);
                slider("Kompresor", 0, 100, s.comp * 100, " %", v -> s.comp = v / 100);
                slider("Loudness (gain)", -6, 12, s.gainDb, " dB", v -> s.gainDb = v);
                slider("Batas puncak (limiter)", -6, 0, s.ceilingDb, " dB", v -> s.ceilingDb = v);
                break;
            default:
                header("Export WAV");
                note("WAV stereo 16-bit, 48 kHz. Hasilnya memakai EQ, reverb, dan mastering yang sedang aktif.");
                content.addView(button("Export lagu lengkap (musik + vokal)", v -> askSave(SAVE_MIX, "cover.wav")));
                content.addView(button("Export vokal saja", v -> askSave(SAVE_VOCAL, "vokal.wav")));
        }
    }

    private void showCover(Settings s) {
        header("Cover Lagu");
        content.addView(button("Import lagu (tanpa vokal)", v -> pickSong()));
        if (project.music == null) {
            note("Import musik karaoke / minus one (MP3, WAV, M4A), pasang headphone, lalu tekan Rekam Vokal.");
            return;
        }
        header("Layer musik");
        note(project.musicName);
        slider("Volume musik", 0, 150, s.musicVolume * 100, " %", v -> s.musicVolume = v / 100);
        check("Redam vokal asli (bila lagu masih ada vokalnya, hasil tidak selalu bersih)",
                s.reduceVocal, v -> s.reduceVocal = v);

        header("Layer vokal");
        slider("Volume semua vokal", 0, 200, s.vocalVolume * 100, " %", v -> s.vocalVolume = v / 100);
        if (project.takes.isEmpty()) note("Belum ada rekaman.");
        for (Take t : project.takes) {
            header(t.name + "  (mulai " + clock(t.start) + ")");
            check("Mute", t.muted, v -> t.muted = v);
            slider("Volume", 0, 200, t.volume * 100, " %", v -> t.volume = v / 100);
            slider("Geser timing (+ = lebih lambat)", -500, 500, t.nudgeMs, " ms", v -> t.nudgeMs = Math.round(v));
            content.addView(button("Hapus " + t.name, v -> confirm("Hapus " + t.name + "?", () -> {
                engine.stop();
                project.delete(t);
                showTab(0);
            })));
        }
    }

    private void updateTransport() {
        int frames = project.musicFrames();
        seek.setMax(frames);
        seek.setProgress(engine.position());
        seek.setEnabled(!engine.isRunning());
        time.setText((engine.isRecording() ? "● MEREKAM  " : "") + clock(engine.position()) + " / " + clock(frames));
        play.setText(engine.isRunning() && !engine.isRecording() ? "■ Stop" : "▶ Play");
        play.setEnabled(frames > 0 && !engine.isRecording());
        rec.setText(engine.isRecording() ? "■ Selesai" : "● Rekam Vokal");
        rec.setEnabled(frames > 0 && (!engine.isRunning() || engine.isRecording()));
    }

    // ---------- Aksi ----------

    private void togglePlay() {
        if (engine.isRunning()) engine.stop();
        else startEngine(false);
        updateTransport();
    }

    private void toggleRecord() {
        if (engine.isRunning()) {
            engine.stop();
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, ASK_MIC);
        } else if (!headphonesConnected()) {
            confirm("Headphone belum terpasang. Musik dari speaker akan ikut masuk ke mikrofon. Tetap rekam?",
                    () -> startEngine(true));
        } else {
            startEngine(true);
        }
        updateTransport();
    }

    private void startEngine(boolean record) {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        engine.start(record, (take, error) -> {
            if (!engine.isRunning()) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (error != null) toast(error);
            if (take != null) {
                toast(take.name + " tersimpan");
                if (tab == 0) showTab(0);
            }
            updateTransport();
        });
        updateTransport();
    }

    private boolean headphonesConnected() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || t == 26 /* BLE headset, API 31 */) return true;
        }
        return false;
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != ASK_MIC) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            toast("Izin diberikan. Tekan Rekam Vokal lagi.");
        } else {
            toast("Tanpa izin mikrofon vokal tidak bisa direkam");
        }
    }

    private void pickSong() {
        engine.stop();
        Runnable open = () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("audio/*");
            startActivityForResult(i, PICK_SONG);
        };
        if (project.takes.isEmpty()) open.run();
        else confirm("Import lagu baru akan menghapus semua rekaman vokal proyek ini. Lanjut?", open);
    }

    private void askSave(int code, String name) {
        engine.stop();
        if (project.music == null) {
            toast("Import lagu dulu");
            return;
        }
        if (code == SAVE_VOCAL && project.takes.isEmpty()) {
            toast("Belum ada rekaman vokal");
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/wav");
        i.putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(i, code);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        // Proses bisa dimatikan sistem saat pemilih file terbuka; tunggu proyek selesai dimuat.
        Uri uri = data.getData();
        ui.post(new Runnable() {
            @Override public void run() {
                if (!ready) ui.postDelayed(this, 100);
                else if (code == PICK_SONG) importSong(uri);
                else export(uri, code == SAVE_VOCAL ? Mixer.VOCAL_ONLY : Mixer.MUSIC_AND_VOCAL);
            }
        });
    }

    private void importSong(Uri uri) {
        showBusy("Mengimpor lagu...");
        String name = displayName(uri);
        worker.execute(() -> {
            File tmp = new File(getFilesDir(), "import.tmp");
            String error = null;
            try {
                Importer.decode(this, uri, tmp);
                project.setNewMusic(tmp, Project.readPcm(tmp), name);
            } catch (Exception | OutOfMemoryError e) {
                error = "Import gagal: " + e.getMessage();
            } finally {
                tmp.delete();
            }
            final String message = error;
            ui.post(() -> {
                hideBusy();
                engine.seek(0);
                showTab(0);
                updateTransport();
                if (message != null) toast(message);
            });
        });
    }

    private void export(Uri uri, int mode) {
        showBusy("Export WAV...");
        worker.execute(() -> {
            String message = "WAV tersimpan";
            try (OutputStream os = getContentResolver().openOutputStream(uri, "wt")) {
                Wav.export(os, Project.RATE, project.settings, project.music, project.takes,
                        project.totalFrames(), mode,
                        p -> ui.post(() -> { if (busy != null) busy.setMessage("Export WAV... " + p + "%"); }));
            } catch (Exception | OutOfMemoryError e) {
                message = "Export gagal: " + e.getMessage();
            }
            final String m = message;
            ui.post(() -> {
                hideBusy();
                toast(m);
            });
        });
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return "Musik";
    }

    // ---------- Komponen kecil ----------

    private void header(String s) {
        TextView t = text(s, 18, Color.WHITE);
        t.setPadding(0, dp(18), 0, dp(6));
        content.addView(t);
    }

    private void note(String s) { content.addView(text(s, 14, DIM)); }

    private void check(String label, boolean value, Consumer<Boolean> set) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextColor(Color.WHITE);
        c.setChecked(value);
        c.setOnCheckedChangeListener((v, on) -> set.accept(on));
        content.addView(c);
    }

    private void slider(String label, int min, int max, float value, String unit, Consumer<Float> set) {
        TextView t = text(label + ": " + Math.round(value) + unit, 14, DIM);
        t.setPadding(0, dp(8), 0, 0);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.round(value) - min);
        bar.setOnSeekBarChangeListener(onSeek(p -> {
            set.accept((float) (p + min));
            t.setText(label + ": " + (p + min) + unit);
        }));
        content.addView(t);
        content.addView(bar, new LinearLayout.LayoutParams(-1, dp(36)));
    }

    private static SeekBar.OnSeekBarChangeListener onSeek(Consumer<Integer> action) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean fromUser) {
                if (fromUser) action.accept(p);
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        };
    }

    private void confirm(String message, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(message)
                .setPositiveButton("Ya", (d, w) -> yes.run())
                .setNegativeButton("Batal", null).show();
    }

    private void showBusy(String message) {
        hideBusy();
        busy = new AlertDialog.Builder(this).setMessage(message).setCancelable(false).show();
    }

    private void hideBusy() {
        if (busy != null) busy.dismiss();
        busy = null;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private Button button(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(2), 0, dp(2), 0);
        b.setOnClickListener(click);
        return b;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutParams(new ViewGroup.LayoutParams(-1, -2));
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private static LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static String clock(int frames) {
        int s = frames / Project.RATE;
        return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
