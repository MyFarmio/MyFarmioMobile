package com.myfarmio.app.auth;

import com.myfarmio.app.network.SupabaseApiService;
import com.myfarmio.app.network.SupabaseConfig;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Validates a Supabase identity and its active organization using only the user's JWT/RLS. */
public final class AccountSessionValidator {
    // Excepción del administrador general: solo evita el control de suscripción.
    // La identidad Supabase, membresía y organización activa siguen siendo obligatorias.
    private static final String PLAN_EXEMPT_EMAIL = "contact.myfarmio@gmail.com";
    public enum Failure { INVALID_ACCOUNT, NO_MEMBERSHIP, ORGANIZATION_UNAVAILABLE, NO_ACTIVE_PLAN, CONNECTION }
    public static final class Result {
        public final boolean valid;
        public final Failure failure;
        public final String message;
        private Result(boolean valid, Failure failure, String message) {
            this.valid = valid; this.failure = failure; this.message = message;
        }
        static Result success() { return new Result(true, null, null); }
        static Result failure(Failure kind, String message) { return new Result(false, kind, message); }
    }
    public interface Listener { void onResult(Result result); }

    private final SessionManager session;
    private final long revision;
    private final Listener listener;
    private volatile Call<?> currentCall;
    private volatile boolean cancelled;
    private boolean invalidatedNotified;

    public AccountSessionValidator(SessionManager session, long revision, Listener listener) {
        this.session = session; this.revision = revision; this.listener = listener;
    }

    public void validate() {
        if (!session.isRevisionCurrent(revision)) return;
        if (!session.isLoggedIn()) {
            reject(Failure.INVALID_ACCOUNT, "La sesión guardada está incompleta. Ingresá de nuevo.");
            return;
        }
        SupabaseApiService api = SupabaseConfig.getRetrofit().create(SupabaseApiService.class);
        enqueue(api.getCurrentUser(), new Callback<SupabaseApiService.User>() {
            @Override public void onResponse(Call<SupabaseApiService.User> call, Response<SupabaseApiService.User> response) {
                if (!isCurrent()) return;
                SupabaseApiService.User user = response.body();
                if (!response.isSuccessful()) {
                    if (response.code() == 401 || response.code() == 404) invalid("La cuenta no está disponible. Ingresá de nuevo.");
                    else unavailable();
                    return;
                }
                if (user == null || empty(user.id) || empty(user.email)
                    || !user.id.equals(session.getUserId())
                    || !android.util.Patterns.EMAIL_ADDRESS.matcher(user.email).matches()) {
                    invalid("No pudimos validar los datos de esta cuenta. Ingresá de nuevo.");
                    return;
                }
                loadMembership(api, user);
            }
            @Override public void onFailure(Call<SupabaseApiService.User> call, Throwable error) { if (isCurrent()) unavailable(); }
        });
    }

