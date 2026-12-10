package com.alexis.caraudiodsp;

public class DspProcessor {
    private int sampleRate;

    // Coeficientes Filtro Pasa Altas (HPF Biquad) + estados independientes L y R
    private double hpfB0, hpfB1, hpfB2, hpfA1, hpfA2;
    private double hpfX1L = 0, hpfX2L = 0, hpfY1L = 0, hpfY2L = 0;
    private double hpfX1R = 0, hpfX2R = 0, hpfY1R = 0, hpfY2R = 0;

    // Coeficientes Filtro Pasa Banda (Epicenter)
    private double bpfB0, bpfB1, bpfB2, bpfA1, bpfA2;
    private double bpfX1 = 0, bpfX2 = 0, bpfY1 = 0, bpfY2 = 0;

    // Coeficientes Filtro Pasa Bajas (Suavizado de sub-octava)
    private double lpfB0, lpfB1, lpfB2, lpfA1, lpfA2;
    private double lpfX1 = 0, lpfX2 = 0, lpfY1 = 0, lpfY2 = 0;

    // Estado del sintetizador sub-armónico
    private double prevBandSample = 0;
    private double subOctaveSign = 1.0;
    private double envelope = 0.0;

    // Parámetros ajustables en tiempo real
    private float hpfCutoffHz = 35.0f;
    private float epicenterSweepHz = 65.0f;
    private float epicenterGain = 0.0f;
    private float preampGain = 1.0f;

    public DspProcessor(int sampleRate) {
        this.sampleRate = sampleRate;
        updateHpfCoefficients();
        updateEpicenterCoefficients();
    }

    public synchronized void setSampleRate(int newSampleRate) {
        if (newSampleRate > 0 && this.sampleRate != newSampleRate) {
            this.sampleRate = newSampleRate;
            resetStates();
            updateHpfCoefficients();
            updateEpicenterCoefficients();
        }
    }

    public synchronized void resetStates() {
        hpfX1L = hpfX2L = hpfY1L = hpfY2L = 0;
        hpfX1R = hpfX2R = hpfY1R = hpfY2R = 0;
        bpfX1 = bpfX2 = bpfY1 = bpfY2 = 0;
        lpfX1 = lpfX2 = lpfY1 = lpfY2 = 0;
        prevBandSample = 0;
        subOctaveSign = 1.0;
        envelope = 0.0;
    }

    public synchronized void setHpfCutoff(float hz) {
        this.hpfCutoffHz = Math.max(20.0f, Math.min(200.0f, hz));
        updateHpfCoefficients();
    }

    public synchronized void setEpicenterSweep(float hz) {
        this.epicenterSweepHz = Math.max(35.0f, Math.min(110.0f, hz));
        updateEpicenterCoefficients();
    }

    public synchronized void setEpicenterGain(float gain) {
        this.epicenterGain = Math.max(0.0f, Math.min(2.0f, gain));
    }

    public synchronized void setPreampGain(float gain) {
        this.preampGain = Math.max(0.5f, Math.min(2.0f, gain));
    }

    private void updateHpfCoefficients() {
        double w0 = 2.0 * Math.PI * hpfCutoffHz / sampleRate;
        double cosW0 = Math.cos(w0);
        double alpha = Math.sin(w0) / (2.0 * 0.7071);

        double a0 = 1.0 + alpha;
        hpfB0 = ((1.0 + cosW0) / 2.0) / a0;
        hpfB1 = (-(1.0 + cosW0)) / a0;
        hpfB2 = ((1.0 + cosW0) / 2.0) / a0;
        hpfA1 = (-2.0 * cosW0) / a0;
        hpfA2 = (1.0 - alpha) / a0;
    }

