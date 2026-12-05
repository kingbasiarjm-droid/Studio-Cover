package com.studiocover.app.dsp;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

/** Export WAV PCM 16-bit stereo. */
public final class Wav {
    public interface Progress { void update(int percent); }

    public static byte[] header(int rate, int frames) {
        int bytes = frames * 4;
        ByteBuffer b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + bytes);
        b.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        b.putShort((short) 1).putShort((short) 2).putInt(rate).putInt(rate * 4);
        b.putShort((short) 4).putShort((short) 16);
        b.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(bytes);
        return b.array();
    }

    public static void export(OutputStream os, int rate, Settings s, short[] music, List<Take> takes,
                              int frames, int mode, Progress progress) throws IOException {
        Mixer mixer = new Mixer(rate, s);
        os.write(header(rate, frames));
        float[] block = new float[2048];
        ByteBuffer bytes = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        Random dither = new Random(1);
        for (int pos = 0; pos < frames; pos += 1024) {
            int n = Math.min(1024, frames - pos);
            mixer.render(music, takes, pos, block, n, mode);
            bytes.clear();
            for (int i = 0; i < n * 2; i++) {
                float v = block[i] * 32767f + dither.nextFloat() - dither.nextFloat();
                bytes.putShort((short) Math.max(-32768, Math.min(32767, Math.round(v))));
            }
            os.write(bytes.array(), 0, n * 4);
            if (progress != null && pos % (1024 * 50) == 0) progress.update((int) (100L * pos / frames));
        }
        os.flush();
    }
}
