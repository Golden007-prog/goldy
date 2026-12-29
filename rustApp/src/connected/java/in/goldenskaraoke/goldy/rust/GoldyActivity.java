package in.goldenskaraoke.goldy.rust;

import android.app.NativeActivity;
import android.content.Intent;

/** Android's NativeActivity does not expose new intents to the NDK.
 * Keep the latest intent available for one-time consumption by Rust. */
public final class GoldyActivity extends NativeActivity {
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }
}
