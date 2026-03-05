package com.india.tabletop;

import android.content.res.Configuration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "Tabletop";
    private static final int PORT = 8080;

    private TextView tvIpAddress, tvMediaInfo;
    private ImageView imageView;
    private VideoView videoView;

    private MyServer server;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private File imagesDir, videosDir;
    private String currentMedia = null;
    private String currentType = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        hideSystemBars();
        tvIpAddress = findViewById(R.id.tvIpAddress);
        tvMediaInfo = findViewById(R.id.tvMediaInfo);
        imageView = findViewById(R.id.imageView);
        videoView = findViewById(R.id.videoView);

        // Create storage directories
        imagesDir = new File(getFilesDir(), "images");
        videosDir = new File(getFilesDir(), "videos");
        imagesDir.mkdirs();
        videosDir.mkdirs();

        // Copy predefined assets (optional)
        copyPredefinedMedia();

        String ip = getLocalIpAddress();
        Log.d(TAG, "Local IP: " + ip);
        tvIpAddress.setText("Server IP: " + ip + ":" + PORT);

        try {
            server = new MyServer();
            server.start();
            Log.d(TAG, "Server started on port " + PORT);
        } catch (IOException e) {
            Log.e(TAG, "Server start failed", e);
        }
    }

    private void copyPredefinedMedia() {
        copyDrawableToFile(R.drawable.image1, new File(imagesDir, "image1.jpg"));
        copyDrawableToFile(R.drawable.image2, new File(imagesDir, "image2.jpg"));
        // Add videos if needed
         copyRawToFile(R.raw.heart, new File(videosDir, "heart.mp4"));
         copyRawToFile(R.raw.brain, new File(videosDir, "brain.mp4"));
         copyRawToFile(R.raw.stomach, new File(videosDir, "stomach.mp4"));
    }

    private void copyDrawableToFile(int drawableId, File dest) {
        if (dest.exists()) return;
        try (InputStream in = getResources().openRawResource(drawableId);
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[1024];
            int len;
            while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
        } catch (IOException e) {
            Log.e(TAG, "Failed to copy drawable", e);
        }
    }

    private void copyRawToFile(int rawId, File dest) {
        if (dest.exists()) return;
        try (InputStream in = getResources().openRawResource(rawId);
             FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[1024];
            int len;
            while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
        } catch (IOException e) {
            Log.e(TAG, "Failed to copy raw", e);
        }
    }

    private String getLocalIpAddress() {
        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        WifiInfo wifiInfo = wifiManager.getConnectionInfo();
        int ip = wifiInfo.getIpAddress();
        return String.format("%d.%d.%d.%d", (ip & 0xff), (ip >> 8 & 0xff), (ip >> 16 & 0xff), (ip >> 24 & 0xff));
    }

    private void showImage(String filename) {
        Log.d(TAG, "Showing image: " + filename);
        currentType = "image";
        currentMedia = filename;
        imageView.setVisibility(View.VISIBLE);
        videoView.setVisibility(View.GONE);
        videoView.stopPlayback();
        File imgFile = new File(imagesDir, filename);
        if (imgFile.exists()) {
            imageView.setImageURI(android.net.Uri.fromFile(imgFile));
            tvMediaInfo.setText(filename.replace(".jpg", "").replace("_", " ") + " • Image");
        } else {
            imageView.setImageResource(android.R.color.black);
            tvMediaInfo.setText("Not found");
        }
    }

    private void showVideo(String filename) {
        Log.d(TAG, "Showing video: " + filename);
        currentType = "video";
        currentMedia = filename;
        imageView.setVisibility(View.GONE);
        videoView.setVisibility(View.VISIBLE);
        File vidFile = new File(videosDir, filename);
        if (vidFile.exists()) {
            videoView.setVideoPath(vidFile.getAbsolutePath());
            // Loop the video
            videoView.setOnCompletionListener(mp -> videoView.start());
            videoView.start();
            tvMediaInfo.setText(filename.replace(".mp4", "").replace("_", " ") + " • Video");
        } else {
            tvMediaInfo.setText("Not found");
        }
    }

    @Override
    protected void onDestroy() {
        if (server != null) server.stop();
        super.onDestroy();
    }

    // -------------------------------------------------------------------------
    // HTTP Server (unchanged, handles commands, upload, delete, list)
    // -------------------------------------------------------------------------
    private class MyServer extends NanoHTTPD {
        private final Gson gson = new Gson();

        public MyServer() { super(PORT); }

        @Override
        public Response serve(IHTTPSession session) {
            String uri = session.getUri();
            Method method = session.getMethod();
            Log.d(TAG, method + " " + uri);

            // Serve files
            if (uri.startsWith("/files/")) {
                String filePath = uri.substring(7);
                File file = new File(getFilesDir(), filePath);
                if (file.exists() && !file.isDirectory()) {
                    try {
                        return newChunkedResponse(Response.Status.OK, mimeType(file.getName()), new FileInputStream(file));
                    } catch (FileNotFoundException e) {
                        return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "File not found");
                    }
                }
            }

            // List media
            if (method == Method.GET && uri.equals("/list")) {
                List<Map<String, String>> mediaList = new ArrayList<>();
                for (File f : imagesDir.listFiles()) {
                    Map<String, String> item = new HashMap<>();
                    item.put("name", f.getName());
                    item.put("type", "image");
                    item.put("url", "/files/images/" + f.getName());
                    mediaList.add(item);
                }
                for (File f : videosDir.listFiles()) {
                    Map<String, String> item = new HashMap<>();
                    item.put("name", f.getName());
                    item.put("type", "video");
                    item.put("url", "/files/videos/" + f.getName());
                    mediaList.add(item);
                }
                String json = gson.toJson(mediaList);
                return newFixedLengthResponse(Response.Status.OK, "application/json", json);
            }

            // Delete
            if (method == Method.POST && uri.equals("/delete")) {
                Map<String, String> files = new HashMap<>();
                try {
                    session.parseBody(files);
                    String body = files.get("postData");
                    Map<String, String> req = gson.fromJson(body, Map.class);
                    String filename = req.get("filename");
                    String type = req.get("type");
                    File target = null;
                    if ("image".equals(type)) target = new File(imagesDir, filename);
                    else if ("video".equals(type)) target = new File(videosDir, filename);
                    if (target != null && target.exists() && target.delete()) {
                        return newFixedLengthResponse(Response.Status.OK, "text/plain", "OK");
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Delete error", e);
                }
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "Error");
            }

            // Upload
            if (method == Method.POST && uri.equals("/upload")) {
                Map<String, String> files = new HashMap<>();
                try {
                    session.parseBody(files);
                    String filename = session.getParameters().get("filename").get(0);
                    String type = session.getParameters().get("type").get(0);
                    File destDir = "image".equals(type) ? imagesDir : videosDir;
                    File tempFile = new File(files.get("postData"));
                    File dest = new File(destDir, filename);
                    if (tempFile.renameTo(dest) || copyFile(tempFile, dest)) {
                        tempFile.delete();
                        return newFixedLengthResponse(Response.Status.OK, "text/plain", "OK");
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Upload error", e);
                }
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "Error");
            }

            // Show command
            if (method == Method.POST && uri.equals("/command")) {
                try {
                    int contentLength = Integer.parseInt(session.getHeaders().get("content-length"));
                    byte[] buffer = new byte[contentLength];
                    session.getInputStream().read(buffer, 0, contentLength);
                    String body = new String(buffer).trim();
                    Map<String, String> req = gson.fromJson(body, Map.class);
                    String filename = req.get("filename");
                    String type = req.get("type");
                    uiHandler.post(() -> {
                        if ("image".equals(type)) showImage(filename);
                        else if ("video".equals(type)) showVideo(filename);
                    });
                    return newFixedLengthResponse(Response.Status.OK, "text/plain", "OK");
                } catch (Exception e) {
                    Log.e(TAG, "Command error", e);
                    return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "Error");
                }
            }

            return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not Found");
        }

        private boolean copyFile(File src, File dst) {
            try (InputStream in = new FileInputStream(src);
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[1024];
                int len;
                while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        private String mimeType(String name) {
            if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
            if (name.endsWith(".png")) return "image/png";
            if (name.endsWith(".mp4")) return "video/mp4";
            return "application/octet-stream";
        }
    }

    private void hideSystemBars() {
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(
                window, window.getDecorView());
        controller.hide(WindowInsetsCompat.Type.systemBars());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }
}