package org.telegram.messenger.backend;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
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

/** First REST vertical slice for one-to-one text messages in the Roshdgram schema. */
public final class SupabaseMessageClient {
    public interface Callback {
        void onSuccess(JSONArray messages);
        void onError(String message, int httpStatus);
    }

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final SupabaseAuthClient authClient;

    public SupabaseMessageClient(SupabaseAuthClient authClient) {
        this.authClient = authClient;
    }

    public void sendDirectMessage(String recipientId, String content, Callback callback) {
        if (recipientId == null || recipientId.trim().isEmpty()
                || content == null || content.trim().isEmpty()) {
            error(callback, "Recipient and message text are required.", 0);
            return;
        }
        authClient.getValidAccessToken(new SupabaseAuthClient.TokenCallback() {
            @Override
            public void onToken(String token) {
                request("GET", "/auth/v1/user", null, token, 200, new ResponseCallback() {
                    @Override
                    public void onResponse(int status, String body) {
                        try {
                            String senderId = new JSONObject(body).getString("id");
                            JSONObject message = new JSONObject();
                            message.put("sender_id", senderId);
                            message.put("recipient_id", recipientId.trim());
                            message.put("content", content.trim());
                            message.put("message_type", "text");
                            request("POST", "/rest/v1/messages?select=*",
                                    message, token, 201, new ResponseCallback() {
                                        @Override
                                        public void onResponse(int postStatus, String responseBody) {
                                            try {
                                                JSONArray result = new JSONArray(responseBody);
                                                success(callback, result);
                                            } catch (Exception e) {
                                                error(callback, "Invalid message response from server.", postStatus);
                                            }
                                        }

                                        @Override
                                        public void onError(String message, int status) {
                                            error(callback, message, status);
                                        }
                                    });
                        } catch (Exception e) {
                            error(callback, "Could not resolve the signed-in Supabase user.", status);
                        }
                    }

                    @Override
                    public void onError(String message, int status) {
                        error(callback, message, status);
                    }
                });
            }

            @Override
            public void onError(String message, int status) {
                error(callback, message, status);
            }
        });
    }

    public void loadDirectConversation(String otherUserId, int limit, Callback callback) {
        if (otherUserId == null || otherUserId.trim().isEmpty()) {
            error(callback, "Other user ID is required.", 0);
            return;
        }
        final int safeLimit = Math.max(1, Math.min(limit, 200));
        authClient.getValidAccessToken(new SupabaseAuthClient.TokenCallback() {
            @Override
            public void onToken(String token) {
                request("GET", "/auth/v1/user", null, token, 200, new ResponseCallback() {
                    @Override
                    public void onResponse(int status, String body) {
                        try {
                            String myId = new JSONObject(body).getString("id");
                            String otherId = otherUserId.trim();
                            String orFilter = "(and(sender_id.eq." + myId + ",recipient_id.eq." + otherId
                                    + "),and(sender_id.eq." + otherId + ",recipient_id.eq." + myId + "))";
                            String query = "/rest/v1/messages?select=*&or="
                                    + URLEncoder.encode(orFilter, "UTF-8")
                                    + "&group_id=is.null&channel_id=is.null&order=created_at.asc&limit=" + safeLimit;
                            request("GET", query, null, token, 200, new ResponseCallback() {
                                @Override
                                public void onResponse(int queryStatus, String responseBody) {
                                    try {
                                        success(callback, new JSONArray(responseBody));
                                    } catch (Exception e) {
                                        error(callback, "Invalid conversation response from server.", queryStatus);
                                    }
                                }

                                @Override
                                public void onError(String message, int status) {
                                    error(callback, message, status);
                                }
                            });
                        } catch (Exception e) {
                            error(callback, "Could not resolve the signed-in Supabase user.", status);
                        }
                    }

                    @Override
                    public void onError(String message, int status) {
                        error(callback, message, status);
                    }
                });
            }

            @Override
            public void onError(String message, int status) {
                error(callback, message, status);
            }
        });
    }

    private interface ResponseCallback {
        void onResponse(int status, String body);
        void onError(String message, int status);
    }

    private static void request(String method, String path, JSONObject payload, String token,
                                int expectedStatus, ResponseCallback callback) {
        EXECUTOR.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(BackendConfig.supabaseUrl() + path);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod(method);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("apikey", BackendConfig.supabaseAnonKey());
                connection.setRequestProperty("Authorization", "Bearer " + token);
                if (payload != null) {
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    connection.setRequestProperty("Prefer", "return=representation");
                    byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                    connection.setFixedLengthStreamingMode(bytes.length);
                    try (OutputStream output = connection.getOutputStream()) {
                        output.write(bytes);
                    }
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String response = readFully(stream);
                if (status == expectedStatus || (status >= 200 && status < 300)) {
                    MAIN.post(() -> callback.onResponse(status, response));
                } else {
                    String message = "Supabase request failed (" + status + ")";
                    try {
                        JSONObject error = new JSONObject(response);
                        message = error.optString("message", error.optString("error", message));
                    } catch (Exception ignored) {}
                    String finalMessage = message;
                    MAIN.post(() -> callback.onError(finalMessage, status));
                }
            } catch (Exception e) {
                String message = e.getMessage() == null ? "Network request failed" : e.getMessage();
                MAIN.post(() -> callback.onError(message, 0));
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private static String readFully(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
        }
        return result.toString();
    }

    private static void success(Callback callback, JSONArray messages) {
        if (callback != null) MAIN.post(() -> callback.onSuccess(messages));
    }

    private static void error(Callback callback, String message, int status) {
        if (callback != null) MAIN.post(() -> callback.onError(message, status));
    }
}
