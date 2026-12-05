import com.studiocover.app.dsp.*;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

public class DspTest {
    static final int R = 48000;
    static int fails;
    static void check(String name, boolean ok) { System.out.println((ok ? "LULUS " : "GAGAL ") + name); if (!ok) fails++; }

    static float[] render(Settings s, short[] music, List<Take> takes, int frames, int mode) {
        Mixer m = new Mixer(R, s);
        float[] all = new float[frames * 2], b = new float[2048];
        for (int p = 0; p < frames; p += 1024) {
            int n = Math.min(1024, frames - p);
            m.render(music, takes, p, b, n, mode);
            System.arraycopy(b, 0, all, p * 2, n * 2);
        }
        return all;
    }
    static float peak(float[] a, int from) { float p = 0; for (int i = from; i < a.length; i++) p = Math.max(p, Math.abs(a[i])); return p; }
    static Settings flat() { Settings s = new Settings(); s.masterOn = false; s.reverbMix = 0; s.lowCut = false; s.musicVolume = 1; return s; }
    static short[] sine(int frames, int ch, double hz, double amp) {
        short[] d = new short[frames * ch];
        for (int i = 0; i < frames; i++) for (int c = 0; c < ch; c++) d[i * ch + c] = (short) (32767 * amp * Math.sin(2 * Math.PI * hz * i / R));
        return d;
    }

    public static void main(String[] args) throws Exception {
        List<Take> none = new ArrayList<>();
        short[] music = sine(R, 2, 440, 0.5);

        check("mode vokal saja tidak memuat musik", peak(render(flat(), music, none, R, Mixer.VOCAL_ONLY), 0) == 0);
        check("musik terdengar di mode penuh", peak(render(flat(), music, none, R, Mixer.MUSIC_AND_VOCAL), 0) > 0.45f);

        Settings loud = new Settings(); loud.gainDb = 18; loud.comp = 1; loud.vocalVolume = 2;
        List<Take> takes = new ArrayList<>();
        takes.add(new Take("a", "a", sine(R, 1, 300, 0.9), 0, 0));
        check("limiter menahan puncak di -1 dB", peak(render(loud, music, takes, R, 0), 0) <= Master.dbToGain(-1) + 1e-4f);

        short[] click = new short[1000]; click[500] = 30000;
        Take t = new Take("c", "c", click, 2000, 200);
        float[] o = render(flat(), null, Collections.singletonList(t), 4000, Mixer.VOCAL_ONLY);
        check("kompensasi latensi menempatkan vokal tepat", Math.abs(o[2 * 2300]) > 0.8f);
        t.nudgeMs = 10;
        o = render(flat(), null, Collections.singletonList(t), 4000, Mixer.VOCAL_ONLY);
        check("geser +10 ms menunda 480 frame", Math.abs(o[2 * 2780]) > 0.8f);

        Settings eq = flat(); eq.musLow = 12;
        short[] low = sine(R, 2, 50, 0.1);
        float boosted = peak(render(eq, low, none, R, 0), R);
        check("EQ low +12 dB menaikkan 50 Hz sekitar 4x", boosted > 0.35f && boosted < 0.45f);

        Settings rv = flat(); rv.reverbMix = 0.8f; rv.reverbSize = 1;
        short[] hit = new short[10]; hit[0] = 30000;
        float[] tail = render(rv, null, Collections.singletonList(new Take("r", "r", hit, 0, 0)), R * 8, 1);
        float early = peak(Arrays.copyOfRange(tail, R / 5, R), 0), late = peak(tail, R * 14);
        check("reverb punya ekor dan meluruh (tidak meledak)", early > 0.001f && late < early * 0.2f);

        Settings red = flat(); red.reduceVocal = true;
        check("peredam vokal mengurangi suara tengah", peak(render(red, sine(R, 2, 1000, 0.5), none, R, 0), R) < 0.05f);

        ByteArrayOutputStream os = new ByteArrayOutputStream();
        Wav.export(os, R, new Settings(), music, takes, 5000, 0, null);
        byte[] w = os.toByteArray();
        ByteBuffer h = ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN);
        check("header WAV benar", w.length == 44 + 20000 && new String(w, 0, 4).equals("RIFF") && h.getInt(4) == w.length - 8 && h.getInt(40) == 20000 && h.getInt(24) == R);
        System.out.println(fails == 0 ? "SEMUA LULUS" : fails + " GAGAL");
        System.exit(fails == 0 ? 0 : 1);
    }
}
