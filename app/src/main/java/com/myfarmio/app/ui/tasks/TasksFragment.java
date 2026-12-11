package com.myfarmio.app.ui.tasks;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.navigation.NavBackStackEntry;
import com.myfarmio.app.ui.common.OperationalFragment;
import com.myfarmio.app.R;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.Map;

/** Native Tareas presentation backed by the existing read endpoint. */
public class TasksFragment extends OperationalFragment {
    @Override protected int screenLayout() { return R.layout.fragment_tasks; }
    @Override protected String module() { return "tasks"; }
    @Override protected String title() { return "Tareas"; }
    @Override protected String searchHint() { return "Buscar tarea o campo"; }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        view.findViewById(R.id.collection_eyebrow).setVisibility(View.GONE);
        view.findViewById(R.id.collection_description).setVisibility(View.GONE);
        setTopMargin(view.findViewById(R.id.collection_title), 0);
        setTopMargin(view.findViewById(R.id.collection_search_box), 8);
        setTopMargin(view.findViewById(R.id.collection_toolbar), 8);
        setTopMargin(view.findViewById(R.id.collection_list), 2);
        view.findViewById(R.id.tasks_active_summary).setVisibility(View.VISIBLE);
        view.findViewById(R.id.tasks_record_count).setVisibility(View.VISIBLE);
        android.view.View filter = view.findViewById(R.id.collection_filter);
        ViewGroup.LayoutParams filterParams = filter.getLayoutParams();
        filterParams.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        filterParams.height = Math.round(40 * view.getResources().getDisplayMetrics().density);
        filter.setLayoutParams(filterParams);
        filter.setMinimumHeight(filterParams.height);
        filter.setPadding(Math.round(12 * view.getResources().getDisplayMetrics().density), 0,
            Math.round(12 * view.getResources().getDisplayMetrics().density), 0);
        NavBackStackEntry entry = androidx.navigation.fragment.NavHostFragment.findNavController(this).getCurrentBackStackEntry();
        if (entry != null) {
            androidx.lifecycle.SavedStateHandle results = entry.getSavedStateHandle();
            results.<String>getLiveData("task_edit_result").observe(getViewLifecycleOwner(), serialized -> {
                if (serialized == null || serialized.isEmpty()) return;
                results.remove("task_edit_result");
                Type type = new TypeToken<Map<String,Object>>() {}.getType();
                Map<String,Object> task = new Gson().fromJson(serialized, type);
                if (task != null) view.post(() -> editTaskFromDetail(task));
            });
            results.<Boolean>getLiveData("task_deleted_result").observe(getViewLifecycleOwner(), deleted -> {
                if (!Boolean.TRUE.equals(deleted)) return;
                results.remove("task_deleted_result");
                reloadCollection();
            });
        }
    }

    public void editTaskFromDetail(Map<String, Object> task) { editExistingRecord(task); }

    private void setTopMargin(View view, int dp) {
        ViewGroup.LayoutParams raw = view.getLayoutParams();
        if (!(raw instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) raw;
        margins.topMargin = Math.round(dp * view.getResources().getDisplayMetrics().density);
        view.setLayoutParams(margins);
    }
}
