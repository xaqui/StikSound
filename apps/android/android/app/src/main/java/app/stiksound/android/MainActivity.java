package app.stiksound.android;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(StikSoundMediaPlugin.class);
        registerPlugin(StikSoundYoutubePlugin.class);
        registerPlugin(StikSoundWhatsAppPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
