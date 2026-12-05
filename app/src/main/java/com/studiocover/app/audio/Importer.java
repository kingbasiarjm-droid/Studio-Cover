package com.studiocover.app.audio;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Decode MP3/M4A/WAV/OGG/FLAC menjadi PCM 16-bit stereo 48 kHz. */
public final class Importer {
    private static final int MAX_FRAMES = Project.RATE * 60 * 10;

    public static void decode(Context ctx, Uri uri, File out) throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(out))) {
            ex.setDataSource(ctx, uri, null);
            MediaFormat format = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    ex.selectTrack(i);
                    format = f;
                    break;
                }
            }
            if (format == null) throw new IOException("File ini tidak berisi audio");
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int encoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                    ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;

            Resampler res = new Resampler(rate, os);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if ("audio/raw".equals(mime)) {
                // WAV: data sudah PCM, tidak perlu codec.
                ByteBuffer in = ByteBuffer.allocateDirect(1 << 18);
                int n;
                while ((n = ex.readSampleData(in, 0)) > 0) {
                    in.position(0).limit(n);
                    feed(res, in.slice().order(ByteOrder.LITTLE_ENDIAN), channels, encoding);
                    in.clear();
                    ex.advance();
                }
            } else {
                codec = MediaCodec.createDecoderByType(mime);
                codec.configure(format, null, null, 0);
                codec.start();
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                boolean inputDone = false;
                int idle = 0;
                while (true) {
                    if (!inputDone) {
                        int i = codec.dequeueInputBuffer(10000);
                        if (i >= 0) {
                            int n = ex.readSampleData(codec.getInputBuffer(i), 0);
                            if (n < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                codec.queueInputBuffer(i, 0, n, ex.getSampleTime(), 0);
                                ex.advance();
                            }
                        }
                    }
                    int o = codec.dequeueOutputBuffer(info, 10000);
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat f = codec.getOutputFormat();
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING);
                        res.setRate(rate);
                    } else if (o >= 0) {
                        idle = 0;
                        ByteBuffer b = codec.getOutputBuffer(o);
                        b.position(info.offset).limit(info.offset + info.size);
                        feed(res, b.slice().order(ByteOrder.nativeOrder()), channels, encoding);
                        codec.releaseOutputBuffer(o, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                    } else if (inputDone && ++idle > 500) {
                        throw new IOException("Decoder berhenti merespons");
                    }
                }
            }
            if (res.written == 0) throw new IOException("Audio kosong atau tidak didukung");
        } finally {
            if (codec != null) codec.release();
            ex.release();
        }
    }

    private static void feed(Resampler res, ByteBuffer b, int channels, int encoding) throws IOException {
        int size;
        if (encoding == AudioFormat.ENCODING_PCM_16BIT) size = 2;
        else if (encoding == AudioFormat.ENCODING_PCM_FLOAT) size = 4;
        else throw new IOException("Format PCM tidak didukung. Ubah file ke WAV 16-bit atau MP3.");
        int frames = b.remaining() / (size * channels);
        for (int i = 0; i < frames; i++) {
            int at = i * channels * size;
            float l = size == 2 ? b.getShort(at) / 32768f : b.getFloat(at);
            float r = l;
            if (channels > 1) r = size == 2 ? b.getShort(at + size) / 32768f : b.getFloat(at + size);
            res.push(l, r);
        }
        if (res.written > MAX_FRAMES) throw new IOException("Lagu terlalu panjang (maksimal 10 menit)");
    }

    /** Ubah sample rate dengan interpolasi linear. */
    private static final class Resampler {
        private final OutputStream os;
        private double step, t;
        private float pl, pr;
        private boolean first = true;
        int written;

        Resampler(int rate, OutputStream os) {
            this.os = os;
            setRate(rate);
        }

        void setRate(int rate) { step = (double) rate / Project.RATE; }

        void push(float l, float r) throws IOException {
            if (first) {
                pl = l;
                pr = r;
                first = false;
                return;
            }
            while (t < 1) {
                put((float) (pl + (l - pl) * t));
                put((float) (pr + (r - pr) * t));
                written++;
                t += step;
            }
            t -= 1;
            pl = l;
            pr = r;
        }

        private void put(float v) throws IOException {
            int s = Math.max(-32768, Math.min(32767, Math.round(v * 32768f)));
            os.write(s);
            os.write(s >> 8);
        }
    }
}
