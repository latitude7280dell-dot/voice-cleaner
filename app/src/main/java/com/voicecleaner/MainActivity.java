package com.voicecleaner;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.NoiseSuppressor;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int REQUEST_MIC = 41;
    private static final int SAMPLE_RATE = 48000;
    private volatile boolean running = false;
    private Thread audioThread;
    private AudioRecord recorder;
    private AudioTrack player;
    private NoiseSuppressor noiseSuppressor;
    private AudioManager audioManager;
    private int previousAudioMode = AudioManager.MODE_NORMAL;
    private TextView status;
    private Button toggle;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(28, 36, 28, 36);
        root.setBackgroundColor(Color.rgb(17, 20, 25));

        TextView title = new TextView(this);
        title.setText("VOICE CLEANER");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.08f);
        root.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView subtitle = new TextView(this);
        subtitle.setText("Real-time microphone noise suppression");
        subtitle.setTextColor(Color.LTGRAY);
        subtitle.setTextSize(15);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = 14;
        root.addView(subtitle, subParams);

        status = new TextView(this);
        status.setText("Ready. Connect headphones before starting.");
        status.setTextColor(Color.rgb(170, 210, 255));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(8, 32, 8, 32);
        root.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        toggle = new Button(this);
        toggle.setText("START CLEANING");
        toggle.setOnClickListener(v -> {
            if (running) stopAudio();
            else requestOrStart();
        });
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.topMargin = 12;
        root.addView(toggle, buttonParams);

        TextView note = new TextView(this);
        note.setText("Use headphones to prevent feedback. Noise suppression depends on your Android device; some devices may not provide this effect.");
        note.setTextColor(Color.GRAY);
        note.setTextSize(13);
        note.setGravity(Gravity.CENTER);
        note.setPadding(8, 28, 8, 0);
        root.addView(note, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private void requestOrStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
        } else {
            startAudio();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_MIC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) startAudio();
            else status.setText("Microphone permission is required.");
        }
    }

    private void startAudio() {
        if (running) return;
        int inputMin = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int outputMin = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (inputMin <= 0 || outputMin <= 0) {
            status.setText("This device does not support the required audio format.");
            return;
        }
        try {
            int inputBuffer = Math.max(inputMin * 2, 4096);
            int outputBuffer = Math.max(outputMin * 2, 4096);
            recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, inputBuffer);
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("Microphone could not be initialized");

            player = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(outputBuffer)
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            if (player.getState() != AudioTrack.STATE_INITIALIZED) throw new IllegalStateException("Audio output could not be initialized");

            boolean suppressionEnabled = false;
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.getAudioSessionId());
                if (noiseSuppressor != null) {
                    noiseSuppressor.setEnabled(true);
                    suppressionEnabled = noiseSuppressor.getEnabled();
                }
            }

            previousAudioMode = audioManager.getMode();
            audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
            recorder.startRecording();
            player.play();
            running = true;
            toggle.setText("STOP");
            status.setText(suppressionEnabled ? "Noise suppression active · Live monitoring" : "Live monitoring · Device noise suppression unavailable");
            audioThread = new Thread(this::processAudio, "VoiceCleaner-Audio");
            audioThread.start();
        } catch (Exception e) {
            status.setText("Could not start audio: " + e.getMessage());
            stopAudio();
        }
    }

    private void processAudio() {
        short[] buffer = new short[1024];
        while (running) {
            int count = recorder.read(buffer, 0, buffer.length);
            if (count > 0 && running) player.write(buffer, 0, count, AudioTrack.WRITE_BLOCKING);
            else if (count < 0) break;
        }
        if (running) runOnUiThread(this::stopAudio);
    }

    private void stopAudio() {
        running = false;
        try { if (recorder != null) recorder.stop(); } catch (Exception ignored) { }
        try { if (player != null) player.pause(); } catch (Exception ignored) { }
        try { if (noiseSuppressor != null) noiseSuppressor.release(); } catch (Exception ignored) { }
        try { if (recorder != null) recorder.release(); } catch (Exception ignored) { }
        try { if (player != null) player.release(); } catch (Exception ignored) { }
        noiseSuppressor = null;
        recorder = null;
        player = null;
        if (audioManager != null) audioManager.setMode(previousAudioMode);
        if (toggle != null) toggle.setText("START CLEANING");
        if (status != null) status.setText("Stopped. Connect headphones before starting again.");
    }

    @Override protected void onDestroy() {
        stopAudio();
        super.onDestroy();
    }
}
