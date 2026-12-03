package org.telegram.messenger.backend;

import org.telegram.messenger.BuildConfig;

/**
 * Public client configuration for Roshdgram's backend.
 *
 * The Supabase anon/publishable key is intentionally public and must be protected by
 * database RLS. Never place a Supabase service-role key or Cloudflare API token here.
 */
public final class BackendConfig {
    private BackendConfig() {}

    public static String supabaseUrl() {
        return trimTrailingSlash(BuildConfig.SUPABASE_URL);
    }

    public static String supabaseAnonKey() {
        return BuildConfig.SUPABASE_ANON_KEY == null ? "" : BuildConfig.SUPABASE_ANON_KEY.trim();
    }

    public static String workerUrl() {
        return trimTrailingSlash(BuildConfig.ROSHDGRAM_WORKER_URL);
    }

    public static boolean isSupabaseConfigured() {
        return !supabaseUrl().isEmpty() && !supabaseAnonKey().isEmpty();
    }

    public static boolean isWorkerConfigured() {
        return !workerUrl().isEmpty();
    }

    private static String trimTrailingSlash(String value) {
        if (value == null) return "";
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
