import ai.onnxruntime.OrtSession;
import in.goldenskaraoke.sankalp.ConcurrentSpeech;
import in.goldenskaraoke.sankalp.GoldyRust;
import in.goldenskaraoke.sankalp.brain.SpeechSegmenter;
import in.goldenskaraoke.sankalp.brain.HandsFreePolicy;
import in.goldenskaraoke.sankalp.brain.WakeTemplate;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Test-only pipe to the existing Kotlin replay and JVM CPU model. Never packaged in the app. */
final class VoiceReference {
    private static final DataInputStream in = new DataInputStream(new BufferedInputStream(System.in));
    private static final DataOutputStream out = new DataOutputStream(new BufferedOutputStream(System.out));
    private static SpeakerReplay.Owner owner;
    private static WakeTemplate template;
    private static GoldyRust jni;
    private static String storedPrint, storedPair;

    private static short[] samples() throws IOException {
        int length = in.readInt();
        if (length < 46 || length > 2080044) throw new IOException("Invalid test input");
        byte[] wav = in.readNBytes(length);
        short[] pcm = SpeakerReplay.decode(Arrays.copyOfRange(wav, 44, length));
        if (!Arrays.equals(wav, SpeakerReplay.wav(pcm))) throw new IOException("WAV mismatch");
        return pcm;
    }

    private static void enroll() throws IOException {
        short[] pcm = samples();
        float[] print = SpeakerReplay.policy.extractVoiceprint(pcm, 32);
        float[] pair = SpeakerReplay.gate.enrol(pcm, SpeakerReplay::encode);
        if (print == null || pair == null) throw new IOException("Enrollment failed");
        StringJoiner text = new StringJoiner(",", "[", "]");
        for (float value : print) text.add(String.format(Locale.ROOT, "%.5f", value));
        owner = new SpeakerReplay.Owner(SpeakerReplay.policy.decodePrint(text.toString()), pair);
        ByteBuffer bytes = ByteBuffer.allocate(pair.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        bytes.asFloatBuffer().put(pair);
        storedPrint = text.toString();
        storedPair = Base64.getEncoder().encodeToString(bytes.array());
        out.writeUTF(storedPrint);
        out.writeUTF(storedPair);
    }

    private static void evaluate() throws IOException {
        short[] pcm = samples();
        float[] probe = SpeakerReplay.policy.extractVoiceprint(pcm, 5);
        boolean passed = probe != null && SpeakerReplay.policy.similarity(owner.print(), probe) >= HandsFreePolicy.MIN_SIMILARITY
                && SpeakerReplay.gate.accepts(owner.pair(), pcm, SpeakerReplay::encode);
        int command = !passed ? 0 : ConcurrentSpeech.INSTANCE.suspected(pcm) ? 4 : 1;
        boolean wake = owner.wake(pcm);
        boolean stop = owner.stop(pcm);
        if (jni != null) {
            int[] verdicts = {command, wake ? 2 : 0, stop ? 3 : 0};
            for (int mode = 1; mode <= 3; mode++) {
                int result = jni.checkVoice(SpeakerReplay.wav(pcm), storedPrint, storedPair,
                        mode, true, SpeakerReplay::encode);
                if (result != verdicts[mode - 1]) throw new IOException("JNI mismatch for mode " + mode);
            }
        }
        out.writeByte(command);
        out.writeBoolean(wake);
        out.writeBoolean(stop);
    }

    private static void setup() throws IOException {
        var calibration = new WakeTemplate.Calibration();
        short[] a = samples(), b = samples();
        calibration.add(SpeakerReplay.wav(a), ignored -> owner.wake(a));
        var result = calibration.add(SpeakerReplay.wav(b), ignored -> owner.wake(b));
        template = result instanceof WakeTemplate.Setup.Ready ready ? ready.getTemplate() : null;
        out.writeUTF(template == null ? "" : template.serialize());
    }

    private static void stream(boolean stop) throws IOException {
        short[] pcm = samples();
        var stream = new SpeechSegmenter(onset -> 6);
        stream.setEarlyWakeEnabled(true);
        stream.setWakeFirst(true);
        stream.setEarlyWakeMatch(bytes -> template.matches(SpeakerReplay.wav(SpeakerReplay.decode(bytes))));
        for (int at = 0; at < pcm.length;) {
            int n = Math.min(Math.min(stream.getRemaining(), pcm.length - at), 73 + at % 801);
            System.arraycopy(pcm, at, stream.getWriteFrame(), stream.getOffset(), n);
            var clip = stream.accept(n, at / 16L, false, false, false);
            at += n;
            if (clip == null) continue;
            out.writeInt(clip.getPcm().length);
            out.write(clip.getPcm());
            out.writeLong(clip.getOnsetMs());
            out.writeBoolean(clip.getStopOnly());
            out.writeBoolean(clip.getEarlyWake());
            out.writeInt(clip.getSilentFrames());
            short[] sample = SpeakerReplay.decode(clip.getPcm());
            out.writeBoolean(template.matches(SpeakerReplay.wav(sample)) &&
                    (stop ? owner.stop(sample) : !clip.getStopOnly() && owner.wake(sample)));
        }
        out.writeInt(0);
    }

    public static void main(String[] args) throws Exception {
        if (System.getenv("GOLDY_VOICE_JNI") != null) {
            System.load(System.getenv("GOLDY_VOICE_JNI"));
            jni = new GoldyRust();
        }
        try (var options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            SpeakerReplay.session = SpeakerReplay.env.createSession(args[0], options);
        }
        try (var session = SpeakerReplay.session) {
            for (int command; (command = in.read()) >= 0;) {
                switch (command) {
                    case 1 -> {
                        int n = in.readInt();
                        if (n < 1 || n > 54080) throw new IOException("Model input length");
                        float[] x = new float[n];
                        for (int i = 0; i < n; i++) x[i] = in.readFloat();
                        for (float f : SpeakerReplay.encode(x)) out.writeFloat(f);
                    }
                    case 2 -> enroll();
                    case 3 -> evaluate();
                    case 4 -> setup();
                    case 5 -> out.writeBoolean(template.matches(SpeakerReplay.wav(samples())));
                    case 6, 7 -> stream(command == 7);
                    default -> throw new IOException("Unknown operation");
                }
                out.flush();
            }
        }
    }
}
