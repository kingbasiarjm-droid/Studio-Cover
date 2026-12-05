package com.studiocover.app.dsp;

/** Reverb Schroeder/Moorer: 4 comb paralel + 2 all-pass per kanal. Hanya keluaran "wet". */
public final class Reverb {
    private final Line[][] combs = new Line[2][4];
    private final Line[][] passes = new Line[2][2];
    private float feedback = 0.8f, damp = 0.3f;

    private static final class Line {
        final float[] buf; int i; float lp;
        Line(int n) { buf = new float[n]; }
    }

    public Reverb(int rate) {
        int[] comb = {1557, 1617, 1491, 1422};   // sampel pada 44,1 kHz
        int[] pass = {556, 441};
        for (int ch = 0; ch < 2; ch++) {
            for (int k = 0; k < 4; k++) combs[ch][k] = new Line((int) ((comb[k] + ch * 23L) * rate / 44100));
            for (int k = 0; k < 2; k++) passes[ch][k] = new Line((int) ((pass[k] + ch * 23L) * rate / 44100));
        }
    }

    /** size dan damping bernilai 0..1 */
    public void set(float size, float damping) {
        feedback = 0.70f + 0.27f * size;
        damp = 0.05f + 0.75f * damping;
    }

    public float process(int ch, float in) {
        float x = in * 0.15f, out = 0;
        for (Line c : combs[ch]) {
            float y = c.buf[c.i];
            c.lp = y * (1 - damp) + c.lp * damp;
            c.buf[c.i] = x + c.lp * feedback;
            if (++c.i == c.buf.length) c.i = 0;
            out += y;
        }
        for (Line a : passes[ch]) {
            float d = a.buf[a.i];
            a.buf[a.i] = out + d * 0.5f;
            out = d - out;
            if (++a.i == a.buf.length) a.i = 0;
        }
        return out;
    }
}
