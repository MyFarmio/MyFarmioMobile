package com.myfarmio.app.ui.tasks;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.myfarmio.app.R;
import com.myfarmio.app.auth.SessionManager;
import com.myfarmio.app.data.SupabaseRecordRepository;
import com.myfarmio.app.ui.common.WorkspaceViewModel;
import com.myfarmio.app.ui.common.MobileUi;
import com.myfarmio.app.ui.common.RecordText;
import com.myfarmio.app.ui.common.TaskStatusStyle;
import java.lang.reflect.Type;
import java.time.LocalDate;
import java.util.Map;

/** Full-screen task detail that presents the same task row used by the collection. */
public class TaskDetailFragment extends Fragment {
    private Map<String, Object> task;

    public TaskDetailFragment() { super(R.layout.fragment_task_detail); }

    @SuppressWarnings("unchecked")
    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        try {
            String serialized = requireArguments().getString("task_data", "");
            Type type = new TypeToken<Map<String, Object>>() {}.getType();
            task = new Gson().fromJson(serialized, type);
        } catch (RuntimeException ignored) {
            task = null;
        }
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        if (task == null) {
            android.widget.Toast.makeText(requireContext(), "No se pudo abrir esta tarea.", android.widget.Toast.LENGTH_LONG).show();
            NavHostFragment.findNavController(this).navigateUp();
            return;
        }
        bind(view);
        view.findViewById(R.id.task_detail_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        view.findViewById(R.id.task_detail_edit).setOnClickListener(v -> editTask(view));
        view.findViewById(R.id.task_detail_delete).setOnClickListener(v -> deleteTask());
    }

    private void bind(View view) {
        String status = RecordText.value(task, "status");
        TextView statusView = view.findViewById(R.id.detail_task_status);
        TaskStatusStyle.bind(statusView,status);

        String priority = RecordText.value(task, "priority");
        TextView priorityView = view.findViewById(R.id.detail_task_priority);
        priorityView.setText(priority.isEmpty() ? "" : "Prioridad " + RecordText.label(priority).toLowerCase(new java.util.Locale("es", "AR")));
        view.findViewById(R.id.detail_task_priority_icon).setVisibility(priority.isEmpty() ? View.GONE : View.VISIBLE);
        if ("high".equals(priority) || "urgent".equals(priority))
            priorityView.setTextColor(requireContext().getColor(R.color.error));
        ImageView priorityIcon = view.findViewById(R.id.detail_task_priority_icon);
        priorityIcon.setImageTintList(ColorStateList.valueOf(priorityView.getCurrentTextColor()));

        MobileUi.text(view, R.id.detail_task_title, RecordText.or(task, "title", "Sin título"));
        MobileUi.text(view, R.id.detail_task_description, RecordText.or(task, "description", "—"));
        MobileUi.text(view, R.id.detail_task_observations, RecordText.or(task, "observations", "—"));

        boolean isLate = RecordText.overdue(task, LocalDate.now());
        String dueDate = RecordText.value(task, "due_date").isEmpty() ? "Sin fecha" : RecordText.dateLabel(RecordText.value(task, "due_date"));
        TextView due = view.findViewById(R.id.detail_task_due);
        due.setText((isLate ? "Vencida · " : "Vence · ") + dueDate);
        due.setTextColor(requireContext().getColor(isLate ? R.color.error : R.color.on_surface_variant));
        setLeadingIcon(due, isLate ? R.drawable.st_warning : R.drawable.st_calendar_month, due.getCurrentTextColor(), 16);

        boolean hasProgress = task.get("progress") != null;
        int progressAmount = hasProgress ? (int) Math.max(0, Math.min(100, RecordText.number(task, "progress"))) : 0;
        ProgressBar progress = view.findViewById(R.id.detail_task_progress);
        progress.setProgress(progressAmount);
        progress.setContentDescription(hasProgress ? "Avance registrado: " + progressAmount + "%" : "Avance no informado");
        MobileUi.text(view, R.id.detail_task_progress_text, "Avance · " + (hasProgress ? progressAmount + " %" : "—"));

        bindRow(view.findViewById(R.id.detail_task_entity), R.drawable.st_map, "Lote / entidad",
            RecordText.or(task, "related_entity_name", "—"));
        bindRow(view.findViewById(R.id.detail_task_responsible), R.drawable.ic_task_person, "Responsable", responsibleLabel());
        String start = RecordText.value(task, "start_date");
        bindRow(view.findViewById(R.id.detail_task_start), R.drawable.ic_task_play, "Fecha de inicio",
            start.isEmpty() ? "—" : RecordText.dateLabel(start));
    }

