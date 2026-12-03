package org.telegram.messenger.backend;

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

/**
 * Minimal Supabase Auth REST client.
 *
 * This is an isolated first migration slice. It does not replace Telegram's login UI,
 * message transport, or session/account storage yet.
 */
public final class SupabaseAuthClient {
    public interface Callback {
        void onSuccess(JSONObject response);
        void onError(String message, int httpStatus);
    }

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public void signUp(String email, String password, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email == null ? "" : email.trim());
            body.put("password", password == null ? "" : password);
        } catch (Exception e) {
            deliverError(callback, e.getMessage(), 0);
            return;
        }
        postAuth("/auth/v1/signup", body, callback);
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
        postAuth("/auth/v1/token?grant_type=password", body, callback);
    }

    private void postAuth(String path, JSONObject body, Callback callback) {
        if (callback == null) return;
        if (!BackendConfig.isSupabaseConfigured()) {
            deliverError(callback,
                    "Supabase is not configured. Set SUPABASE_ANON_KEY in local.properties or CI secrets.",
                    0);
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
                    MAIN.post(() -> callback.onSuccess(response));
                } else {
                    String message = response.optString("msg",
                            response.optString("message",
                                    response.optString("error_description",
                                            response.optString("error", "Supabase request failed"))));
                    deliverError(callback, message, status);
                }
            } catch (Exception e) {
                deliverError(callback, e.getMessage() == null ? "Network request failed" : e.getMessage(), 0);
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
                message == null || message.trim().isEmpty() ? "Unknown backend error" : message,
                status));
    }
}
