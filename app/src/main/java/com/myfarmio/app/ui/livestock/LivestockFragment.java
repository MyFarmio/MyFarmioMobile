package com.myfarmio.app.ui.livestock;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.navigation.NavBackStackEntry;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.Map;
import com.myfarmio.app.ui.common.OperationalFragment;
import com.myfarmio.app.R;

/** Native Ganado presentation backed by the existing read endpoint. */
public class LivestockFragment extends OperationalFragment {
    @Override protected int screenLayout() { return R.layout.fragment_livestock; }
    @Override protected String module() { return "livestock"; }
    @Override protected String title() { return "Ganado"; }
    @Override protected String searchHint() { return "Buscar rodeo o categoría"; }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        view.findViewById(R.id.livestock_record_count).setVisibility(View.VISIBLE);
        setTopMargin(view.findViewById(R.id.collection_search_box), 8);
        setTopMargin(view.findViewById(R.id.collection_toolbar), 8);
        NavBackStackEntry entry = androidx.navigation.fragment.NavHostFragment.findNavController(this).getCurrentBackStackEntry();
        if (entry == null) return;
        androidx.lifecycle.SavedStateHandle result = entry.getSavedStateHandle();
        result.<String>getLiveData("livestock_edit_result").observe(getViewLifecycleOwner(), serialized -> {
            if (serialized == null || serialized.isEmpty()) return;
            String kind = result.get("livestock_edit_kind");
            result.remove("livestock_edit_result");
            result.remove("livestock_edit_kind");
            Type type = new TypeToken<Map<String,Object>>() {}.getType();
            Map<String,Object> record = new Gson().fromJson(serialized, type);
            if (record != null) view.post(() -> editLivestockFromDetail(record, kind));
        });
        result.<Boolean>getLiveData("livestock_deleted_result").observe(getViewLifecycleOwner(), deleted -> {
            if (!Boolean.TRUE.equals(deleted)) return;
            result.remove("livestock_deleted_result");
            reloadCollection();
        });
    }

    public void editLivestockFromDetail(Map<String,Object> record, String kind) {
        if (!isAdded() || record == null) return;
        boolean editAnimal = "animal".equals(kind);
        com.google.android.material.button.MaterialButtonToggleGroup toggle = requireView().findViewById(R.id.collection_kind);
        toggle.check(editAnimal ? R.id.kind_animals : R.id.kind_herds);
        editExistingRecord(record);
    }

    private void setTopMargin(View view, int dp) {
        ViewGroup.LayoutParams raw = view.getLayoutParams();
        if (!(raw instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) raw;
        margins.topMargin = Math.round(dp * view.getResources().getDisplayMetrics().density);
        view.setLayoutParams(margins);
    }
}
