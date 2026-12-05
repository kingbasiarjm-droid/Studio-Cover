package com.studiocover.app.dsp;

import java.util.List;

/** Dipakai untuk preview dan export, sehingga hasil export sama dengan yang didengar. */
public final class Mixer {
    public static final int MUSIC_AND_VOCAL = 0, VOCAL_ONLY = 1;

    private final int rate;
    private final Settings s;
    private final Biquad[][] mus = new Biquad[2][3];
    private final Biquad[] voc = new Biquad[3];
    private final Biquad cut = new Biquad(), bassKeep = new Biquad();
    private final Reverb reverb;
    private final Master master;

    public Mixer(int rate, Settings s) {
        this.rate = rate;
        this.s = s;
        for (int k = 0; k < 3; k++) {
            voc[k] = new Biquad();
            mus[0][k] = new Biquad();
            mus[1][k] = new Biquad();
        }
        reverb = new Reverb(rate);
        master = new Master(rate);
        cut.highPass(rate, 90);
        bassKeep.lowPass(rate, 160);
    }

    private void eq(Biquad[] f, float low, float mid, float high) {
        f[0].lowShelf(rate, 200, low);
        f[1].peak(rate, 1500, 0.8, mid);
        f[2].highShelf(rate, 6000, high);
    }

    /**
     * Render satu blok stereo mulai dari posisi lagu {@code pos}.
     * @param music stereo interleaved, boleh null
     */
    public void render(short[] music, List<Take> takes, int pos, float[] out, int frames, int mode) {
        eq(voc, s.vocLow, s.vocMid, s.vocHigh);
        eq(mus[0], s.musLow, s.musMid, s.musHigh);
        eq(mus[1], s.musLow, s.musMid, s.musHigh);
        reverb.set(s.reverbSize, s.reverbDamp);
        float mv = s.musicVolume, vv = s.vocalVolume, wet = s.reverbMix;
        boolean reduce = s.reduceVocal, lowCut = s.lowCut;

        for (int i = 0; i < frames; i++) {
            int p = pos + i;
            float v = 0;
            for (Take t : takes) {
                if (t.muted) continue;
                int j = t.indexAt(p, rate);
                if (p >= t.start && j >= 0 && j < t.data.length) v += t.data[j] / 32768f * t.volume;
            }
            if (lowCut) v = cut.process(v);
            for (Biquad f : voc) v = f.process(v);
            v *= vv;

            float l = 0, r = 0;
            if (mode == MUSIC_AND_VOCAL && music != null) {
                if (2 * p + 1 < music.length) {
                    l = music[2 * p] / 32768f;
                    r = music[2 * p + 1] / 32768f;
                }
                if (reduce) {
                    // Buang bagian tengah (mid) di atas 160 Hz; bass tetap dipertahankan.
                    float mid = (l + r) * 0.5f, side = (l - r) * 0.5f;
                    float bass = bassKeep.process(mid);
                    l = bass + side;
                    r = bass - side;
                }
                for (Biquad f : mus[0]) l = f.process(l);
                for (Biquad f : mus[1]) r = f.process(r);
                l *= mv;
                r *= mv;
            }
            out[2 * i] = l + v + reverb.process(0, v) * wet;
            out[2 * i + 1] = r + v + reverb.process(1, v) * wet;
        }
        if (s.masterOn) master.process(out, frames, s.comp, s.gainDb, s.ceilingDb);
        else master.process(out, frames, 0, 0, -0.1f);
    }
}
