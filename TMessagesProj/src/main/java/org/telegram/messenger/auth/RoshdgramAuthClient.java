/*
 * Roshdgram email authentication client.
 *
 * Uses the Cloudflare Worker as the only public API origin and Supabase Auth
 * with a publishable key. No service-role key or privileged credential is
 * embedded in the Android application.
 */
package org.telegram.messenger.auth;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class RoshdgramAuthClient {
    private static final String API_BASE = "https://roshdgram-api.saelin-bot.workers.dev";
    private static final String PUBLISHABLE_KEY = "sb_publishable_3AulgYtuHHhTcNfys5XM7Q_OUYekM3O";
    private static final String PREFS = "roshdgram_auth_secure";
    private static final String SESSION_KEY = "session_v1";
    private static final String KEY_ALIAS = "roshdgram_auth_v1";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RoshdgramAuthClient() {}

    public interface Callback {
        void onSuccess(JSONObject data);
        void onError(String message);
    }

    /** Sends a one-time email code. Supabase controls delivery and code expiry. */
    public static void sendEmailCode(Context context, String email, Callback callback) {
        if (email == null || !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
            postError(callback, "آدرس ایمیل معتبر نیست.");
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("email", email.trim().toLowerCase(java.util.Locale.ROOT));
            body.put("create_user", true);
            body.put("data", new JSONObject().put("display_name", "کاربر رشدگرام"));
        } catch (Exception e) {
            postError(callback, "ساخت درخواست ورود ناموفق بود.");
            return;
        }
        execute(() -> request("/auth/v1/otp", "POST", body, null), callback);
    }

    /** Verifies the email code and stores the resulting session encrypted by Android Keystore. */
    public static void verifyEmailCode(Context context, String email, String code, Callback callback) {
        if (email == null || !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
            postError(callback, "آدرس ایمیل معتبر نیست.");
            return;
        }
        if (code == null || !code.trim().matches("[0-9]{6,8}")) {
            postError(callback, "کد تأیید معتبر نیست.");
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("type", "email");
            body.put("email", email.trim().toLowerCase(java.util.Locale.ROOT));
            body.put("token", code.trim());
        } catch (Exception e) {
            postError(callback, "ساخت درخواست تأیید ناموفق بود.");
            return;
        }

        EXECUTOR.execute(() -> {
            try {
                JSONObject result = request("/auth/v1/verify", "POST", body, null);
                if (result.has("access_token") && result.has("refresh_token")) {
                    saveSession(context.getApplicationContext(), result);
                    postSuccess(callback, result);
                } else {
                    postError(callback, "پاسخ احراز هویت کامل نیست؛ دوباره تلاش کن.");
                }
            } catch (Exception e) {
                postError(callback, safeMessage(e));
            }
        });
    }

    /** Returns the current access token if one is stored and has not expired. */
    public static String getAccessToken(Context context) {
        JSONObject session = readSession(context.getApplicationContext());
        if (session == null) return null;
        long expiresAt = session.optLong("expires_at", 0L);
        if (expiresAt > 0L && System.currentTimeMillis() / 1000L >= expiresAt - 60L) return null;
        String token = session.optString("access_token", null);
        return token == null || token.isEmpty() ? null : token;
    }

    /** Returns the authenticated Supabase user id from the encrypted session. */
    public static String getUserId(Context context) {
        JSONObject session = readSession(context.getApplicationContext());
        if (session == null) return null;
        JSONObject user = session.optJSONObject("user");
        return user == null ? null : user.optString("id", null);
    }

    /** Returns the authenticated email address from the encrypted session. */
    public static String getEmail(Context context) {
        JSONObject session = readSession(context.getApplicationContext());
        if (session == null) return null;
        JSONObject user = session.optJSONObject("user");
        return user == null ? null : user.optString("email", null);
    }

    /** Refreshes an expired session using the refresh token. */
    public static void refreshSession(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                JSONObject old = readSession(app);
                if (old == null || old.optString("refresh_token", "").isEmpty()) {
                    postError(callback, "نشست فعالی وجود ندارد؛ دوباره وارد شو.");
                    return;
                }
                JSONObject body = new JSONObject().put("refresh_token", old.getString("refresh_token"));
                JSONObject result = request("/auth/v1/token?grant_type=refresh_token", "POST", body, null);
                if (!result.has("access_token") || !result.has("refresh_token")) {
                    postError(callback, "تمدید نشست ناموفق بود.");
                    return;
                }
                saveSession(app, result);
                postSuccess(callback, result);
            } catch (Exception e) {
                postError(callback, safeMessage(e));
            }
        });
    }

    /** Revokes the server session when possible, then removes the local encrypted session. */
    public static void signOut(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            JSONObject session = readSession(app);
            try {
                if (session != null) {
                    String token = session.optString("access_token", "");
                    if (!token.isEmpty()) request("/auth/v1/logout", "POST", new JSONObject(), token);
                }
            } catch (Exception ignored) {
                // Local sign-out must still complete if the network is unavailable.
            } finally {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(SESSION_KEY).apply();
                postSuccess(callback, new JSONObject());
            }
        });
    }

    private interface RequestWork {
        JSONObject run() throws Exception;
    }

    private static void execute(RequestWork work, Callback callback) {
        EXECUTOR.execute(() -> {
            try {
                postSuccess(callback, work.run());
            } catch (Exception e) {
                postError(callback, safeMessage(e));
            }
        });
    }

    private static JSONObject request(String path, String method, JSONObject body, String bearer) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(API_BASE + path).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("apikey", PUBLISHABLE_KEY);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("X-Client-Info", "roshdgram-android/1.0");
            if (bearer != null && !bearer.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + bearer);
            }
            if (body != null) {
                connection.setDoOutput(true);
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String response = readFully(stream);
            JSONObject json = response.isEmpty() ? new JSONObject() : new JSONObject(response);
            if (status < 200 || status >= 300) {
                String message = json.optString("msg",
                        json.optString("message", json.optString("error_description",
                                json.optString("error", "درخواست ناموفق بود (HTTP " + status + ")."))));
                throw new AuthException(message);
            }
            return json;
        } finally {
            if (connection != null) connection.disconnect();
        }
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

    private static void saveSession(Context context, JSONObject session) throws Exception {
        ensureKey();
        JSONObject normalized = new JSONObject(session.toString());
        if (!normalized.has("expires_at")) {
            normalized.put("expires_at", System.currentTimeMillis() / 1000L
                    + Math.max(60L, normalized.optLong("expires_in", 3600L)));
        }
        byte[] iv;
        byte[] encrypted;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getKey());
        iv = cipher.getIV();
        encrypted = cipher.doFinal(normalized.toString().getBytes(StandardCharsets.UTF_8));
        byte[] packed = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
        String encoded = Base64.encodeToString(packed, Base64.NO_WRAP);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(SESSION_KEY, encoded).apply();
    }

    private static JSONObject readSession(Context context) {
        try {
            String encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(SESSION_KEY, null);
            if (encoded == null) return null;
            byte[] packed = Base64.decode(encoded, Base64.NO_WRAP);
            if (packed.length <= 12) return null;
            byte[] iv = new byte[12];
            byte[] encrypted = new byte[packed.length - 12];
            System.arraycopy(packed, 0, iv, 0, 12);
            System.arraycopy(packed, 12, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getKey(), new GCMParameterSpec(128, iv));
            return new JSONObject(new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8));
        } catch (Exception e) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(SESSION_KEY).apply();
            return null;
        }
    }

    private static void ensureKey() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        if (store.containsAlias(KEY_ALIAS)) return;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        generator.generateKey();
    }

    private static Key getKey() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        return store.getKey(KEY_ALIAS, null);
    }

    private static String safeMessage(Exception error) {
        if (error instanceof AuthException) return error.getMessage();
        if (error instanceof java.net.SocketTimeoutException) return "ارتباط با سرور زمان‌بر شد؛ دوباره تلاش کن.";
        if (error instanceof java.net.UnknownHostException) return "سرور در دسترس نیست؛ اتصال اینترنت را بررسی کن.";
        return "ارتباط امن با سرور برقرار نشد؛ کمی بعد دوباره تلاش کن.";
    }

    private static void postSuccess(Callback callback, JSONObject data) {
        if (callback != null) MAIN.post(() -> callback.onSuccess(data));
    }

    private static void postError(Callback callback, String message) {
        if (callback != null) MAIN.post(() -> callback.onError(message));
    }

    private static final class AuthException extends Exception {
        AuthException(String message) { super(message); }
    }
}