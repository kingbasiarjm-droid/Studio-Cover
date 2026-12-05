package com.studiocover.app.audio;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import com.studiocover.app.dsp.Mixer;
import com.studiocover.app.dsp.Take;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/**
 * Playback dan rekam. Rekaman hanya membaca mikrofon; hasil mix tidak pernah ditulis ke take.
 */
public final class Engine {
    public interface Listener {
        /** Dipanggil di thread UI. take null bila tidak merekam; error null bila sukses. */
        void onStopped(Take take, String error);
    }

    private static final int RATE = Project.RATE, BLOCK = 1024;

    private final Context ctx;
    private final Project project;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Thread playThread;
    private volatile boolean running;
    private volatile boolean recording;
    private volatile int position;
    private volatile long recStartNanos;
    private volatile String recError;

    public Engine(Context ctx, Project project) {
        this.ctx = ctx;
        this.project = project;
    }

    public boolean isRunning() { return running; }
    public boolean isRecording() { return running && recording; }
    public int position() { return position; }

    public void seek(int frame) {
        if (!running) position = Math.max(0, Math.min(frame, project.musicFrames()));
    }

    public void start(boolean record, Listener listener) {
        if (running || project.music == null) return;
        if (playThread != null) join(playThread);
        if (position >= project.musicFrames()) position = 0;
        running = true;
        recording = record;
        recStartNanos = 0;
        recError = null;
        final int from = position;
        playThread = new Thread(() -> run(from, record, listener), "playback");
        playThread.start();
    }

    public void stop() {
        running = false;
        if (playThread != null) join(playThread);
    }

    private static void join(Thread t) {
        try { t.join(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private void run(int from, boolean record, Listener listener) {
        String error = null;
        AudioTrack track = null;
        Thread recThread = null;
        long playStartNanos = 0;
        File takeFile = record ? new File(project.dir, "take_" + System.currentTimeMillis() + ".pcm") : null;
        try {
            if (record) {
                AudioRecord rec = openMic();
                recThread = new Thread(() -> capture(rec, takeFile), "record");
                recThread.start();
            }
            int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(Math.max(min, BLOCK * 16))
                    .build();
            Mixer mixer = new Mixer(RATE, project.settings);
            float[] mix = new float[BLOCK * 2];
            short[] pcm = new short[BLOCK * 2];
            AudioTimestamp ts = new AudioTimestamp();
            int end = record ? project.musicFrames() : project.totalFrames();
            int pos = from;
            track.play();
            while (running && pos < end && recError == null) {
                mixer.render(project.music, project.takes, pos, mix, BLOCK, Mixer.MUSIC_AND_VOCAL);
                for (int i = 0; i < pcm.length; i++) {
                    pcm[i] = (short) Math.max(-32768, Math.min(32767, Math.round(mix[i] * 32767f)));
                }
                int n = track.write(pcm, 0, pcm.length);
                if (n < 0) throw new IllegalStateException("Output audio error " + n);
                pos += BLOCK;
                position = Math.min(pos, project.musicFrames());
                if (track.getTimestamp(ts) && ts.framePosition > 0) {
                    playStartNanos = ts.nanoTime - ts.framePosition * 1_000_000_000L / RATE;
                }
            }
        } catch (Exception e) {
            error = e.getMessage();
        } finally {
            running = false;
            if (track != null) {
                try { track.pause(); track.flush(); } catch (IllegalStateException ignored) { }
                track.release();
            }
        }
        if (recThread != null) join(recThread);
        if (recError != null) error = recError;

        Take take = null;
        if (record && takeFile.exists()) {
            try {
                short[] data = Project.readPcm(takeFile);
                if (data.length > RATE / 2) {
                    take = new Take("Vokal " + (project.takes.size() + 1), takeFile.getName(), data, from,
                            latencyFrames(playStartNanos, recStartNanos));
                    project.takes.add(take);
                    project.save();
                } else {
                    takeFile.delete();
                }
            } catch (Exception | OutOfMemoryError e) {
                error = "Gagal membaca rekaman: " + e.getMessage();
            }
        }
        final Take result = take;
        final String message = error;
        ui.post(() -> listener.onStopped(result, message));
    }

    /** Selisih antara saat musik terdengar dan saat mikrofon mulai merekam. */
    private static int latencyFrames(long playStart, long recStart) {
        if (playStart != 0 && recStart != 0) {
            long frames = (playStart - recStart) * RATE / 1_000_000_000L;
            if (frames > -RATE / 10 && frames < RATE) return (int) frames;
        }
        return RATE * 150 / 1000; // perkiraan bila perangkat tidak memberi timestamp
    }

    @SuppressLint("MissingPermission") // izin dicek di MainActivity
    private AudioRecord openMic() {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 4, RATE));
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
            rec.release();
            throw new IllegalStateException("Mikrofon tidak bisa dibuka");
        }
        // Mik headset kabel/USB dipakai otomatis; mik Bluetooth dihindari (kualitas rendah, delay besar).
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        AudioDeviceInfo builtIn = null;
        boolean wired = false;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_MIC && builtIn == null) builtIn = d;
            if (d.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET || d.getType() == AudioDeviceInfo.TYPE_USB_HEADSET
                    || d.getType() == AudioDeviceInfo.TYPE_USB_DEVICE) wired = true;
        }
        if (!wired && builtIn != null) rec.setPreferredDevice(builtIn);
        rec.startRecording();
        if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
            rec.release();
            throw new IllegalStateException("Mikrofon sedang dipakai aplikasi lain");
        }
        return rec;
    }

    private void capture(AudioRecord rec, File file) {
        byte[] buf = new byte[4096];
        AudioTimestamp ts = new AudioTimestamp();
        try (OutputStream os = new FileOutputStream(file)) {
            while (running) {
                int n = rec.read(buf, 0, buf.length);
                if (n < 0) throw new IllegalStateException("Mikrofon error " + n);
                os.write(buf, 0, n);
                if (rec.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                    recStartNanos = ts.nanoTime - ts.framePosition * 1_000_000_000L / RATE;
                }
            }
        } catch (Exception e) {
            recError = e.getMessage();
        } finally {
            rec.release();
        }
    }
}
