package com.myfarmio.app.auth;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import com.myfarmio.app.network.SupabaseConfig;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

public class SessionManager {

    private static final String PREFS_NAME = "myfarmio_session";
    private static final String KEY_ACCESS_TOKEN = "access_token";
    private static final String KEY_REFRESH_TOKEN = "refresh_token";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USER_EMAIL = "user_email";
    private static final String KEY_USER_NAME = "user_name";
    private static final String KEY_ORG_ID = "organization_id";
    private static final String KEY_ORG_NAME = "organization_name";
    private static final String KEY_MEMBER_ROLE = "member_role";
    private static final String KEY_ORG_STATUS = "organization_status";
    private static final String KEY_PLAN_NAME = "plan_name";
    private static final String KEY_PLAN_STATUS = "plan_status";
    private static final String KEY_OAUTH_VERIFIER = "oauth_verifier";

    private SharedPreferences prefs;
    private static SessionManager instance;
    private long revision;

    private SessionManager(Context context) {
        try {
            // App data can be cleared while the Android Keystore alias survives on
            // some devices. That orphaned key blocks MasterKey during startup.
            if (context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getAll().isEmpty()) {
                deleteMasterKey();
            }
            prefs = createEncryptedPreferences(context);
            // EncryptedSharedPreferences opens lazily. Reading once here detects
            // restored/corrupt ciphertext before it can crash the splash screen.
            prefs.getAll();
        } catch (GeneralSecurityException | IOException | RuntimeException damagedPreferences) {
            context.deleteSharedPreferences(PREFS_NAME);
            deleteMasterKey();
            try {
                prefs = createEncryptedPreferences(context);
            } catch (GeneralSecurityException | IOException encryptionUnavailable) {
                // Keep an unreadable encrypted file separate from the emergency store.
                prefs = context.getSharedPreferences(PREFS_NAME + "_fallback", Context.MODE_PRIVATE);
            }
        }
        String storedUserId = prefs.getString(KEY_USER_ID, null);
        String storedToken = prefs.getString(KEY_ACCESS_TOKEN, null);
        if ("demo-user-id".equals(storedUserId) || "user-test-001".equals(storedUserId)
            || storedToken != null && (storedToken.startsWith("demo-") || storedToken.startsWith("fake_token_"))) {
            prefs.edit().clear().apply();
        }
    }

