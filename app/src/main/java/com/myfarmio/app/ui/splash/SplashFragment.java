package com.myfarmio.app.ui.splash;

import android.animation.ValueAnimator;
import android.graphics.drawable.Animatable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.Navigation;

import com.myfarmio.app.R;
import com.myfarmio.app.auth.SessionManager;
import com.myfarmio.app.auth.AccountSessionValidator;
import com.myfarmio.app.network.SupabaseConfig;
import com.myfarmio.app.ui.auth.LoginViewModel;

public class SplashFragment extends Fragment {

    private static final long SPLASH_FALLBACK_MS = 1_750L;
    private static final long REDUCED_MOTION_DELAY_MS = 350L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean navigationHandled;
    private boolean splashFinished;
    private boolean validationFinished;
    private boolean openMain;
    private String validationMessage;
    private ImageView splashAnimation;
    private View splashWordmark;
    private AccountSessionValidator validator;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_splash, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        SessionManager session = SessionManager.getInstance(requireContext());
        if (!session.isLoggedIn()) {
            if (session.hasStoredSession()) {
                long revision = session.getRevision();
                validator = new AccountSessionValidator(session, revision, result -> {
                    openMain = result.valid;
                    validationMessage = result.message;
                    validationFinished = true;
                    navigateWhenReady(view);
                });
                if (SupabaseConfig.isConfigured()) validator.validate();
                else {
                    session.clearSession();
                    validationMessage = "Falta configurar la conexión con Supabase.";
                    validationFinished = true;
                }
            } else {
                validationFinished = true;
            }
        } else {
            long revision = session.getRevision();
            if (!SupabaseConfig.isConfigured()) {
                session.clearSession();
                validationMessage = "Falta configurar la conexión con Supabase.";
                validationFinished = true;
            } else {
                validator = new AccountSessionValidator(session, revision, result -> {
                    openMain = result.valid;
                    validationMessage = result.message;
                    validationFinished = true;
                    navigateWhenReady(view);
                });
                validator.validate();
            }
        }
        splashAnimation = view.findViewById(R.id.splash_animation);
        splashWordmark = view.findViewById(R.id.splash_wordmark);
        if (ValueAnimator.areAnimatorsEnabled()) {
            playLogoAnimation();
            handler.postDelayed(() -> finishSplash(view), SPLASH_FALLBACK_MS);
        } else {
            showLogoImmediately();
            handler.postDelayed(() -> finishSplash(view), REDUCED_MOTION_DELAY_MS);
        }
    }

    private void playLogoAnimation() {
        if (splashAnimation.getDrawable() instanceof Animatable) {
            ((Animatable) splashAnimation.getDrawable()).start();
        }
        splashWordmark.animate().alpha(1f).setStartDelay(650L).setDuration(350L)
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    private void showLogoImmediately() {
        splashAnimation.setImageResource(R.drawable.ic_launcher_mark);
        splashWordmark.setAlpha(1f);
    }

    private void finishSplash(@NonNull View view) {
        splashFinished = true;
        navigateWhenReady(view);
    }

    private void navigateWhenReady(@NonNull View view) {
        if (!splashFinished || !validationFinished || navigationHandled || getView() != view || !isAdded()) return;
        navigationHandled = true;
        NavController navController = Navigation.findNavController(view);
        if (openMain) {
            navController.navigate(R.id.action_splash_to_main);
        } else {
            if (validationMessage != null) {
                new ViewModelProvider(requireActivity()).get(LoginViewModel.class).reportValidationError(validationMessage);
            }
            navController.navigate(R.id.action_splash_to_welcome);
        }
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        if (validator != null) { validator.cancel(); validator = null; }
        cancelLogoAnimations();
        super.onDestroyView();
    }

    private void cancelLogoAnimations() {
        if (splashAnimation != null && splashAnimation.getDrawable() instanceof Animatable) {
            ((Animatable) splashAnimation.getDrawable()).stop();
        }
        if (splashWordmark != null) splashWordmark.animate().cancel();
        splashAnimation = null;
        splashWordmark = null;
    }
}
