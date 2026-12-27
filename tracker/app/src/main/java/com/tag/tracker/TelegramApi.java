package com.tag.tracker;

import android.util.Log;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class TelegramApi {
    private static final String TAG = "TelegramApi";

    public static JSONObject get(String method) throws Exception {
        URL url = new URL(Config.BASE_URL + "/" + method);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(35000);
        try (InputStream is = c.getInputStream()) {
            return new JSONObject(drain(is));
        } finally {
            c.disconnect();
        }
    }

    public static JSONObject postJson(String method, JSONObject body) throws Exception {
        URL url = new URL(Config.BASE_URL + "/" + method);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setConnectTimeout(10000);
        c.setReadTimeout(35000);
        c.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
        try (InputStream is = c.getInputStream()) {
            return new JSONObject(drain(is));
        } finally {
            c.disconnect();
        }
    }

    public static JSONObject postFile(String method, String field, File file, String mime) throws Exception {
        String boundary = "---Tag" + System.currentTimeMillis();
        URL url = new URL(Config.BASE_URL + "/" + method);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        c.setConnectTimeout(10000);
        c.setReadTimeout(120000);
        try (OutputStream os = c.getOutputStream()) {
            writePart(os, boundary, "chat_id", Config.CHAT_ID);
            writeFilePart(os, boundary, field, file, mime);
            os.write(("--" + boundary + "--\r\n").getBytes());
        }
        try (InputStream is = c.getInputStream()) {
            return new JSONObject(drain(is));
        } finally {
            c.disconnect();
        }
    }

    // --- Convenience methods ---

    public static void sendMessage(String text) throws Exception {
        JSONObject b = new JSONObject();
        b.put("chat_id", Config.CHAT_ID);
        b.put("text", text);
        postJson("sendMessage", b);
    }

    public static void sendLocation(double lat, double lon) throws Exception {
        JSONObject b = new JSONObject();
        b.put("chat_id", Config.CHAT_ID);
        b.put("latitude", lat);
        b.put("longitude", lon);
        postJson("sendLocation", b);
    }

    public static String sendPhoto(File f) throws Exception {
        JSONObject r = postFile("sendPhoto", "photo", f, "image/jpeg");
        org.json.JSONArray photos = r.getJSONObject("result").getJSONArray("photo");
        return photos.getJSONObject(photos.length() - 1).getString("file_id");
    }

    public static String sendVoice(File f) throws Exception {
        JSONObject r = postFile("sendVoice", "voice", f, "audio/ogg");
        return r.getJSONObject("result").getJSONObject("voice").getString("file_id");
    }

    public static String sendVideo(File f) throws Exception {
        JSONObject r = postFile("sendVideo", "video", f, "video/mp4");
        return r.getJSONObject("result").getJSONObject("video").getString("file_id");
    }

    public static void setShortDesc(String text) throws Exception {
        JSONObject b = new JSONObject();
        b.put("short_description", text);
        postJson("setMyShortDescription", b);
    }

    public static String getShortDesc() throws Exception {
        JSONObject r = get("getMyShortDescription");
        return r.getJSONObject("result").optString("short_description", "");
    }

    public static void setDesc(String text) throws Exception {
        JSONObject b = new JSONObject();
        b.put("description", text);
        postJson("setMyDescription", b);
    }

    public static String getDesc() throws Exception {
        JSONObject r = get("getMyDescription");
        return r.getJSONObject("result").optString("description", "");
    }

    // --- Helpers ---

    private static void writePart(OutputStream os, String boundary, String name, String value) throws IOException {
        os.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes());
    }

    private static void writeFilePart(OutputStream os, String boundary, String name, File file, String mime) throws IOException {
        os.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"" + file.getName() + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes());
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) os.write(buf, 0, n);
        }
        os.write("\r\n".getBytes());
    }

    private static String drain(InputStream is) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }
}
