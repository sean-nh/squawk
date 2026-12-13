package com.walkie.talkie;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Plays a short piece of audio on this phone only, such as a clip you just recorded. */
final class Preview {
    private Preview() {
    }

    static void play(short[] pcm) {
        if (pcm == null || pcm.length == 0) return;
        new Thread(() -> {
            AudioTrack track = null;
            try {
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(Clips.RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(AudioTrack.getMinBufferSize(Clips.RATE,
                                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), pcm.length * 2))
                        .build();
                track.play();
                track.write(pcm, 0, pcm.length);
                Thread.sleep(pcm.length * 1000L / Clips.RATE + 150);
            } catch (RuntimeException | InterruptedException ignored) {
                // Just a preview: nothing to do if it cannot play.
            } finally {
                if (track != null) track.release();
            }
        }, "squawk-preview").start();
    }
}
