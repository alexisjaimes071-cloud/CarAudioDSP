package com.alexis.caraudiodsp;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

public class AudioPlayerEngine {
    public final DspProcessor dsp = new DspProcessor(44100);
    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private final AtomicBoolean isPaused = new AtomicBoolean(false);
    private Thread playbackThread;

    public void playUri(Context context, Uri audioUri) {
        stopAndRelease();

        isRunning.set(true);
        isPaused.set(false);
        dsp.resetStates();

        playbackThread = new Thread(() -> decodeAndPlayLoop(context.getApplicationContext(), audioUri));
        playbackThread.start();
    }

    public void togglePause() {
        if (isRunning.get()) {
            isPaused.set(!isPaused.get());
        }
    }

    public boolean isPaused() {
        return isPaused.get();
    }

    public boolean isPlaying() {
        return isRunning.get();
    }

    public void stopAndRelease() {
        isRunning.set(false);
        isPaused.set(false);
        if (playbackThread != null) {
            try {
                playbackThread.join(500);
            } catch (InterruptedException ignored) {}
            playbackThread = null;
        }
    }

    private void decodeAndPlayLoop(Context context, Uri audioUri) {
        ParcelFileDescriptor pfd = null;
        MediaExtractor extractor = null;
        MediaCodec codec = null;
        AudioTrack audioTrack = null;

        try {
            pfd = context.getContentResolver().openFileDescriptor(audioUri, "r");
            if (pfd == null) return;

            extractor = new MediaExtractor();
            extractor.setDataSource(pfd.getFileDescriptor());

            int audioTrackIndex = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrackIndex = i;
                    format = f;
                    break;
                }
            }

            if (audioTrackIndex == -1 || format == null) return;

            extractor.selectTrack(audioTrackIndex);
            String mime = format.getString(MediaFormat.KEY_MIME);
            int sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);

            dsp.setSampleRate(sampleRate);
            audioTrack = createAudioTrack(sampleRate, channelCount);
            audioTrack.play();

            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;

            while (isRunning.get()) {
                if (isPaused.get()) {
                    if (audioTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack.pause();
                    }
                    Thread.sleep(30);
                    continue;
                } else if (audioTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                    audioTrack.play();
                }

                if (!inputDone) {
                    int inIndex = codec.dequeueInputBuffer(10000);
                    if (inIndex >= 0) {
                        ByteBuffer inputBuffer = codec.getInputBuffer(inIndex);
                        if (inputBuffer != null) {
                            int sampleSize = extractor.readSampleData(inputBuffer, 0);
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.getSampleTime(), 0);
                                extractor.advance();
                            }
                        }
                    }
                }

                int outIndex = codec.dequeueOutputBuffer(info, 10000);
                if (outIndex >= 0) {
                    ByteBuffer outputBuffer = codec.getOutputBuffer(outIndex);
                    if (outputBuffer != null && info.size > 0) {
                        outputBuffer.position(info.offset);
                        outputBuffer.limit(info.offset + info.size);

                        ShortBuffer shortBuffer = outputBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                        short[] pcm = new short[shortBuffer.remaining()];
                        shortBuffer.get(pcm);

                        dsp.processBuffer(pcm, pcm.length, channelCount);
                        audioTrack.write(pcm, 0, pcm.length);
                    }
                    codec.releaseOutputBuffer(outIndex, false);

                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat newFormat = codec.getOutputFormat();
                    int newRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    int newChannels = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (newRate != sampleRate || newChannels != channelCount) {
                        sampleRate = newRate;
                        channelCount = newChannels;
                        dsp.setSampleRate(sampleRate);
                        audioTrack.stop();
                        audioTrack.release();
                        audioTrack = createAudioTrack(sampleRate, channelCount);
                        audioTrack.play();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            isRunning.set(false);
            try { if (codec != null) { codec.stop(); codec.release(); } } catch (Exception ignored) {}
            try { if (extractor != null) { extractor.release(); } } catch (Exception ignored) {}
            try { if (audioTrack != null) { audioTrack.stop(); audioTrack.release(); } } catch (Exception ignored) {}
            try { if (pfd != null) { pfd.close(); } } catch (Exception ignored) {}
        }
    }

    private AudioTrack createAudioTrack(int sampleRate, int channelCount) {
        int channelConfig = (channelCount >= 2) ? AudioFormat.CHANNEL_OUT_STEREO : AudioFormat.CHANNEL_OUT_MONO;
        int minBuffer = AudioTrack.getMinBufferSize(sampleRate, channelConfig, AudioFormat.ENCODING_PCM_16BIT);

        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelConfig)
                        .build())
                .setBufferSizeInBytes(minBuffer * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
    }
}