    private void updateEpicenterCoefficients() {
        double centerFreq = epicenterSweepHz * 1.5;
        double w0 = 2.0 * Math.PI * centerFreq / sampleRate;
        double alpha = Math.sin(w0) / (2.0 * 2.5);

        double a0 = 1.0 + alpha;
        bpfB0 = alpha / a0;
        bpfB1 = 0.0;
        bpfB2 = -alpha / a0;
        bpfA1 = (-2.0 * Math.cos(w0)) / a0;
        bpfA2 = (1.0 - alpha) / a0;

        double lpfFreq = epicenterSweepHz * 1.1;
        double wLpf = 2.0 * Math.PI * lpfFreq / sampleRate;
        double cosLpf = Math.cos(wLpf);
        double alphaLpf = Math.sin(wLpf) / (2.0 * 0.7071);

        double a0Lpf = 1.0 + alphaLpf;
        lpfB0 = ((1.0 - cosLpf) / 2.0) / a0Lpf;
        lpfB1 = (1.0 - cosLpf) / a0Lpf;
        lpfB2 = ((1.0 - cosLpf) / 2.0) / a0Lpf;
        lpfA1 = (-2.0 * cosLpf) / a0Lpf;
        lpfA2 = (1.0 - alphaLpf) / a0Lpf;
    }

    private double computeEpicenterSub(double monoInput) {
        double bandOut = bpfB0 * monoInput + bpfB1 * bpfX1 + bpfB2 * bpfX2
                - bpfA1 * bpfY1 - bpfA2 * bpfY2;
        bpfX2 = bpfX1; bpfX1 = monoInput;
        bpfY2 = bpfY1; bpfY1 = bandOut;

        double absBand = Math.abs(bandOut);
        if (absBand > envelope) {
            envelope = 0.95 * envelope + 0.05 * absBand;
        } else {
            envelope = 0.999 * envelope + 0.001 * absBand;
        }

        if (prevBandSample <= 0 && bandOut > 0) {
            subOctaveSign = -subOctaveSign;
        }
        prevBandSample = bandOut;

        double rawSub = subOctaveSign * envelope * 2.5;

        double cleanSub = lpfB0 * rawSub + lpfB1 * lpfX1 + lpfB2 * lpfX2
                - lpfA1 * lpfY1 - lpfA2 * lpfY2;
        lpfX2 = lpfX1; lpfX1 = rawSub;
        lpfY2 = lpfY1; lpfY1 = cleanSub;

        return cleanSub * epicenterGain;
    }

    public synchronized void processBuffer(short[] buffer, int length, int channels) {
        if (channels == 2) {
            for (int i = 0; i + 1 < length; i += 2) {
                double left = buffer[i] / 32768.0;
                double right = buffer[i + 1] / 32768.0;

                double sub = computeEpicenterSub(0.5 * (left + right));

                double mixL = (left * preampGain) + sub;
                double mixR = (right * preampGain) + sub;

                double outL = hpfB0 * mixL + hpfB1 * hpfX1L + hpfB2 * hpfX2L
                        - hpfA1 * hpfY1L - hpfA2 * hpfY2L;
                hpfX2L = hpfX1L; hpfX1L = mixL;
                hpfY2L = hpfY1L; hpfY1L = outL;

                double outR = hpfB0 * mixR + hpfB1 * hpfX1R + hpfB2 * hpfX2R
                        - hpfA1 * hpfY1R - hpfA2 * hpfY2R;
                hpfX2R = hpfX1R; hpfX1R = mixR;
                hpfY2R = hpfY1R; hpfY1R = outR;

                buffer[i] = (short) (Math.tanh(outL) * 32767.0);
                buffer[i + 1] = (short) (Math.tanh(outR) * 32767.0);
            }
        } else {
            for (int i = 0; i < length; i++) {
                double input = buffer[i] / 32768.0;
                double sub = computeEpicenterSub(input);
                double mixed = (input * preampGain) + sub;

                double out = hpfB0 * mixed + hpfB1 * hpfX1L + hpfB2 * hpfX2L
                        - hpfA1 * hpfY1L - hpfA2 * hpfY2L;
                hpfX2L = hpfX1L; hpfX1L = mixed;
                hpfY2L = hpfY1L; hpfY1L = out;

                buffer[i] = (short) (Math.tanh(out) * 32767.0);
            }
        }
    }
}