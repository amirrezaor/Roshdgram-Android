package org.telegram.messenger.backend;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Supabase Auth REST client with encrypted refresh-token persistence. */
public final class SupabaseAuthClient {
    public interface Callback {
        void onSuccess(JSONObject response);
        void onError(String message, int httpStatus);
    }

    public interface TokenCallback {
        void onToken(String accessToken);
        void onError(String message, int httpStatus);
    }

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final SupabaseSessionStore sessionStore;

    public SupabaseAuthClient(Context context) {
        sessionStore = new SupabaseSessionStore(context);
    }

    public void signUp(String email, String password, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email == null ? "" : email.trim());
            body.put("password", password == null ? "" : password);
        } catch (Exception e) {
            deliverError(callback, e.getMessage(), 0);
            return;
        }
        postAuth("/auth/v1/signup", body, null, true, callback);
    }

    public void signInWithPassword(String email, String password, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email == null ? "" : email.trim());
            body.put("password", password == null ? "" : password);
        } catch (Exception e) {
            deliverError(callback, e.getMessage(), 0);
            return;
        }
        postAuth("/auth/v1/token?grant_type=password", body, null, true, callback);
    }

    public void refreshSession(Callback callback) {
        JSONObject current;
        try {
            current = sessionStore.read();
        } catch (Exception e) {
            sessionStore.clear();
            deliverError(callback, "Saved session could not be decrypted. Please sign in again.", 0);
            return;
        }
        if (current == null || current.optString("refresh_token").isEmpty()) {
            deliverError(callback, "No saved Supabase session. Please sign in.", 0);
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("refresh_token", current.getString("refresh_token"));
        } catch (Exception e) {
            deliverError(callback, e.getMessage(), 0);
            return;
        }
        postAuth("/auth/v1/token?grant_type=refresh_token", body, null, true, callback);
    }

    public void getValidAccessToken(TokenCallback callback) {
        JSONObject current;
        try {
            current = sessionStore.read();
        } catch (Exception e) {
            sessionStore.clear();
            if (callback != null) MAIN.post(() -> callback.onError(
                    "Saved session could not be decrypted. Please sign in again.", 0));
            return;
        }
        if (current == null) {
            if (callback != null) MAIN.post(() -> callback.onError("Not signed in", 0));
            return;
        }
        long expiresAt = current.optLong("expires_at", 0L);
        String accessToken = current.optString("access_token", "");
        if (!accessToken.isEmpty() && expiresAt > (System.currentTimeMillis() / 1000L) + 60L) {
            if (callback != null) MAIN.post(() -> callback.onToken(accessToken));
            return;
        }
        refreshSession(new Callback() {
            @Override
            public void onSuccess(JSONObject response) {
                String token = response.optString("access_token", "");
                if (token.isEmpty()) {
                    if (callback != null) callback.onError("Refresh returned no access token", 0);
                } else if (callback != null) {
                    callback.onToken(token);
                }
            }

            @Override
            public void onError(String message, int httpStatus) {
                if (callback != null) callback.onError(message, httpStatus);
            }
        });
    }

    /** Revokes the remote session where possible and clears the local copy immediately. */
    public void signOut(Callback callback) {
        JSONObject current = null;
        try {
            current = sessionStore.read();
        } catch (Exception ignored) {
            // Clear local state even if the encrypted value is unreadable.
        }
        final String accessToken = current == null ? "" : current.optString("access_token", "");
        sessionStore.clear();
        if (accessToken.isEmpty()) {
            if (callback != null) MAIN.post(() -> callback.onSuccess(new JSONObject()));
            return;
        }
        postAuth("/auth/v1/logout", new JSONObject(), accessToken, false, callback);
    }

    private void postAuth(String path, JSONObject body, String bearerToken,
                          boolean persistSession, Callback callback) {
        if (callback == null) return;
        if (!BackendConfig.isSupabaseConfigured()) {
            deliverError(callback, "Supabase is not configured.", 0);
            return;
        }
        EXECUTOR.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(BackendConfig.supabaseUrl() + path);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("apikey", BackendConfig.supabaseAnonKey());
                if (bearerToken != null && !bearerToken.isEmpty()) {
                    connection.setRequestProperty("Authorization", "Bearer " + bearerToken);
                }
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(payload.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(payload);
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String responseText = readFully(stream);
                JSONObject response = responseText.isEmpty()
                        ? new JSONObject() : new JSONObject(responseText);

                if (status >= 200 && status < 300) {
                    if (persistSession && response.has("access_token")
                            && response.has("refresh_token")) {
                        try {
                            long now = System.currentTimeMillis() / 1000L;
                            response.put("expires_at",
                                    response.optLong("expires_at", now + response.optLong("expires_in", 3600L)));
                            sessionStore.save(response);
                        } catch (Exception storageError) {
                            deliverError(callback, "Signed in, but the encrypted session could not be saved.", 0);
                            return;
                        }
                    }
                    MAIN.post(() -> callback.onSuccess(response));
                } else {
                    String message = response.optString("msg",
                            response.optString("message",
                                    response.optString("error_description",
                                            response.optString("error", "Supabase request failed"))));
                    deliverError(callback, message, status);
                }
            } catch (Exception e) {
                deliverError(callback, e.getMessage() == null
                        ? "Network request failed" : e.getMessage(), 0);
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

    private static void deliverError(Callback callback, String message, int status) {
        if (callback == null) return;
        MAIN.post(() -> callback.onError(
                message == null || message.trim().isEmpty()
                        ? "Unknown backend error" : message, status));
    }
}
