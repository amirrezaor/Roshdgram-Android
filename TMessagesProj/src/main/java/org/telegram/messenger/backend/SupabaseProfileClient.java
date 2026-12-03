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

/**
 * Authenticated profile operations for Roshdgram.
 *
 * The client intentionally exposes only self-service fields for updates.
 * Role, verification, premium, ban and account timestamps are server-managed.
 */
public final class SupabaseProfileClient {
    public interface Callback {
        void onSuccess(JSONArray rows);
        void onError(String message, int httpStatus);
    }

    private interface ResponseCallback {
        void onResponse(int status, String body);
        void onError(String message, int status);
    }

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String PROFILE_FIELDS =
            "id,username,display_name,avatar_url,bio,role,is_verified,is_premium,premium_until,is_banned,created_at";

    private final SupabaseAuthClient authClient;

    public SupabaseProfileClient(SupabaseAuthClient authClient) {
        if (authClient == null) {
            throw new IllegalArgumentException("SupabaseAuthClient is required");
        }
        this.authClient = authClient;
    }

    /** Loads the signed-in user's profile row. */
    public void loadMyProfile(Callback callback) {
        withCurrentUserId((userId, token) -> {
            String path = "/rest/v1/profiles?select=" + PROFILE_FIELDS
                    + "&id=eq." + encode(userId) + "&limit=1";
            request("GET", path, null, token, callback);
        }, callback);
    }

    /** Searches visible profiles by username or display name. */
    public void searchProfiles(String searchText, int limit, Callback callback) {
        String term = searchText == null ? "" : searchText.trim();
        if (term.length() < 2) {
            error(callback, "Enter at least 2 characters to search.", 0);
            return;
        }
        final int safeLimit = Math.max(1, Math.min(limit, 50));
        authClient.getValidAccessToken(new SupabaseAuthClient.TokenCallback() {
            @Override
            public void onToken(String token) {
                String pattern = "*" + term.replace("*", "").replace(",", "") + "*";
                String orFilter = "(username.ilike." + pattern
                        + ",display_name.ilike." + pattern + ")";
                String path = "/rest/v1/profiles?select=" + PROFILE_FIELDS
                        + "&or=" + encode(orFilter)
                        + "&is_banned=eq.false&order=username.asc&limit=" + safeLimit;
                request("GET", path, token, callback);
            }

            @Override
            public void onError(String message, int status) {
                error(callback, message, status);
            }
        });
    }

    /**
     * Updates only user-editable fields. Pass null to leave a field unchanged;
     * pass an empty avatar URL or bio to clear that value.
     */
    public void updateMyProfile(String username, String displayName,
                                String avatarUrl, String bio, Callback callback) {
        JSONObject payload = new JSONObject();
        try {
            if (username != null) {
                String value = username.trim();
                if (!value.matches("[A-Za-z0-9_]{3,24}")) {
                    error(callback, "Username must be 3–24 characters (letters, numbers, underscore).", 0);
                    return;
                }
                payload.put("username", value);
            }
            if (displayName != null) {
                String value = displayName.trim();
                if (value.isEmpty() || value.length() > 64) {
                    error(callback, "Display name must be between 1 and 64 characters.", 0);
                    return;
                }
                payload.put("display_name", value);
            }
            if (avatarUrl != null) {
                String value = avatarUrl.trim();
                if (!value.isEmpty() && !value.startsWith("https://")) {
                    error(callback, "Avatar URL must use HTTPS.", 0);
                    return;
                }
                payload.put("avatar_url", value.isEmpty() ? JSONObject.NULL : value);
            }
            if (bio != null) {
                String value = bio.trim();
                if (value.length() > 160) {
                    error(callback, "Bio must be 160 characters or fewer.", 0);
                    return;
                }
                payload.put("bio", value);
            }
        } catch (Exception e) {
            error(callback, "Could not prepare profile update.", 0);
            return;
        }
        if (payload.length() == 0) {
            error(callback, "No profile changes were provided.", 0);
            return;
        }

        withCurrentUserId((userId, token) -> {
            String path = "/rest/v1/profiles?id=eq." + encode(userId)
                    + "&select=" + PROFILE_FIELDS;
            request("PATCH", path, payload, token, callback);
        }, callback);
    }

    private interface UserReady {
        void onReady(String userId, String accessToken);
    }

    private void withCurrentUserId(UserReady ready, Callback callback) {
        authClient.getValidAccessToken(new SupabaseAuthClient.TokenCallback() {
            @Override
            public void onToken(String token) {
                request("GET", "/auth/v1/user", null, token, new ResponseCallback() {
                    @Override
                    public void onResponse(int status, String body) {
                        try {
                            String userId = new JSONObject(body).getString("id");
                            ready.onReady(userId, token);
                        } catch (Exception e) {
                            error(callback, "Could not resolve the signed-in user.", status);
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

    private static void request(String method, String path, JSONObject payload,
                                String token, Callback callback) {
        request(method, path, payload, token, new ResponseCallback() {
            @Override
            public void onResponse(int status, String body) {
                try {
                    success(callback, body.isEmpty() ? new JSONArray() : new JSONArray(body));
                } catch (Exception e) {
                    error(callback, "Invalid profile response from server.", status);
                }
            }

            @Override
            public void onError(String message, int status) {
                error(callback, message, status);
            }
        });
    }

    private static void request(String method, String path, String token,
                                Callback callback) {
        request(method, path, null, token, callback);
    }

    private static void request(String method, String path, JSONObject payload,
                                String token, ResponseCallback callback) {
        if (!BackendConfig.isSupabaseConfigured()) {
            callback.onError("Supabase is not configured.", 0);
            return;
        }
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
                if (status >= 200 && status < 300) {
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

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static void success(Callback callback, JSONArray rows) {
        if (callback != null) MAIN.post(() -> callback.onSuccess(rows));
    }

    private static void error(Callback callback, String message, int status) {
        if (callback != null) MAIN.post(() -> callback.onError(
                message == null || message.trim().isEmpty() ? "Unknown backend error" : message,
                status));
    }
}
