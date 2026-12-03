/*
 * Supabase REST client for Roshdgram's independent messaging backend.
 * All requests pass through the Cloudflare Worker and use the user's JWT.
 */
package org.telegram.messenger.auth;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RoshdgramApiClient {
    private static final String API_BASE = "https://roshdgram-api.saelin-bot.workers.dev";
    private static final String PUBLISHABLE_KEY = "sb_publishable_3AulgYtuHHhTcNfys5XM7Q_OUYekM3O";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RoshdgramApiClient() {}

    public interface Callback {
        void onSuccess(JSONObject data);
        void onError(String message);
    }

    public static void loadMyProfile(Context context, Callback callback) {
        String userId = RoshdgramAuthClient.getUserId(context);
        if (userId == null) {
            fail(callback, "ابتدا وارد حساب رشدگرام شو.");
            return;
        }
        get(context, "/rest/v1/profiles?select=id,username,display_name,avatar_url,bio,role,is_verified,is_premium&id=eq."
                + encode(userId), callback);
    }

    public static void searchUsers(Context context, String query, Callback callback) {
        String userId = RoshdgramAuthClient.getUserId(context);
        if (userId == null) {
            fail(callback, "ابتدا وارد حساب رشدگرام شو.");
            return;
        }
        if (query == null || query.trim().length() < 2) {
            fail(callback, "برای جست‌وجو حداقل دو نویسه وارد کن.");
            return;
        }
        String term = query.trim().replace("*", "").replace(",", "").replace("(", "").replace(")", "");
        get(context, "/rest/v1/profiles?select=id,username,display_name,avatar_url"
                + "&id=neq." + encode(userId)
                + "&or=(username.ilike.*" + encode(term) + "*,display_name.ilike.*" + encode(term) + "*)"
                + "&limit=25", callback);
    }

    public static void loadDirectMessages(Context context, String otherUserId, Callback callback) {
        String userId = RoshdgramAuthClient.getUserId(context);
        if (userId == null || otherUserId == null || otherUserId.trim().isEmpty()) {
            fail(callback, "شناسه حساب گفت‌وگو معتبر نیست.");
            return;
        }
        String filter = "(and(sender_id.eq." + userId + ",recipient_id.eq." + otherUserId
                + "),and(sender_id.eq." + otherUserId + ",recipient_id.eq." + userId + "))";
        get(context, "/rest/v1/messages?select=id,sender_id,recipient_id,content,message_type,created_at"
                + "&or=" + encode(filter) + "&order=created_at.asc&limit=200", callback);
    }

    public static void sendDirectMessage(Context context, String recipientId, String message, Callback callback) {
        String userId = RoshdgramAuthClient.getUserId(context);
        if (userId == null || recipientId == null || recipientId.trim().isEmpty()) {
            fail(callback, "حساب گیرنده معتبر نیست.");
            return;
        }
        if (message == null || message.trim().isEmpty()) {
            fail(callback, "متن پیام خالی است.");
            return;
        }
        if (message.length() > 10000) {
            fail(callback, "پیام بیش از حد طولانی است.");
            return;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("sender_id", userId);
            body.put("recipient_id", recipientId);
            body.put("content", message.trim());
            body.put("message_type", "text");
            execute(context, "/rest/v1/messages", "POST", body, callback);
        } catch (Exception e) {
            fail(callback, "ساخت پیام ناموفق بود.");
        }
    }

    private static void get(Context context, String path, Callback callback) {
        execute(context, path, "GET", null, callback);
    }

    private static void execute(Context context, String path, String method, JSONObject body, Callback callback) {
        execute(context, path, method, body, callback, true);
    }

    private static void execute(Context context, String path, String method, JSONObject body,
                                Callback callback, boolean allowRefresh) {
        String token = RoshdgramAuthClient.getAccessToken(context);
        if (token == null) {
            if (!allowRefresh) {
                fail(callback, "نشست منقضی شده است؛ دوباره وارد شو.");
                return;
            }
            RoshdgramAuthClient.refreshSession(context, new RoshdgramAuthClient.Callback() {
                @Override
                public void onSuccess(JSONObject data) {
                    execute(context, path, method, body, callback, false);
                }

                @Override
                public void onError(String message) {
                    fail(callback, message);
                }
            });
            return;
        }
        EXECUTOR.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(API_BASE + path).openConnection();
                connection.setRequestMethod(method);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("apikey", PUBLISHABLE_KEY);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                if ("POST".equals(method)) {
                    connection.setRequestProperty("Prefer", "return=representation");
                    connection.setDoOutput(true);
                    try (OutputStream output = connection.getOutputStream()) {
                        output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String raw = readFully(stream);
                if (status < 200 || status >= 300) {
                    JSONObject error = raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
                    String message = error.optString("message",
                            error.optString("msg", "درخواست ناموفق بود (HTTP " + status + ")."));
                    throw new ApiException(message);
                }
                JSONObject result = new JSONObject();
                if (raw.startsWith("[")) result.put("data", new JSONArray(raw));
                else if (!raw.isEmpty()) result = new JSONObject(raw);
                success(callback, result);
            } catch (Exception e) {
                fail(callback, e instanceof ApiException ? e.getMessage()
                        : "ارتباط با سرور رشدگرام برقرار نشد.");
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private static String readFully(InputStream stream) throws Exception {
        if (stream == null) return "";
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    private static void success(Callback callback, JSONObject result) {
        if (callback != null) MAIN.post(() -> callback.onSuccess(result));
    }

    private static void fail(Callback callback, String message) {
        if (callback != null) MAIN.post(() -> callback.onError(message));
    }

    private static final class ApiException extends Exception {
        ApiException(String message) { super(message); }
    }
}