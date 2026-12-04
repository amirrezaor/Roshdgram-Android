package org.telegram.messenger.roshdgram;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * First-party Roshdgram API transport.
 *
 * This client talks only to the Roshdgram Cloudflare Worker, which proxies
 * Supabase Auth and PostgREST. It does not use Telegram's MTProto API.
 *
 * Session persistence and UI integration are intentionally owned by the
 * application layer; callers must keep access tokens out of logs.
 */
public final class RoshdgramApi {
    public static final String BASE_URL = "https://roshdgram-api.saelin-bot.workers.dev";

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;

    private RoshdgramApi() {
    }

    public interface Callback {
        void onComplete(Response response);
    }

    public static final class Response {
        public final int statusCode;
        public final String body;

        Response(int statusCode, String body) {
            this.statusCode = statusCode;
            this.body = body == null ? "" : body;
        }

        public boolean isSuccessful() {
            return statusCode >= 200 && statusCode < 300;
        }

        public JSONObject jsonObject() throws JSONException {
            return new JSONObject(body);
        }

        public JSONArray jsonArray() throws JSONException {
            return new JSONArray(body);
        }
    }

    /** Create an account with email/password. Supabase confirmation settings apply. */
    public static void signUp(String email, String password, String username,
                              String displayName, Callback callback) {
        JSONObject payload = new JSONObject();
        JSONObject metadata = new JSONObject();
        try {
            payload.put("email", email == null ? "" : email.trim());
            payload.put("password", password == null ? "" : password);
            metadata.put("username", username == null ? "" : username.trim());
            metadata.put("display_name", displayName == null ? "" : displayName.trim());
            payload.put("data", metadata);
        } catch (JSONException e) {
            deliver(callback, new Response(0, errorJson("invalid_request", e.getMessage())));
            return;
        }
        request("POST", "/auth/v1/signup", null, payload, callback);
    }

    /** Sign in to an existing account; this is deliberately separate from signUp. */
    public static void signIn(String email, String password, Callback callback) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("email", email == null ? "" : email.trim());
            payload.put("password", password == null ? "" : password);
        } catch (JSONException e) {
            deliver(callback, new Response(0, errorJson("invalid_request", e.getMessage())));
            return;
        }
        request("POST", "/auth/v1/token?grant_type=password", null, payload, callback);
    }

    public static void getProfile(String accessToken, String userId, Callback callback) {
        String path = "/rest/v1/profiles?select=id,username,display_name,avatar_url,bio,role,is_verified,is_premium&id=eq."
                + encode(userId) + "&limit=1";
        request("GET", path, accessToken, null, callback);
    }

    /** Set the username after a verified session exists. Unique conflicts are returned as HTTP 409. */
    public static void updateUsername(String accessToken, String userId, String username,
                                      Callback callback) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("username", username == null ? "" : username.trim());
        } catch (JSONException e) {
            deliver(callback, new Response(0, errorJson("invalid_request", e.getMessage())));
            return;
        }
        String path = "/rest/v1/profiles?id=eq." + encode(userId);
        request("PATCH", path, accessToken, payload, callback);
    }

    public static void searchUsers(String accessToken, String usernamePrefix, Callback callback) {
        String pattern = "*" + (usernamePrefix == null ? "" : usernamePrefix.trim()) + "*";
        String path = "/rest/v1/profiles?select=id,username,display_name,avatar_url"
                + "&username=ilike." + encode(pattern) + "&limit=20&order=username.asc";
        request("GET", path, accessToken, null, callback);
    }

    public static void loadDirectMessages(String accessToken, String myUserId,
                                          String peerUserId, Callback callback) {
        String pair = "(and(sender_id.eq." + myUserId + ",recipient_id.eq." + peerUserId + ")"
                + ",and(sender_id.eq." + peerUserId + ",recipient_id.eq." + myUserId + "))";
        String path = "/rest/v1/messages?select=id,sender_id,recipient_id,content,message_type,reply_to,created_at,edited_at,deleted_at"
                + "&or=" + encode(pair) + "&order=created_at.asc&limit=200";
        request("GET", path, accessToken, null, callback);
    }

    public static void sendDirectMessage(String accessToken, String senderId, String recipientId,
                                         String content, Callback callback) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("sender_id", senderId);
            payload.put("recipient_id", recipientId);
            payload.put("content", content == null ? "" : content);
            payload.put("message_type", "text");
        } catch (JSONException e) {
            deliver(callback, new Response(0, errorJson("invalid_request", e.getMessage())));
            return;
        }
        request("POST", "/rest/v1/messages", accessToken, payload, callback);
    }

    private static void request(String method, String path, String accessToken,
                                JSONObject payload, Callback callback) {
        EXECUTOR.execute(() -> {
            HttpURLConnection connection = null;
            Response result;
            try {
                URL url = new URL(BASE_URL + path);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod(method);
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                if (path.startsWith("/rest/v1/") && ("POST".equals(method) || "PATCH".equals(method))) {
                    connection.setRequestProperty("Prefer", "return=representation");
                }
                if (accessToken != null && !accessToken.isEmpty()) {
                    connection.setRequestProperty("Authorization", "Bearer " + accessToken);
                }
                if (payload != null) {
                    connection.setDoOutput(true);
                    byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                    connection.setFixedLengthStreamingMode(bytes.length);
                    try (OutputStream output = connection.getOutputStream()) {
                        output.write(bytes);
                    }
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 400
                        ? connection.getErrorStream() : connection.getInputStream();
                result = new Response(status, readAll(stream));
            } catch (Exception e) {
                result = new Response(0, errorJson("network_error",
                        e.getMessage() == null ? "Network request failed." : e.getMessage()));
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
            deliver(callback, result);
        });
    }

    private static String readAll(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    private static void deliver(Callback callback, Response response) {
        if (callback != null) {
            MAIN.post(() -> callback.onComplete(response));
        }
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8").replace("+", "%20");
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String errorJson(String code, String message) {
        try {
            return new JSONObject().put("code", code).put("message", message).toString();
        } catch (JSONException ignored) {
            return "{\"code\":\"network_error\"}";
        }
    }
}