    private void bindRow(View row, int icon, String label, String value) {
        ImageView image = row.findViewById(R.id.task_detail_row_icon);
        image.setImageResource(icon);
        image.setImageTintList(ColorStateList.valueOf(0xFF555D54));
        MobileUi.text(row, R.id.task_detail_row_label, label);
        MobileUi.text(row, R.id.task_detail_row_value, value);
    }

    private void setLeadingIcon(TextView target, int resource, int tint, int sizeDp) {
        android.graphics.drawable.Drawable icon = androidx.core.content.ContextCompat.getDrawable(requireContext(), resource);
        if (icon == null) return;
        icon = icon.mutate();
        icon.setTint(tint);
        int size = Math.round(sizeDp * getResources().getDisplayMetrics().density);
        icon.setBounds(0, 0, size, size);
        target.setCompoundDrawablesRelative(icon, null, null, null);
        target.setCompoundDrawablePadding(Math.round(4 * getResources().getDisplayMetrics().density));
    }

    private void editTask(View view) {
        NavController navigation = NavHostFragment.findNavController(this);
        NavBackStackEntry previous = navigation.getPreviousBackStackEntry();
        if (previous == null) return;
        previous.getSavedStateHandle().set("task_edit_result", new Gson().toJson(task));
        navigation.navigateUp();
    }

    private void deleteTask() {
        new MaterialAlertDialogBuilder(requireContext())
            .setTitle("¿Eliminar esta tarea?")
            .setMessage("Se eliminará de la lista de tareas.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Eliminar", (dialog, which) -> deleteConfirmed())
            .show();
    }

    private void deleteConfirmed() {
        WorkspaceViewModel workspace = new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class);
        workspace.prepare(SessionManager.getInstance(requireContext()));
        if (workspace.isDemo()) {
            try {
                workspace.records().delete("tasks", RecordText.value(task, "id"));
                finishDelete();
            } catch (IllegalArgumentException error) {
                new MaterialAlertDialogBuilder(requireContext()).setTitle("No se puede eliminar")
                    .setMessage(error.getMessage()).setPositiveButton("Entendido", null).show();
            }
            return;
        }
        SupabaseRecordRepository remote = new SupabaseRecordRepository(requireContext(), SessionManager.getInstance(requireContext()));
        remote.deleteAsync("tasks", RecordText.value(task, "id"), error -> {
            if (!isAdded()) return;
            if (error != null) android.widget.Toast.makeText(requireContext(), error, android.widget.Toast.LENGTH_LONG).show();
            else finishDelete();
        });
    }

    private void finishDelete() {
        NavController navigation = NavHostFragment.findNavController(this);
        NavBackStackEntry previous = navigation.getPreviousBackStackEntry();
        if (previous != null) previous.getSavedStateHandle().set("task_deleted_result", true);
        navigation.navigateUp();
    }

    private String responsibleLabel() {
        String assigned = RecordText.value(task, "_responsible");
        if (!assigned.isEmpty()) return assigned;
        for (String key : new String[]{"responsible_name", "responsible_user_name", "assignee_name"}) {
            assigned = RecordText.value(task, key);
            if (!assigned.isEmpty()) return assigned;
        }
        Object relation = task.get("responsible");
        if (relation instanceof Map) {
            @SuppressWarnings("unchecked") Map<String,Object> profile = (Map<String,Object>) relation;
            for (String key : new String[]{"full_name", "name", "email"}) {
                assigned = RecordText.value(profile, key);
                if (!assigned.isEmpty()) return assigned;
            }
        }
        String id = RecordText.value(task, "responsible_user_id");
        if (id.isEmpty()) return "—";
        SessionManager session = SessionManager.getInstance(requireContext());
        if (id.equals(session.getUserId()) && session.getUserName() != null) return session.getUserName();
        return id;
    }
}
