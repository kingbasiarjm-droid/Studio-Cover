package com.studiocover.app.audio;

import com.studiocover.app.dsp.Settings;
import com.studiocover.app.dsp.Take;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Satu proyek cover: musik, layer vokal, pengaturan. Disimpan di memori internal aplikasi. */
public final class Project {
    public static final int RATE = 48000;

    public final File dir;
    public final Settings settings = new Settings();
    public final List<Take> takes = new CopyOnWriteArrayList<>();
    public volatile short[] music;
    public String musicName = "";

    public Project(File dir) { this.dir = dir; }

    public File musicFile() { return new File(dir, "music.pcm"); }

    public int musicFrames() { return music == null ? 0 : music.length / 2; }

    /** Panjang export: lagu ditambah 2 detik ekor reverb. */
    public int totalFrames() { return music == null ? 0 : musicFrames() + 2 * RATE; }

    /** File PCM 16-bit little-endian ke array. */
    public static short[] readPcm(File f) throws IOException {
        short[] out = new short[(int) (f.length() / 2)];
        byte[] buf = new byte[65536];
        int pos = 0;
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            while (pos < out.length) {
                int n = Math.min(buf.length, (out.length - pos) * 2);
                in.readFully(buf, 0, n);
                ByteBuffer.wrap(buf, 0, n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out, pos, n / 2);
                pos += n / 2;
            }
        }
        return out;
    }

    public void setNewMusic(File decoded, short[] data, String name) throws IOException {
        for (Take t : takes) new File(dir, t.file).delete();
        takes.clear();
        File target = musicFile();
        target.delete();
        if (!decoded.renameTo(target)) throw new IOException("Gagal menyimpan musik");
        music = data;
        musicName = name;
        save();
    }

    public void delete(Take t) {
        takes.remove(t);
        new File(dir, t.file).delete();
        save();
    }

    public void save() {
        try {
            JSONObject root = new JSONObject().put("musicName", musicName);
            JSONArray arr = new JSONArray();
            for (Take t : takes) {
                arr.put(new JSONObject().put("name", t.name).put("file", t.file).put("start", t.start)
                        .put("latency", t.latency).put("nudge", t.nudgeMs).put("volume", t.volume)
                        .put("muted", t.muted));
            }
            root.put("takes", arr);
            JSONObject s = new JSONObject();
            for (Field f : Settings.class.getFields()) {
                if (!Modifier.isStatic(f.getModifiers())) s.put(f.getName(), f.get(settings));
            }
            root.put("settings", s);
            File tmp = new File(dir, "project.tmp");
            Files.write(tmp.toPath(), root.toString().getBytes(StandardCharsets.UTF_8));
            if (!tmp.renameTo(new File(dir, "project.json"))) tmp.delete();
        } catch (Exception e) {
            android.util.Log.e("StudioCover", "save", e);
        }
    }

    public void load() throws Exception {
        File json = new File(dir, "project.json");
        if (!json.exists()) return;
        JSONObject root = new JSONObject(new String(Files.readAllBytes(json.toPath()), StandardCharsets.UTF_8));
        JSONObject s = root.getJSONObject("settings");
        for (Field f : Settings.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers()) || !s.has(f.getName())) continue;
            if (f.getType() == boolean.class) f.setBoolean(settings, s.getBoolean(f.getName()));
            else f.setFloat(settings, (float) s.getDouble(f.getName()));
        }
        if (!musicFile().exists()) return;
        musicName = root.optString("musicName");
        music = readPcm(musicFile());
        JSONArray arr = root.getJSONArray("takes");
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            File f = new File(dir, o.getString("file"));
            if (!f.exists()) continue;
            Take t = new Take(o.getString("name"), f.getName(), readPcm(f), o.getInt("start"), o.getInt("latency"));
            t.nudgeMs = o.getInt("nudge");
            t.volume = (float) o.getDouble("volume");
            t.muted = o.getBoolean("muted");
            takes.add(t);
        }
    }
}
