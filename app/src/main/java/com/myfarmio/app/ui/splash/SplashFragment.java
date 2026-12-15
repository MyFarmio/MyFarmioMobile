package com.myfarmio.app.ui.splash;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.Navigation;

import com.airbnb.lottie.LottieAnimationView;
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
    private LottieAnimationView splashAnimation;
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
        if (ValueAnimator.areAnimatorsEnabled()) {
            splashAnimation.enableMergePathsForKitKatAndAbove(true);
            splashAnimation.setRepeatCount(0);
            splashAnimation.setSpeed(1.25f);
            splashAnimation.addAnimatorListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    finishSplash(view);
                }
            });
            splashAnimation.playAnimation();
            handler.postDelayed(() -> finishSplash(view), SPLASH_FALLBACK_MS);
        } else {
            handler.postDelayed(() -> finishSplash(view), REDUCED_MOTION_DELAY_MS);
        }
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
            navController.navigate(R.id.action_splash_to_login);
            if (validationMessage != null) {
                new ViewModelProvider(requireActivity()).get(LoginViewModel.class).reportValidationError(validationMessage);
            }
        }
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        if (validator != null) { validator.cancel(); validator = null; }
        if (splashAnimation != null) {
            splashAnimation.cancelAnimation();
            splashAnimation.removeAllAnimatorListeners();
            splashAnimation = null;
        }
        super.onDestroyView();
    }
}
