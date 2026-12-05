package com.studiocover.app.dsp;

/** Filter biquad (rumus RBJ Audio EQ Cookbook), satu kanal. */
public final class Biquad {
    private double b0 = 1, b1, b2, a1, a2, z1, z2;

    public void lowShelf(double rate, double freq, double db) { shelf(rate, freq, db, false); }
    public void highShelf(double rate, double freq, double db) { shelf(rate, freq, db, true); }

    private void shelf(double rate, double freq, double db, boolean high) {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / rate, c = Math.cos(w);
        double k = 2 * Math.sqrt(a) * Math.sin(w) / 2 * Math.sqrt(2);
        double s = high ? -1 : 1;
        set(a * ((a + 1) - s * (a - 1) * c + k),
            s * 2 * a * ((a - 1) - s * (a + 1) * c),
            a * ((a + 1) - s * (a - 1) * c - k),
            (a + 1) + s * (a - 1) * c + k,
            s * -2 * ((a - 1) + s * (a + 1) * c),
            (a + 1) + s * (a - 1) * c - k);
    }

    public void peak(double rate, double freq, double q, double db) {
        double a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / rate;
        double al = Math.sin(w) / (2 * q), c = Math.cos(w);
        set(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a);
    }

    public void highPass(double rate, double freq) {
        double w = 2 * Math.PI * freq / rate, al = Math.sin(w) / Math.sqrt(2), c = Math.cos(w);
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al);
    }

    public void lowPass(double rate, double freq) {
        double w = 2 * Math.PI * freq / rate, al = Math.sin(w) / Math.sqrt(2), c = Math.cos(w);
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al);
    }

    private void set(double nb0, double nb1, double nb2, double a0, double na1, double na2) {
        b0 = nb0 / a0; b1 = nb1 / a0; b2 = nb2 / a0; a1 = na1 / a0; a2 = na2 / a0;
    }

    public float process(float x) {
        double y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return (float) y;
    }

    public void reset() { z1 = 0; z2 = 0; }
}
