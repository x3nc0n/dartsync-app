package local.granboard.host;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serves the bundled web app on 127.0.0.1:8080, which Web Bluetooth treats as a secure origin. */
public class LocalServer extends Service {
    private static final String TAG = "GranboardLocal";
    private ServerSocket server;
    private ExecutorService workers;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("local", "DartSync local server", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, "local")
                .setContentTitle("DartSync local server")
                .setContentText("Running on this tablet")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        startForeground(1, notification);
        if (workers == null) {
            workers = Executors.newFixedThreadPool(4);
            new Thread(this::serve, "dartsync-server").start();
        }
        return START_STICKY;
    }

    private void serve() {
        try {
            server = new ServerSocket(8080, 32, InetAddress.getByName("127.0.0.1"));
            while (!server.isClosed()) {
                Socket client = server.accept();
                client.setSoTimeout(10000);
                workers.execute(() -> handle(client));
            }
        } catch (IOException e) {
            if (server == null || !server.isClosed()) {
                Log.e(TAG, "Local server failed", e);
                stopSelf();
            }
        }
    }

    private void handle(Socket client) {
        try (Socket socket = client) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String request = reader.readLine();
            if (request == null) return;
            // Drain the headers so closing the socket doesn't reset the connection.
            String header;
            while ((header = reader.readLine()) != null && !header.isEmpty()) { }
            String[] parts = request.split(" ");
            if (parts.length < 2 || !(parts[0].equals("GET") || parts[0].equals("HEAD"))) {
                respond(socket, "405 Method Not Allowed", "text/plain", new byte[0], false);
                return;
            }
            String path = URLDecoder.decode(parts[1].split("\\?", 2)[0], "UTF-8");
            if (!path.startsWith("/") || path.contains("..") || path.contains("\\")) {
                respond(socket, "400 Bad Request", "text/plain", new byte[0], false);
                return;
            }
            if (path.equals("/")) path = "/index.html";
            byte[] data;
            try (InputStream input = getAssets().open("site" + path); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[8192];
                int count;
                while ((count = input.read(chunk)) != -1) buffer.write(chunk, 0, count);
                data = buffer.toByteArray();
            } catch (FileNotFoundException e) {
                respond(socket, "404 Not Found", "text/plain", new byte[0], false);
                return;
            }
            respond(socket, "200 OK", contentType(path), data, parts[0].equals("HEAD"));
        } catch (IOException | IllegalArgumentException e) {
            Log.w(TAG, "Request failed", e);
        }
    }

    private static String contentType(String path) {
        switch (path.substring(path.lastIndexOf('.') + 1)) {
            case "html": return "text/html; charset=utf-8";
            case "js": return "text/javascript; charset=utf-8";
            case "css": return "text/css; charset=utf-8";
            case "webmanifest": return "application/manifest+json";
            case "json": return "application/json";
            case "svg": return "image/svg+xml";
            case "png": return "image/png";
            case "woff2": return "font/woff2";
            case "mp3": return "audio/mpeg";
            default: return "application/octet-stream";
        }
    }

    private void respond(Socket socket, String status, String type, byte[] body, boolean head) throws IOException {
        OutputStream out = socket.getOutputStream();
        String header = "HTTP/1.1 " + status + "\r\nContent-Type: " + type
                + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII));
        if (!head) out.write(body);
        out.flush();
    }

    @Override public void onDestroy() {
        try {
            if (server != null) server.close();
        } catch (IOException e) {
            Log.w(TAG, "Failed to close server", e);
        }
        if (workers != null) workers.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
