package com.studiocover.app.dsp;

/** Semua pengaturan mix. Diubah dari UI, dibaca thread audio. */
public final class Settings {
    public volatile float musicVolume = 0.8f, vocalVolume = 1f;
    public volatile boolean reduceVocal = false;
    // EQ dalam dB: low, mid, high
    public volatile float vocLow, vocMid, vocHigh, musLow, musMid, musHigh;
    public volatile boolean lowCut = true;
    public volatile float reverbMix = 0.2f, reverbSize = 0.5f, reverbDamp = 0.4f;
    public volatile boolean masterOn = true;
    public volatile float comp = 0.35f, gainDb = 0f, ceilingDb = -1f;
}
