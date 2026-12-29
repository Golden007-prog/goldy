package in.goldenskaraoke.sankalp;

/** Host-only mirror of the Android external method. No Android SDK or device is required. */
public final class GoldyRust {
    public interface Encoder { float[] encode(float[] waveform); }
    public native int checkVoice(byte[] wav, String print, String pair, int mode, boolean overlap, Encoder encoder);
}
