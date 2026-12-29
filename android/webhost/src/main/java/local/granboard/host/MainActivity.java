package local.granboard.host;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        TextView text = new TextView(this);
        text.setText("DartSync Web\n\nKeep the local server running while you play. Open the scoreboard in Brave, then connect your board.");
        text.setTextSize(20);
        layout.addView(text);
        Button open = new Button(this);
        open.setText("Start server and open scoreboard");
        open.setOnClickListener(v -> {
            startForegroundService(new Intent(this, LocalServer.class));
            Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:8080/"));
            browser.setPackage("com.brave.browser");
            try {
                startActivity(browser);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "Brave is not installed", Toast.LENGTH_LONG).show();
            }
        });
        layout.addView(open);
        Button stop = new Button(this);
        stop.setText("Stop server");
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, LocalServer.class));
            Toast.makeText(this, "Server stopped", Toast.LENGTH_SHORT).show();
        });
        layout.addView(stop);
        setContentView(layout);
    }
}
