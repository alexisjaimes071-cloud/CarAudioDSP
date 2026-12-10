package com.alexis.caraudiodsp;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private static final int REQUEST_PICK_AUDIO = 2001;
    private final AudioPlayerEngine playerEngine = new AudioPlayerEngine();
    private TextView txtStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        txtStatus = findViewById(R.id.txtStatus);
        Button btnPickAudio = findViewById(R.id.btnPickAudio);
        Button btnPause = findViewById(R.id.btnPause);
        Button btnStop = findViewById(R.id.btnStop);

        btnPickAudio.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("audio/*");
            startActivityForResult(intent, REQUEST_PICK_AUDIO);
        });

        btnPause.setOnClickListener(v -> {
            playerEngine.togglePause();
            if (playerEngine.isPlaying()) {
                txtStatus.setText(playerEngine.isPaused() ? "Estado: En pausa" : "Estado: DSP + Epicenter ACTIVO (100%)");
            }
        });

        btnStop.setOnClickListener(v -> {
            playerEngine.stopAndRelease();
            txtStatus.setText("Estado: Detenido");
        });

        setupSliders();
    }

    private void setupSliders() {
        SeekBar seekEpiGain = findViewById(R.id.seekEpiGain);
        TextView txtEpiGain = findViewById(R.id.txtEpiGain);
        seekEpiGain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                txtEpiGain.setText("Epicenter Intensidad: " + progress + "%");
                playerEngine.dsp.setEpicenterGain(progress / 100.0f);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        SeekBar seekEpiSweep = findViewById(R.id.seekEpiSweep);
        TextView txtEpiSweep = findViewById(R.id.txtEpiSweep);
        seekEpiSweep.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int hz = 40 + progress;
                txtEpiSweep.setText("Epicenter Sweep (Centro): " + hz + " Hz");
                playerEngine.dsp.setEpicenterSweep(hz);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        SeekBar seekHpf = findViewById(R.id.seekHpf);
        TextView txtHpf = findViewById(R.id.txtHpf);
        seekHpf.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int hz = 20 + progress;
                txtHpf.setText("Filtro Pasa Altas (Corte HPF): " + hz + " Hz");
                playerEngine.dsp.setHpfCutoff(hz);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        SeekBar seekPreamp = findViewById(R.id.seekPreamp);
        TextView txtPreamp = findViewById(R.id.txtPreamp);
        seekPreamp.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float gain = 0.5f + (progress / 100.0f);
                txtPreamp.setText(String.format("Mejora DSP (Ganancia): %.2fx", gain));
                playerEngine.dsp.setPreampGain(gain);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_AUDIO && resultCode == RESULT_OK && data != null) {
            Uri audioUri = data.getData();
            if (audioUri != null) {
                playerEngine.playUri(this, audioUri);
                txtStatus.setText("Estado: DSP + Epicenter ACTIVO (100%)");
            }
        }
    }

    @Override
    protected void onDestroy() {
        // Al salir o cerrar la app, se apaga el audio y el DSP automáticamente
        playerEngine.stopAndRelease();
        super.onDestroy();
    }
}