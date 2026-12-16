package com.myfarmio.app.ui.welcome;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.myfarmio.app.R;
import com.myfarmio.app.ui.common.MobileUi;

public class WelcomeFragment extends Fragment {
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_welcome, parent, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        View content = view.findViewById(R.id.welcome_content);
        float density = getResources().getDisplayMetrics().density;
        int horizontalPadding = Math.round(26 * density);
        int topPadding = Math.round(28 * density);
        int bottomPadding = Math.round(24 * density);
        ViewCompat.setOnApplyWindowInsetsListener(view, (root, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            content.setPadding(horizontalPadding, topPadding + systemBars.top,
                horizontalPadding, bottomPadding + systemBars.bottom);
            return insets;
        });
        view.findViewById(R.id.btn_login).setOnClickListener(v -> finish());
        MobileUi.enter(view.findViewById(R.id.welcome_art));
        MobileUi.enter(view.findViewById(R.id.welcome_title));
        MobileUi.enter(view.findViewById(R.id.welcome_description));
        MobileUi.enter(view.findViewById(R.id.btn_login));
    }

    private void finish() {
        OnboardingPreferences.complete(requireContext());
        NavHostFragment.findNavController(this).navigate(R.id.action_welcome_to_login);
    }
}