    private void deleteMasterKey() {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            keyStore.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS);
        } catch (Exception ignored) {
            // The separate fallback preferences below still let the app start.
        }
    }

    private SharedPreferences createEncryptedPreferences(Context context)
            throws GeneralSecurityException, IOException {
        MasterKey masterKey = new MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build();
        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        );
    }

    public static synchronized SessionManager getInstance(Context context) {
        if (instance == null) {
            instance = new SessionManager(context.getApplicationContext());
        }
        return instance;
    }

    public void saveSession(String accessToken, String refreshToken,
                            String userId, String email, String name,
                            String orgId, String orgName) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_ACCESS_TOKEN, accessToken);
        editor.putString(KEY_REFRESH_TOKEN, refreshToken);
        editor.putString(KEY_USER_ID, userId);
        editor.putString(KEY_USER_EMAIL, email);
        editor.putString(KEY_USER_NAME, name);
        editor.putString(KEY_ORG_ID, orgId);
        editor.putString(KEY_ORG_NAME, orgName);
        editor.apply();

        // Actualizar Retrofit con el nuevo token
        SupabaseConfig.setAuthToken(accessToken);
    }

    public synchronized long beginAuthAttempt() { return ++revision; }
    public synchronized long getRevision() { return revision; }
    public synchronized boolean isRevisionCurrent(long expected) { return revision == expected; }
    public synchronized boolean saveSessionIfCurrent(long expected, String accessToken, String refreshToken,
                                                       String userId, String email, String name,
                                                       String orgId, String orgName) {
        if (revision != expected) return false;
        saveSession(accessToken, refreshToken, userId, email, name, orgId, orgName);
        return true;
    }

    public synchronized boolean updateOrganizationProfileIfCurrent(long expected, String orgId, String orgName,
            String memberRole, String organizationStatus, String planName, String planStatus) {
        if (revision != expected) return false;
        prefs.edit().putString(KEY_ORG_ID, orgId).putString(KEY_ORG_NAME, orgName)
            .putString(KEY_MEMBER_ROLE, memberRole).putString(KEY_ORG_STATUS, organizationStatus)
            .putString(KEY_PLAN_NAME, planName).putString(KEY_PLAN_STATUS, planStatus).apply();
        return true;
    }

    public boolean isLoggedIn() {
        String token = prefs.getString(KEY_ACCESS_TOKEN, null);
        String refresh = prefs.getString(KEY_REFRESH_TOKEN, null);
        String user = prefs.getString(KEY_USER_ID, null);
        String email = prefs.getString(KEY_USER_EMAIL, null);
        return present(token) && present(refresh) && validUserId(user) && present(email)
            && android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches();
    }

    public boolean hasStoredSession() {
        return present(prefs.getString(KEY_ACCESS_TOKEN, null)) || present(prefs.getString(KEY_REFRESH_TOKEN, null))
            || present(prefs.getString(KEY_USER_ID, null)) || present(prefs.getString(KEY_USER_EMAIL, null));
    }

    private boolean present(String value) { return value != null && !value.trim().isEmpty(); }
    private boolean validUserId(String value) {
        if (!present(value)) return false;
        try { return java.util.UUID.fromString(value).toString().equalsIgnoreCase(value); }
        catch (IllegalArgumentException invalid) { return false; }
    }

    public String getAccessToken() {
        return prefs.getString(KEY_ACCESS_TOKEN, null);
    }

    public String getRefreshToken() {
        return prefs.getString(KEY_REFRESH_TOKEN, null);
    }

    public String getUserId() {
        return prefs.getString(KEY_USER_ID, null);
    }

    public String getUserEmail() {
        return prefs.getString(KEY_USER_EMAIL, null);
    }

    public String getUserName() {
        return prefs.getString(KEY_USER_NAME, null);
    }

    public String getOrganizationId() {
        return prefs.getString(KEY_ORG_ID, null);
    }

    public String getOrganizationName() {
        return prefs.getString(KEY_ORG_NAME, null);
    }
    public String getMemberRole() { return prefs.getString(KEY_MEMBER_ROLE, null); }
    public String getOrganizationStatus() { return prefs.getString(KEY_ORG_STATUS, null); }
    public String getPlanName() { return prefs.getString(KEY_PLAN_NAME, null); }
    public String getPlanStatus() { return prefs.getString(KEY_PLAN_STATUS, null); }

    public void savePendingOAuth(String verifier) { prefs.edit().putString(KEY_OAUTH_VERIFIER, verifier).apply(); }

    public String getPendingOAuthVerifier() { return prefs.getString(KEY_OAUTH_VERIFIER, null); }
    public void clearPendingOAuth() { prefs.edit().remove(KEY_OAUTH_VERIFIER).apply(); }

    public synchronized void clearSession() {
        revision++;
        prefs.edit().clear().apply();
        SupabaseConfig.clearAuthToken();
    }

    public void updateAuthTokens(String accessToken, String refreshToken) {
        prefs.edit().putString(KEY_ACCESS_TOKEN, accessToken).putString(KEY_REFRESH_TOKEN, refreshToken).apply();
        SupabaseConfig.setAuthToken(accessToken);
    }

    public synchronized boolean updateAuthTokensIfCurrent(long expected, String expectedRefresh,
                                                           String accessToken, String refreshToken) {
        if (revision != expected || !expectedRefresh.equals(getRefreshToken())) return false;
        updateAuthTokens(accessToken, refreshToken);
        return true;
    }
}
