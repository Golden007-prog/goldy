"""Cross-check the public byte protocol and JNI dispatch without loading Android or a network."""
from pathlib import Path
import ctypes
import json
import os
import platform
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[1]
TARGET=Path(os.environ.get('CARGO_TARGET_DIR',ROOT/'target')).resolve()
LIB=TARGET/'debug'/('libgoldy_ffi.dylib' if platform.system()=='Darwin' else 'libgoldy_ffi.so')
WASM=TARGET/'wasm32-unknown-unknown/mobile/goldy_ffi.wasm'
CASES=[
    {"op":"version"},
    {"op":"local","text":"What time it is?","now_ms":1800000000000,"offset_minutes":330,"locale":"en-IN"},
    {"op":"preflight","text":"Goldy stop"},
    {"op":"redact","text":"OTP ১২৩৪৫৬"},
    {"op":"preflight","text":"Tap Pay"},
    {"op":"language","text":"Explain in Bengali","preferred":"en-IN"},
    {"op":"compare","online":"500","shipping":"40","shop":"520"},
    {"op":"practice","owner":"demo","commands":["Show the cursor","Point to Search","The second one","No, the one above","Tap it","Type photosynthesis","Replace it with plant respiration","Goldy stop"]},
    {"op":"typed","owner":"demo","text":"open wallet","verified":True,"now_ms":0,"offset_minutes":0},
    {"op":"cursor","request":{"op":"parse","text":"দ্বিতীয়টা দেখাও","active":True}},
    {"op":"exercises","query":"#62370"},
    {"op":"exercise","id":1,"commands":["Hey Goldy, point to Search","A little left","Tap that","Create draft"]},
    {"op":"exercise_step","text":"একটু বামে"},
    {"op":"exercise","id":1,"commands":["Point to Search","A little left","I’ll take over","Tap that","Goldy stop","Tap that"]},
    {"op":"exercise","id":1,"commands":["The first one","Tap that"],"verified":True},
    {"op":"google_auth_session","idToken":"invalid"},
    {"op":"exercise_link","text":"Try task 1"},
    {"op":"exercise_link","text":"Try task 1 and press send"},
]

lib=ctypes.CDLL(str(LIB))
dispatch=lib.goldy_dispatch
dispatch.argtypes=[ctypes.c_char_p,ctypes.c_size_t,ctypes.c_void_p,ctypes.c_size_t]
dispatch.restype=ctypes.c_size_t
def invoke(req):
    raw=json.dumps(req,ensure_ascii=False).encode()
    n=dispatch(raw,len(raw),None,0)
    assert 0<n<2_000_000
    result=ctypes.create_string_buffer(n)
    assert dispatch(raw,len(raw),result,n)==n
    return json.loads(result.raw)

answers=[invoke(q) for q in CASES]
version,build=(row.split(' = ')[1] for row in (ROOT/'release.xcconfig').read_text().splitlines())
assert answers[0]['result']=={'version':version,'build':int(build)}
assert answers[2]['result']=='stop' and answers[4]['result']=='blocked'
assert '১২৩৪৫৬' not in answers[3]['result']
assert answers[6]['result']['difference_paise']==2000
assert answers[7]['result'][-2]['draft']=='plant respiration'
assert answers[8]['ok'] is False
assert answers[1]['result']['answer']
assert answers[10]['result']['available']==62370 and answers[10]['result']['items'][0]['id']==62370
assert answers[11]['result']['effects']==2 and 'Fractions' in answers[11]['result']['output']
assert answers[12]['result']=='A little left'
assert answers[13]['result']['stopped'] and answers[13]['result']['effects']==0
assert not answers[14]['ok'] and not answers[15]['ok']
assert answers[16]["result"] == 1 and answers[17]["result"] is None
level=lib.goldy_microphone_check
level.argtypes=[ctypes.POINTER(ctypes.c_int16), ctypes.c_size_t]
level.restype=ctypes.c_int32
for sample,reason in ((1,1),(32767,2),(1500,4)):
    pcm=(ctypes.c_int16 * 8000)(*[sample]*8000)
    assert level(pcm,len(pcm)) == reason and not any(pcm)
