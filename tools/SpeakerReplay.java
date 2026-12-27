import ai.onnxruntime.*;
import in.goldenskaraoke.sankalp.*;
import in.goldenskaraoke.sankalp.brain.HandsFreePolicy;
import in.goldenskaraoke.sankalp.brain.WakeTemplate;
import in.goldenskaraoke.sankalp.brain.SpeechSegmenter;
import java.nio.*;
import java.util.*;

/** Synthetic regression measurements using the production decision classes and bundled ONNX model.
 * No microphone, recordings on disk, provider calls, credentials or command execution. */
class SpeakerReplay {
    static final String[] voices = {"slt", "rms", "awb", "kal", "kal16"};
    static final HandsFreePolicy policy = HandsFreePolicy.INSTANCE;
    static final SpeakerGate gate = SpeakerGate.INSTANCE;
    static final Map<String, int[]> results = new LinkedHashMap<>();
    static final List<Long> latency = new ArrayList<>();
    static final List<Long> wakeLatency = new ArrayList<>();
    static final List<Long> matchLatency = new ArrayList<>();
    static final boolean holdout = "held-out".equals(System.getenv("GOLDY_REPLAY_SET"));
    static java.security.MessageDigest fixtures;
    static void timing(String name, List<Long> samples) {
        if (samples.isEmpty()) return;
        Collections.sort(samples);
        for (int p : new int[]{50, 95, 100})
            System.out.printf(Locale.ROOT, "%s p%d %.2f ms%n", name, p,
                    samples.get((int)Math.ceil(samples.size()*p/100.)-1)/1e6);
    }
    static final OrtEnvironment env = OrtEnvironment.getEnvironment();
    static OrtSession session;

    static short[] say(String voice, String text) throws Exception {
        var p = new ProcessBuilder("ffmpeg", "-v", "error", "-nostdin", "-f", "lavfi", "-i",
                "flite=text='" + text + "':voice=" + voice, "-ar", "16000", "-f", "s16le", "-")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var data = p.getInputStream().readAllBytes();
        if (p.waitFor() != 0 || data.length < 3200) throw new IllegalStateException("flite synthesis failed");
        short[] pcm = new short[data.length / 2];
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        // Fixed unseen synthesis settings for the validation pass. The underlying
        // flite speakers remain correlated, so this is never a human identity holdout.
        if (holdout) pcm = speed(pcm, switch (voice) {
            case "slt" -> .945; case "awb" -> 1.055; case "kal" -> .96;
            case "kal16" -> .96; default -> 1.045;
        });
        fixtures.update(wav(pcm));
        return pcm;
    }

