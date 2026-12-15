package com.myfarmio.app.ui.common;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.myfarmio.app.R;

/** Keeps task status labels, badge colors, and icons consistent in cards and details. */
public final class TaskStatusStyle {
    private TaskStatusStyle() {}

    public static void bind(TextView view, String status) {
        Context context=view.getContext();
        int color=context.getColor(color(status));
        view.setText(RecordText.label(status));
        view.setTextColor(color);
        view.setBackgroundResource(background(status));
        Drawable icon=ContextCompat.getDrawable(context,icon(status));
        if(icon!=null) {
            icon=icon.mutate();
            icon.setTint(color);
            int size=Math.round(15*context.getResources().getDisplayMetrics().density);
            icon.setBounds(0,0,size,size);
            view.setCompoundDrawablesRelative(icon,null,null,null);
            view.setCompoundDrawablePadding(Math.round(4*context.getResources().getDisplayMetrics().density));
        }
    }

    public static int color(String status) {
        switch(status) {
            case "planned": case "in_progress": return R.color.status_in_progress;
            case "in_review": return R.color.status_in_review;
            case "completed": case "done": return R.color.status_completed;
            case "cancelled": return R.color.status_cancelled;
            case "pending": default: return R.color.status_pending;
        }
    }

    private static int background(String status) {
        switch(status) {
            case "planned": case "in_progress": return R.drawable.bg_task_status_progress;
            case "in_review": return R.drawable.bg_task_status_review;
            case "completed": case "done": return R.drawable.stitch_badge_success;
            case "cancelled": return R.drawable.stitch_badge_error;
            case "pending": default: return R.drawable.bg_task_status_pending;
        }
    }

    private static int icon(String status) {
        switch(status) {
            case "planned": return R.drawable.st_calendar_month;
            case "in_progress": return R.drawable.st_task_alt;
            case "in_review": return R.drawable.ic_eye;
            case "completed": case "done": return R.drawable.st_check_circle;
            case "cancelled": return R.drawable.st_warning;
            case "pending": default: return R.drawable.st_schedule;
        }
    }
}
