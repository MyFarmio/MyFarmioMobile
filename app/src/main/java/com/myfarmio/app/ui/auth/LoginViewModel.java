package com.myfarmio.app.ui.auth;

import android.app.Application;
import android.content.Context;
import android.net.Uri;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.myfarmio.app.auth.SessionManager;
import com.myfarmio.app.auth.AccountSessionValidator;
import com.myfarmio.app.network.SupabaseApiService;
import com.myfarmio.app.network.SupabaseConfig;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class LoginViewModel extends AndroidViewModel {
    public static final String AUTH_REDIRECT_URI = "com.myfarmio.app://auth/callback";

    public final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    public final MutableLiveData<String> errorMessage = new MutableLiveData<>(null);
    public final MutableLiveData<Boolean> loginSuccess = new MutableLiveData<>(false);
    private retrofit2.Call<?> authCall;
    private AccountSessionValidator validator;
    private long authRevision;

    public LoginViewModel(@NonNull Application application) { super(application); }

    public void login(String email, String password, Context context) {
        SessionManager session = SessionManager.getInstance(context);
        authRevision = session.beginAuthAttempt();
        cancelRequests();
        isLoading.setValue(true);
        errorMessage.setValue(null);
        loginSuccess.setValue(false);
        if (!SupabaseConfig.isConfigured()) {
            fail("Falta configurar la URL de Supabase y la clave anon para esta app.");
            return;
        }
        SupabaseApiService api = SupabaseConfig.getRetrofit().create(SupabaseApiService.class);
        Call<SupabaseApiService.LoginResponse> loginCall = api.login(new SupabaseApiService.LoginRequest(email, password));
        authCall = loginCall;
        loginCall.enqueue(new Callback<SupabaseApiService.LoginResponse>() {
            @Override public void onResponse(Call<SupabaseApiService.LoginResponse> call, Response<SupabaseApiService.LoginResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    acceptSession(response.body(), email, context, authRevision);
                } else {
                    if (session.isRevisionCurrent(authRevision)) {
                        isLoading.postValue(false);
                        errorMessage.postValue(authError(response.errorBody(), "El correo o la contraseña no son correctos."));
                    }
                }
            }
            @Override public void onFailure(Call<SupabaseApiService.LoginResponse> call, Throwable error) {
                if (session.isRevisionCurrent(authRevision)) fail("Sin conexión. Verificá tu red.");
            }
        });
    }

    public Uri startGoogleOAuth(Context context) throws Exception {
        if (!SupabaseConfig.isConfigured()) throw new IllegalStateException("Falta configurar Supabase.");
        byte[] random = new byte[32];
        SecureRandom secureRandom = new SecureRandom();
        secureRandom.nextBytes(random);
        String verifier = base64Url(random);
        String challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        SessionManager session = SessionManager.getInstance(context);
        authRevision = session.beginAuthAttempt();
        cancelRequests();
        session.savePendingOAuth(verifier);
        isLoading.setValue(true);
        errorMessage.setValue(null);
        loginSuccess.setValue(false);
        return Uri.parse(SupabaseConfig.SUPABASE_URL).buildUpon()
            .appendPath("auth").appendPath("v1").appendPath("authorize")
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", AUTH_REDIRECT_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "s256")
            .build();
    }

    public void handleGoogleCallback(Uri callback, Context context) {
        SessionManager session = SessionManager.getInstance(context);
        if (session.getPendingOAuthVerifier() == null || session.getPendingOAuthVerifier().isEmpty()) {
            fail("No se pudo validar el retorno de Google. Volvé a iniciar sesión.");
            return;
        }
        authRevision = session.getRevision();
        String verifier = session.getPendingOAuthVerifier();
        session.clearPendingOAuth();
        String error = callback == null ? null : callback.getQueryParameter("error");
        if ("access_denied".equals(error)) {
            isLoading.postValue(false);
            errorMessage.postValue("Cancelaste el inicio con Google.");
            return;
        }
        if (callback == null || verifier == null || verifier.isEmpty()) {
            fail("No se pudo validar el retorno de Google. Volvé a intentarlo.");
            return;
        }
        String code = callback.getQueryParameter("code");
        if (code == null || code.isEmpty()) {
            fail("No se completó el inicio con Google. Volvé a intentarlo.");
            return;
        }
        SupabaseApiService api = SupabaseConfig.getRetrofit().create(SupabaseApiService.class);
        Call<SupabaseApiService.LoginResponse> oauthCall = api.exchangeOAuthCode(new SupabaseApiService.OAuthCodeExchange(code, verifier));
        authCall = oauthCall;
        oauthCall.enqueue(new Callback<SupabaseApiService.LoginResponse>() {
                @Override public void onResponse(Call<SupabaseApiService.LoginResponse> call, Response<SupabaseApiService.LoginResponse> response) {
                    if (!session.isRevisionCurrent(authRevision)) return;
                    if (response.isSuccessful() && response.body() != null) acceptSession(response.body(), null, context, authRevision);
                    else {
                        isLoading.postValue(false);
                        errorMessage.postValue(authError(response.errorBody(), "No se pudo completar el inicio con Google."));
                    }
                }
                @Override public void onFailure(Call<SupabaseApiService.LoginResponse> call, Throwable error) {
                    if (session.isRevisionCurrent(authRevision)) fail("No se pudo conectar con Supabase. Volvé a intentarlo.");
                }
            });
    }

    public void cancelGoogleIfPending(Context context) {
        SessionManager session = SessionManager.getInstance(context);
        if (session.getPendingOAuthVerifier() != null) {
            session.clearPendingOAuth();
            isLoading.postValue(false);
        }
    }

    private void acceptSession(SupabaseApiService.LoginResponse body, String fallbackEmail, Context context, long revision) {
        String accessToken = body.accessToken;
        String refreshToken = body.refreshToken;
        String userId = body.user == null ? null : body.user.id;
        String email = body.user == null || body.user.email == null ? fallbackEmail : body.user.email;
        String name = "";
        if (body.user != null && body.user.userMetadata != null) {
            String candidate = body.user.userMetadata.fullName != null ? body.user.userMetadata.fullName : body.user.userMetadata.name;
            if (candidate != null && !candidate.trim().isEmpty()) name = candidate;
        }
        if (accessToken == null || refreshToken == null || userId == null || userId.isEmpty()
                || email == null || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            fail("No pudimos validar la sesión recibida.");
            return;
        }
        final String resolvedName = name;
        SessionManager session = SessionManager.getInstance(context);
        if (!session.saveSessionIfCurrent(revision, accessToken, refreshToken, userId, email, resolvedName, null, null)) return;
        validator = new AccountSessionValidator(session, revision, result -> {
            if (result.valid && !session.isRevisionCurrent(revision)) return;
            if (!result.valid && session.isRevisionCurrent(revision)) session.clearSession();
            isLoading.postValue(false);
            if (result.valid) loginSuccess.postValue(true);
            else errorMessage.postValue(result.message);
        });
        validator.validate();
    }

    public void reportValidationError(String message) { if (message != null) errorMessage.setValue(message); }
    public void cancelPendingAndReset() { cancelRequests(); isLoading.setValue(false); loginSuccess.setValue(false); }
    private void cancelRequests() {
        if (authCall != null) { authCall.cancel(); authCall = null; }
        if (validator != null) { validator.cancel(); validator = null; }
    }
    @Override protected void onCleared() { cancelRequests(); super.onCleared(); }

    private String authError(ResponseBody body, String fallback) {
        String message = fallback;
        try (ResponseBody responseBody = body) {
            String text = responseBody == null ? null : responseBody.string();
            if (text != null && !text.isEmpty()) {
                JSONObject json = new JSONObject(text);
                String candidate = json.optString("error_description", json.optString("msg", json.optString("message", "")));
                if (!candidate.isEmpty()) message = candidate;
            }
        } catch (Exception ignored) { }
        String normalized = message.toLowerCase();
        if (normalized.contains("invalid login credentials") || normalized.contains("invalid_credentials")) return "El correo o la contraseña no son correctos.";
        if (normalized.contains("email not confirmed")) return "Confirmá tu correo antes de ingresar.";
        return message;
    }

    private void fail(String message) { isLoading.postValue(false); errorMessage.postValue(message); }
    private static String base64Url(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }
}