print("Local PCM feedback and clearing verified through the native Apple ABI.")
# This JVM class has exactly the Kotlin object's binary name and argument descriptors.
with tempfile.TemporaryDirectory() as tmp:
    file=Path(tmp)/'GoldyRust.java'
    file.write_text('''package in.goldenskaraoke.sankalp;
import java.io.*;
public class GoldyRust {
    native String dispatch(String input);
    native void resetStream();
    native boolean patterns(String wake,String stop);
    native boolean matches(String pattern,byte[] wav);
    native byte[] readFrame(short[] block, int count, long atMs, int flags, long[] metadata);
    native float[] enrollVoice(byte[] raw, Encoder encoder);
    native String resolveCursor(String request);
    interface Encoder {float[] encode(float[] input);}
    native int checkVoice(byte[] wav, String print, String pair, int mode, boolean overlap, Encoder e);
    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        var rust=new GoldyRust();
        if (rust.checkVoice(new byte[44],"[]","",1,true,s -> {throw new AssertionError();})!=0)
            throw new AssertionError("Malformed profile accepted");
        if(rust.enrollVoice(new byte[44],s->{throw new AssertionError();})!=null) throw new AssertionError("Empty enrollment");
        int count = 16000*10;
        var recording = java.nio.ByteBuffer.allocate(44+2*count).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        recording.putInt(0x46464952).putInt(36+2*count).putInt(0x45564157).putInt(0x20746d66).putInt(16)
            .putShort((short)1).putShort((short)1).putInt(16000).putInt(32000)
            .putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(2*count);
        for(int i=0;i<count;i++)recording.putShort((short)(10000*Math.sin(i*2*Math.PI*173/16000)));
        try {
            rust.enrollVoice(recording.array(),s->{java.util.Arrays.fill(s,0);throw new IllegalStateException("encoder cancelled");});
            throw new AssertionError("Expected a throwing encoder to abort enrollment");
        } catch(IllegalStateException expected) {
            if(!"encoder cancelled".equals(expected.getMessage()))throw expected;
        }
        java.util.Arrays.fill(recording.array(),(byte)0);
        if(rust.resolveCursor("{}")==null)throw new AssertionError("Missing cursor JNI");
        if(rust.matches("wake3.bad",new byte[44]))throw new AssertionError("Malformed template");
        if(rust.patterns("wake3.bad","") || rust.patterns("","wake2.invalid"))
            throw new AssertionError("Malformed trigger armed a listening session");
        if(!rust.patterns("",""))throw new AssertionError("Empty stream unavailable");
        long[] boundary=new long[6];
        short[] silence=new short[1600];
        rust.readFrame(silence,373,100,0,boundary);
        if(boundary[0]!=1227)throw new AssertionError("Expected partial input");
        rust.readFrame(silence,21,124,256,boundary);
        if(boundary[0]!=1579)throw new AssertionError("Context change retained pre-roll");
        for(int playback=0;playback<2;playback++) {
            rust.resetStream();
            if(!rust.patterns("",""))throw new AssertionError("Cannot create local ring");
            long[] metadata=new long[6]; int clips=0;
            for(int frame=0;frame<21;frame++){
                short[] data=new short[1600];
                if(frame>=5 && frame<10)java.util.Arrays.fill(data,(short)(800+frame%2*300));
                if(rust.readFrame(data,373,1000L+frame*100L,playback,metadata)!=null || metadata[0]!=1227)
                    throw new AssertionError("Partial frame changed timing");
                byte[] wav=rust.readFrame(data,1227,1023L+frame*100L,playback,metadata);
                if(metadata[0]!=1600)throw new AssertionError("Frame incomplete");
                if(wav!=null){
                    if(wav.length<16044 || metadata[3]!=1500 || (metadata[4]&1)!=playback)
                        throw new AssertionError("Invalid segmented clip");
                    java.util.Arrays.fill(wav,(byte)0);
                    clips++;
                }
            }
            if(clips!=1) throw new AssertionError("Expected one clip");
        }
        rust.resetStream();
        var in=new BufferedReader(new InputStreamReader(System.in,java.nio.charset.StandardCharsets.UTF_8));
        for(String line;(line=in.readLine())!=null;)System.out.println(rust.dispatch(line));
    }
}''')
    data=''.join(json.dumps(q,ensure_ascii=False)+'\n' for q in CASES)
    lines=subprocess.check_output(['java','-Xcheck:jni','-Dfile.encoding=UTF-8',file,LIB],text=True,input=data).splitlines()
    assert [json.loads(line) for line in lines]==answers
print(f'C ABI and JNI agree on {len(CASES)} requests. Missing speaker profile rejected.')
if os.environ.get("GOLDY_HOST_ONLY") != "1":
    output=subprocess.check_output(['node',ROOT/'tools/check_rust_wasm.mjs',WASM],text=True,input=json.dumps(CASES))
    assert json.loads(output)==answers
    print('WebAssembly results agree with native results.')
