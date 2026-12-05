package com.studiocover.app.dsp;

/** Satu layer vokal (mono). Hanya berisi sinyal mikrofon. */
public final class Take {
    public final String file;
    public final short[] data;
    /** Posisi lagu (frame) saat rekaman dimulai. */
    public final int start;
    /** Jumlah frame awal rekaman yang dilewati (kompensasi latensi otomatis). */
    public final int latency;
    public volatile int nudgeMs;
    public volatile float volume = 1f;
    public volatile boolean muted;
    public String name;

    public Take(String name, String file, short[] data, int start, int latency) {
        this.name = name;
        this.file = file;
        this.data = data;
        this.start = start;
        this.latency = latency;
    }

    /** Indeks sampel rekaman untuk posisi lagu. nudge positif = vokal terdengar lebih lambat. */
    public int indexAt(int songFrame, int rate) {
        return songFrame - start + latency - (int) ((long) nudgeMs * rate / 1000);
    }
}
