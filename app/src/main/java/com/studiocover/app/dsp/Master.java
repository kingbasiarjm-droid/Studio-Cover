package com.studiocover.app.dsp;

/** Rantai mastering stereo: kompresor, gain keluaran, limiter peak. */
public final class Master {
    private final float attack, release, limRelease;
    private float env, limGain = 1f;

    public Master(int rate) {
        attack = coef(rate, 0.010f);
        release = coef(rate, 0.150f);
        limRelease = coef(rate, 0.080f);
    }

    private static float coef(int rate, float seconds) { return (float) Math.exp(-1.0 / (rate * seconds)); }

    public static float dbToGain(float db) { return (float) Math.pow(10, db / 20f); }

    /**
     * @param buf stereo interleaved
     * @param comp kekuatan kompresor 0..1
     * @param gainDb gain setelah kompresor
     * @param ceilingDb batas puncak (selalu aktif)
     */
    public void process(float[] buf, int frames, float comp, float gainDb, float ceilingDb) {
        float threshDb = -6f - 18f * comp;
        float slope = 1f - 1f / (1f + 3f * comp);
        float makeup = -threshDb * slope * 0.5f;
        float gain = dbToGain(gainDb + (comp > 0 ? makeup : 0));
        float ceil = dbToGain(ceilingDb);
        for (int i = 0; i < frames; i++) {
            float l = buf[2 * i], r = buf[2 * i + 1];
            float level = Math.max(Math.abs(l), Math.abs(r));
            float c = level > env ? attack : release;
            env = level + c * (env - level);
            float g = gain;
            if (comp > 0 && env > 1e-6f) {
                float over = (float) (20 * Math.log10(env)) - threshDb;
                if (over > 0) g *= dbToGain(-over * slope);
            }
            l *= g;
            r *= g;
            float peak = Math.max(Math.abs(l), Math.abs(r));
            limGain = 1f + limRelease * (limGain - 1f);
            if (peak * limGain > ceil) limGain = ceil / peak;
            buf[2 * i] = l * limGain;
            buf[2 * i + 1] = r * limGain;
        }
    }
}