    static float[] encode(float[] samples) {
        try (var tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(samples), new long[]{1, samples.length});
             var result = session.run(Map.of("waveform", tensor))) {
            return ((float[][])result.get(0).getValue())[0];
        } catch (OrtException e) { throw new IllegalStateException(e); }
    }

    static byte[] wav(short[] pcm) {
        int n = pcm.length * 2;
        var b = ByteBuffer.allocate(n+44).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46464952).putInt(36+n).putInt(0x45564157).putInt(0x20746d66).putInt(16)
                .putShort((short)1).putShort((short)1).putInt(16000).putInt(32000)
                .putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(n);
        b.asShortBuffer().put(pcm);
        return b.array();
    }

    static short[] mix(short[] a, double gain, short[] b, double volume, int delay) {
        short[] out = new short[Math.max(a.length, delay+b.length)];
        for (int i = 0; i < out.length; i++) {
            double v = (i < a.length ? gain*a[i] : 0) +
                    (i >= delay && i-delay < b.length ? volume*b[i-delay] : 0);
            out[i] = (short)Math.max(-32768, Math.min(32767, Math.round(v)));
        }
        return out;
    }

    static void count(String group, boolean accepted) {
        int[] stats = results.computeIfAbsent(group, k -> new int[2]);
        if (accepted) stats[0]++;
        stats[1]++;
    }

    record Owner(float[] print, float[] pair) {
        void request(String group, short[] pcm) {
            long start = System.nanoTime();
            var features = policy.extractVoiceprint(pcm, 5);
            boolean ok = features != null && policy.similarity(print, features) >= HandsFreePolicy.MIN_SIMILARITY
                    && gate.accepts(pair, pcm, SpeakerReplay::encode) && !ConcurrentSpeech.INSTANCE.suspected(pcm);
            if (group.equals("clean")) latency.add(System.nanoTime() - start);
            count(group, ok);
        }

        boolean stop(short[] input) {
            var pcm = input.clone();
            WakeGain.INSTANCE.normalize(pcm);
            var probe = policy.extractVoiceprint(pcm, 5);
            return probe != null && (policy.similarity(print, probe) >= HandsFreePolicy.MIN_SIMILARITY || wake(input));
        }

        boolean wake(short[] input) {
            var pcm = input.clone();
            WakeGain.INSTANCE.normalize(pcm);
            var probe = policy.extractVoiceprint(pcm, 5);
            return probe != null && WakeSpeaker.INSTANCE.accepts(pair, pcm, policy.similarity(print, probe), SpeakerReplay::encode);
        }
    }

    static short[] decode(byte[] raw) {
        var out = new short[raw.length/2];
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
        return out;
    }

    // Feed the real one-stream segmenter with irregular reads, pre-roll and trailing silence.
    static boolean streaming(Owner owner, WakeTemplate template, short[] sample, int offset) {
        var stream = new SpeechSegmenter(onset -> 6);
        stream.setEarlyWakeEnabled(true);
        stream.setWakeFirst(true);
        stream.setEarlyWakeMatch(data -> template.matches(wav(decode(data))));
        var input = new short[8000 + offset + sample.length + 19200];
        System.arraycopy(sample, 0, input, 8000 + offset, sample.length);
        for (int at = 0; at < input.length;) {
            int n = Math.min(Math.min(stream.getRemaining(), input.length - at), 73 + at % 801);
            System.arraycopy(input, at, stream.getWriteFrame(), stream.getOffset(), n);
            var clip = stream.accept(n, at/16L, false, false, false);
            at += n;
            if (clip == null) continue;
            var pcm = decode(clip.getPcm());
            boolean accepted = !clip.getStopOnly() && template.matches(wav(pcm)) && owner.wake(pcm);
            if (accepted) count("streamed_at_200ms", clip.getEarlyWake() && clip.getSilentFrames() == 2);
            return accepted;
        }
        return false;
    }

    static short[] speed(short[] a, double ratio) {
        var out = new short[(int)(a.length / ratio)];
        for (int i = 0; i < out.length; i++) out[i] = a[(int)(i*ratio)];
        return out;
    }

    // Change tempo independently of pitch. The other speed probe deliberately varies both.
    static short[] tempo(short[] samples, String factor) throws Exception {
        var p = new ProcessBuilder("ffmpeg", "-v", "error", "-nostdin", "-f", "s16le", "-ar", "16000", "-ac", "1",
                "-i", "pipe:0", "-af", "atempo=" + factor, "-f", "s16le", "-")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var input = ByteBuffer.allocate(samples.length*2).order(ByteOrder.LITTLE_ENDIAN);
        input.asShortBuffer().put(samples);
        var write = java.util.concurrent.CompletableFuture.runAsync(() -> {
            try (var stream = p.getOutputStream()) { stream.write(input.array()); }
            catch (Exception ex) { throw new IllegalStateException(ex); }
        });
        var raw = p.getInputStream().readAllBytes();
        write.join();
        if (p.waitFor() != 0 || raw.length < 3200) throw new IllegalStateException("tempo change failed");
        var out = new short[raw.length/2];
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
        return out;
    }

    public static void main(String[] args) throws Exception {
        fixtures = java.security.MessageDigest.getInstance("SHA-256");
        long cold = System.nanoTime();
        try (var options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            session = env.createSession(args[0], options);
        }
        try (var model = session) {
            System.out.printf(Locale.ROOT, "session creation %.2f ms%n", (System.nanoTime()-cold)/1e6);
            System.out.println(holdout ? "held-out settings" : "development settings");
            var questions = holdout ? new String[]{"Show me the way home", "How far is the moon",
                    "A little left", "Could you give me an example of gravity in everyday life"} :
                    new String[]{"Point to Search", "What time is it now", "Open books",
                    "Please tell me about the weather in the city tomorrow morning"};
            var prompts = new short[voices.length][questions.length][];
            var wakes = new short[voices.length][];
            for (int i = 0; i < voices.length; i++) {
                wakes[i] = say(voices[i], "Hey Goldy");
                for (int j = 0; j < questions.length; j++) prompts[i][j] = say(voices[i], questions[j]);
            }
            for (int i = 0; i < voices.length; i++) {
                var reading = say(voices[i], "My name is Goldy and I am learning to listen. Every morning we walk around the park together. The sun shines through the trees and the birds sing. In the evening we read a new book and plan for tomorrow.");
                var print = policy.extractVoiceprint(reading, 32);
                var profile = gate.enrol(reading, SpeakerReplay::encode);
                count("enrolled", profile != null && print != null);
                if (profile == null || print == null) continue;
                var owner = new Owner(print, profile);
                var own = prompts[i];
                for (short[] command : own) {
                    owner.request("clean", command);
                    owner.request("quiet_20pct", mix(command, .20, new short[0], 0, 0));
                    owner.request("echo_80ms", mix(command, 1, command, .32, 1280));
                    owner.request("slow_and_lower", speed(command, .92));
                    owner.request("fast_and_higher", speed(command, 1.08));
                    owner.request("slower_tempo", tempo(command, "0.90"));
                    owner.request("faster_tempo", tempo(command, "1.10"));
                    short[] fan = new short[command.length];
                    for (int n=0; n < fan.length; n++) fan[n] = (short)(270*Math.sin(2*Math.PI*90*n/16000));
                    owner.request("fan", mix(command, 1, fan, 1, 0));
                }
                var wake = wakes[i];
                var calibration = new WakeTemplate.Calibration();
                // Render separate phrases. Never use the test take or a transform of it for setup.
                var first = say(voices[i], "Hey, Goldy.");
                var other = say(voices[i], "Hey Gold E");
                boolean distinct = !Arrays.equals(first, wake) && !Arrays.equals(other, wake) && !Arrays.equals(first, other);
                if (distinct) calibration.add(wav(first), ignored -> owner.wake(first));
                var setup = distinct ? calibration.add(wav(other), ignored -> owner.wake(other)) : null;
                count("distinct_setup_takes", distinct);
                count("paired", setup instanceof WakeTemplate.Setup.Ready);
                var stop = say(voices[i], "Goldy stop");
                var stopOne = say(voices[i], "Goldy, stop");
                var stopTwo = say(voices[i], "Gold E stop");
                var pauses = new WakeTemplate.Calibration();
                pauses.add(wav(stopOne), ignored -> owner.wake(stopOne));
                var stopSetup = pauses.add(wav(stopTwo), ignored -> owner.wake(stopTwo));
                boolean independent = !Arrays.equals(stopOne, stopTwo) && !Arrays.equals(stopOne, stop) && !Arrays.equals(stopTwo, stop);
                count("stop_setup", independent && stopSetup instanceof WakeTemplate.Setup.Ready);
                if (independent && stopSetup instanceof WakeTemplate.Setup.Ready stopPair)
                    count("stop", stopPair.getTemplate().matches(wav(stop)) && owner.stop(stop));
                if (setup instanceof WakeTemplate.Setup.Ready ready) {
                    for (int offset = 0; offset < 1600; offset += 160) {
                        count("streamed", streaming(owner, ready.getTemplate(), wake, offset));
                    }
                    short[] noise = new short[20000];
                    var random = new Random(81173 + i);
                    for (int n=0; n < noise.length; n++) noise[n] = (short)(random.nextInt(1001)-500);
                    var extra = mix(wake,1,own[0],1,wake.length);
                    count("noise_as_wake", ready.getTemplate().matches(wav(noise)) && owner.wake(noise));
                    count("stop_as_wake", ready.getTemplate().matches(wav(stop)) && owner.wake(stop));
                    count("appended_as_wake", ready.getTemplate().matches(wav(extra)) && owner.wake(extra));
                    for (var wrong : own) count("wrong_words_as_wake", ready.getTemplate().matches(wav(wrong)) && owner.wake(wrong));
                }
                for (int j = 0; j < voices.length; j++) {
                    // kal and kal16 use the same voice at different sample rates.
                    if (i != j && voices[i].startsWith("kal") && voices[j].startsWith("kal")) {
                        owner.request("same_source_other_rate", prompts[j][0]);
                        continue;
                    }
                    if (i != j) {
                        owner.request("different_setting", prompts[j][0]);
                        owner.request("handoff", mix(wake, 1, prompts[j][0], 1, wake.length+4800));
                        owner.request("overlap", mix(own[1], 1, prompts[j][0], 1, 4800));
                        owner.request("quieter_overlap", mix(own[1], 1, prompts[j][0], .5, 4800));
                    }
                    if (setup instanceof WakeTemplate.Setup.Ready ready) {
                        for (int offset = 0; offset < 1600; offset += 160) {
                            var clip = mix(new short[0], 0, speed(wakes[j], .98), .80, offset);
                            var bytes = wav(clip);
                            long start = System.nanoTime();
                            boolean match = ready.getTemplate().matches(bytes);
                            matchLatency.add(System.nanoTime() - start);
                            start = System.nanoTime();
                            boolean ok = match && owner.wake(clip);
                            if (match) wakeLatency.add(System.nanoTime() - start);
                            count(i == j ? "wake" : "foreign_wake", ok);
                        }
                    }
                }
            }
        }
        results.forEach((k,v) -> System.out.println(k + " accepted " + v[0] + "/" + v[1]));
        if (latency.isEmpty()) throw new IllegalStateException("No completed command evaluations");
        System.out.println("overall wake accepted " + results.getOrDefault("wake",new int[2])[0] + "/" + (10*voices.length));
        System.out.println("synthesis SHA-256 " + HexFormat.of().formatHex(fixtures.digest()));
        timing("clean",latency);
        timing("phrase",matchLatency);
        timing("wake_speaker",wakeLatency);
    }
}