    private void loadMembership(SupabaseApiService api, SupabaseApiService.User user) {
        enqueue(api.getMemberships("eq." + user.id, "eq.active", "id,organization_id,role,status,job_title,created_at",
                "created_at.asc", "is.null"), new Callback<List<Map<String, Object>>>() {
            @Override public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (!isCurrent()) return;
                if (!response.isSuccessful()) { if (response.code() == 401) invalid("La sesión venció. Ingresá de nuevo."); else unavailable(); return; }
                List<Map<String, Object>> rows = response.body();
                if (rows == null || rows.isEmpty()) { reject(Failure.NO_MEMBERSHIP, "Tu cuenta no tiene una membresía activa en una organización."); return; }
                Map<String, Object> member = rows.get(0);
                String orgId = string(member.get("organization_id"));
                if (empty(orgId)) { reject(Failure.NO_MEMBERSHIP, "No pudimos encontrar una organización activa para esta cuenta."); return; }
                loadOrganization(api, user, orgId, member);
            }
            @Override public void onFailure(Call<List<Map<String, Object>>> call, Throwable error) { if (isCurrent()) unavailable(); }
        });
    }

    private void loadOrganization(SupabaseApiService api, SupabaseApiService.User user, String orgId, Map<String, Object> member) {
        Map<String, String> query = new HashMap<>();
        query.put("id", "eq." + orgId); query.put("deleted_at", "is.null"); query.put("select", "id,name,status,plan_key");
        enqueue(api.listRecords("organizations", query), new Callback<List<Map<String, Object>>>() {
            @Override public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (!isCurrent()) return;
                if (!response.isSuccessful()) { if (response.code() == 401) invalid("La sesión venció. Ingresá de nuevo."); else unavailable(); return; }
                List<Map<String, Object>> rows = response.body();
                if (rows == null || rows.isEmpty()) { reject(Failure.ORGANIZATION_UNAVAILABLE, "La organización no está disponible."); return; }
                Map<String, Object> organization = rows.get(0);
                if (!"active".equals(string(organization.get("status")))) {
                    reject(Failure.ORGANIZATION_UNAVAILABLE, "La organización está inactiva."); return;
                }
                loadSubscription(api, user, orgId, member, organization);
            }
            @Override public void onFailure(Call<List<Map<String, Object>>> call, Throwable error) { if (isCurrent()) unavailable(); }
        });
    }

    private void loadSubscription(SupabaseApiService api, SupabaseApiService.User user, String orgId,
                                 Map<String, Object> member, Map<String, Object> organization) {
        Map<String, String> query = new HashMap<>();
        query.put("organization_id", "eq." + orgId); query.put("select", "id,plan_id,status,current_period_ends_at,updated_at");
        query.put("order", "updated_at.desc"); query.put("limit", "1");
        enqueue(api.listRecords("organization_subscriptions", query), new Callback<List<Map<String, Object>>>() {
            @Override public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (!isCurrent()) return;
                if (!response.isSuccessful()) {
                    if (response.code() == 401) invalid("La sesión venció. Ingresá de nuevo.");
                    else if (isPlanExempt(user)) complete(user, orgId, member, organization, null, "unknown");
                    else unavailable();
                    return;
                }
                List<Map<String, Object>> rows = response.body();
                if (rows == null || rows.isEmpty()) {
                    if (isPlanExempt(user)) complete(user, orgId, member, organization, null, "no_plan");
                    else reject(Failure.NO_ACTIVE_PLAN, "La organización no tiene un plan vigente.");
                    return;
                }
                Map<String, Object> subscription = rows.get(0);
                String planId = string(subscription.get("plan_id"));
                String status = string(subscription.get("status"));
                boolean isExpired = expired(subscription.get("current_period_ends_at"));
                if (!"active".equals(status) || isExpired || empty(planId)) {
                    if (isPlanExempt(user)) {
                        String visibleStatus = isExpired ? "expired" : empty(status) ? "unknown" : status;
                        if (!empty(planId)) loadPlan(api, user, orgId, member, organization, planId, visibleStatus, true);
                        else complete(user, orgId, member, organization, null, visibleStatus.equals("unknown") ? "no_plan" : visibleStatus);
                        return;
                    }
                    reject(Failure.NO_ACTIVE_PLAN, "El plan de la organización no está activo."); return;
                }
                loadPlan(api, user, orgId, member, organization, planId, status, isPlanExempt(user));
            }
            @Override public void onFailure(Call<List<Map<String, Object>>> call, Throwable error) {
                if (!isCurrent()) return;
                if (isPlanExempt(user)) complete(user, orgId, member, organization, null, "unknown");
                else unavailable();
            }
        });
    }

    private void loadPlan(SupabaseApiService api, SupabaseApiService.User user, String orgId,
                          Map<String, Object> member, Map<String, Object> organization, String planId,
                          String subscriptionStatus, boolean planExempt) {
        Map<String, String> query = new HashMap<>();
        query.put("id", "eq." + planId); query.put("select", "id,name,code"); query.put("limit", "1");
        enqueue(api.listRecords("subscription_plans", query), new Callback<List<Map<String, Object>>>() {
            @Override public void onResponse(Call<List<Map<String, Object>>> call, Response<List<Map<String, Object>>> response) {
                if (!isCurrent()) return;
                if (!response.isSuccessful()) {
                    if (response.code() == 401) invalid("La sesión venció. Ingresá de nuevo.");
                    else if (planExempt) complete(user, orgId, member, organization, null, "unknown");
                    else unavailable();
                    return;
                }
                List<Map<String, Object>> rows = response.body();
                if (rows == null || rows.isEmpty()) {
                    if (planExempt) complete(user, orgId, member, organization, null, subscriptionStatus);
                    else reject(Failure.NO_ACTIVE_PLAN, "No encontramos el plan asociado a la organización.");
                    return;
                }
                String planName = string(rows.get(0).get("name"));
                if (empty(planName) && !planExempt) { unavailable(); return; }
                complete(user, orgId, member, organization, planName, subscriptionStatus);
            }
            @Override public void onFailure(Call<List<Map<String, Object>>> call, Throwable error) {
                if (!isCurrent()) return;
                if (planExempt) complete(user, orgId, member, organization, null, "unknown");
                else unavailable();
            }
        });
    }

    private void complete(SupabaseApiService.User user, String orgId, Map<String, Object> member,
                          Map<String, Object> organization, String planName, String planStatus) {
        String orgName = string(organization.get("name"));
        if (empty(orgName)) { unavailable(); return; }
        String name = session.getUserName() == null ? "" : session.getUserName();
        if (user.userMetadata != null) {
            String candidate = !empty(user.userMetadata.fullName) ? user.userMetadata.fullName : user.userMetadata.name;
            if (!empty(candidate)) name = candidate;
        }
        if (!session.saveSessionIfCurrent(revision, session.getAccessToken(), session.getRefreshToken(),
                user.id, user.email, name, orgId, orgName)) return;
        session.updateOrganizationProfileIfCurrent(revision, orgId, orgName, string(member.get("role")),
                string(organization.get("status")), planName, planStatus);
        finish(Result.success());
    }

    private boolean isPlanExempt(SupabaseApiService.User user) {
        return user != null && user.email != null && PLAN_EXEMPT_EMAIL.equalsIgnoreCase(user.email.trim());
    }

    private synchronized <T> void enqueue(Call<T> call, Callback<T> callback) {
        if (!isCurrent()) { call.cancel(); return; }
        currentCall = call; call.enqueue(callback);
    }
    private synchronized boolean isCurrent() {
        if (cancelled) return false;
        if (session.isRevisionCurrent(revision)) return true;
        if (!invalidatedNotified && !session.hasStoredSession()) {
            invalidatedNotified = true;
            listener.onResult(Result.failure(Failure.INVALID_ACCOUNT, "La sesión venció. Ingresá de nuevo."));
        }
        return false;
    }
    public synchronized void cancel() { cancelled = true; if (currentCall != null) currentCall.cancel(); }
    private void invalid(String message) { reject(Failure.INVALID_ACCOUNT, message); }
    private void reject(Failure failure, String message) {
        if (!isCurrent()) return;
        session.clearSession();
        if (!cancelled) listener.onResult(Result.failure(failure, message));
    }
    private void unavailable() {
        finish(Result.failure(Failure.CONNECTION, "No pudimos validar la cuenta por un problema de conexión o permisos. Revisá tu red e intentá de nuevo."));
    }
    private void finish(Result result) { if (isCurrent()) listener.onResult(result); }
    private static boolean empty(String value) { return value == null || value.trim().isEmpty(); }
    private static String string(Object value) { return value == null ? null : String.valueOf(value); }
    private static boolean expired(Object value) {
        String date = string(value);
        if (empty(date)) return false;
        try { return Instant.parse(date).toEpochMilli() <= System.currentTimeMillis(); }
        catch (Exception ignored) { return true; }
    }
}
