package com.myfarmio.app.ui.common;
import static com.myfarmio.app.ui.common.RecordText.*;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import com.myfarmio.app.R;
import com.myfarmio.app.data.weather.WeatherViewModel;
import java.util.*;

/** XML binders only; fictional data is isolated in the demo repository. */
public final class StitchUi {
    private StitchUi() {}
    public static Map<String,Object> demo(WorkspaceViewModel workspace,String module) {
        if (!workspace.isDemo()) return Collections.emptyMap();
        List<Map<String,Object>> rows=workspace.records().list(module);
        return rows.isEmpty()?Collections.emptyMap():rows.get(0);
    }
    public static void text(View root,int id,String value) { MobileUi.text(root,id,value); }
    public static void badge(View root,int id,String text,boolean caution,boolean error) {
        TextView view=root.findViewById(id); view.setText(text);
        view.setBackgroundResource(error?R.drawable.stitch_badge_error:caution?R.drawable.stitch_badge_caution:R.drawable.stitch_badge_success);
        view.setTextColor(root.getContext().getColor(error?R.color.error:caution?R.color.secondary:R.color.stitch_primary));
    }
    public static void progress(View root,int id,double value) {
        ((ProgressBar)root.findViewById(id)).setProgress((int)Math.max(0,Math.min(100,value)));
    }
    public static void weather(View root, WeatherViewModel.State state) {
        boolean hasData = state != null && !"—".equals(state.temperature);
        text(root,R.id.weather_station,hasData?state.location:root.getContext().getString(R.string.climate_dashboard_label));
        text(root,R.id.weather_updated,hasData?state.updated:root.getContext().getString(R.string.climate_dashboard_tap));
        text(root,R.id.weather_status,state == null ? root.getContext().getString(R.string.climate_status_no_data) : state.loading ? root.getContext().getString(R.string.climate_status_loading) : state.error == null ? state.condition.toUpperCase() : root.getContext().getString(R.string.climate_status_error));
        text(root,R.id.weather_value_0,hasData?state.temperature:"—");
        text(root,R.id.weather_detail_0,hasData?state.condition:root.getContext().getString(R.string.climate_no_forecast));
        text(root,R.id.weather_value_1,hasData?state.humidity:"—");
        text(root,R.id.weather_detail_1,hasData?root.getContext().getString(R.string.climate_air_humidity):root.getContext().getString(R.string.climate_no_reading));
        text(root,R.id.weather_value_2,hasData?state.wind:"—");
        text(root,R.id.weather_detail_2,hasData?root.getContext().getString(R.string.climate_wind):root.getContext().getString(R.string.climate_no_reading));
    }
    public static void plot(View card,Map<String,Object> row) {
        text(card,R.id.record_title,or(row,"name","Sin nombre"));
        String crop=or(row,"current_crop","—");
        String area=row.get("area_hectares")==null?"—":amount(number(row,"area_hectares"))+" ha";
        text(card,R.id.record_subtitle,crop+" · "+area);
        plotStatus(card,R.id.record_status,value(row,"status"));
    }
    public static void plotStatus(View card,int id,String state) {
        TextView view=card.findViewById(id);
        view.setText(fieldStatusLabel(state));
        boolean caution="monitoring".equals(state);
        boolean error="issue".equals(state)||"problem".equals(state);
        boolean neutral="inactive".equals(state);
        int tint=error?card.getContext().getColor(R.color.error):caution?card.getContext().getColor(R.color.secondary)
            :neutral?card.getContext().getColor(R.color.on_surface_variant):card.getContext().getColor(R.color.stitch_primary);
        view.setTextColor(tint);
        view.setBackgroundResource(error?R.drawable.stitch_badge_error:caution?R.drawable.stitch_badge_caution
            :neutral?R.drawable.stitch_badge_neutral:R.drawable.stitch_badge_success);
        int icon="monitoring".equals(state)?R.drawable.ic_eye:"harvest".equals(state)?R.drawable.st_agriculture
            :error?R.drawable.st_warning:"optimal".equals(state)?R.drawable.st_check_circle:R.drawable.st_schedule;
        setLeadingIcon(card,id,icon,tint);
    }
    public static void animal(View card,Map<String,Object> row) {
        text(card,R.id.record_title,or(row,"tag","Sin caravana"));
        String category = value(row,"category");
        String weight = row.get("weight_kg") == null || number(row,"weight_kg") <= 0 ? "" : amount(number(row,"weight_kg"))+" kg";
        text(card,R.id.record_category,category.isEmpty()?weight:weight.isEmpty()?category:category+" · "+weight);
        String state=value(row,"health_status");
        animalStatus(card,R.id.record_status,state);
    }
    public static void herdStatus(View card,int id,String state) {
        TextView view=card.findViewById(id); view.setText(label(state));
        boolean caution=attention(state)||"monitoring".equals(state)||"watch".equals(state);
        boolean error="health_risk".equals(state)||"critical".equals(state)||"sick".equals(state);
        int tint=error?card.getContext().getColor(R.color.error):caution?0xFF8A5A00:card.getContext().getColor(R.color.stitch_primary);
        view.setTextColor(tint);
        view.setBackgroundResource(error?R.drawable.stitch_badge_error:caution?R.drawable.stitch_badge_caution:R.drawable.stitch_badge_success);
        setLeadingIcon(card,id,error?R.drawable.st_warning:caution?R.drawable.ic_eye:R.drawable.st_check_circle,tint);
    }
    public static void animalStatus(View card,int id,String state) {
        TextView view=card.findViewById(id);
        view.setText("monitoring".equals(state)?"En observación":"health_risk".equals(state)?"Crítico":label(state));
        boolean quarantine="quarantine".equals(state);
        boolean caution=quarantine||"observation".equals(state)||"monitoring".equals(state)||"watch".equals(state);
        boolean error="treatment".equals(state)||"health_risk".equals(state)||"critical".equals(state)||"sick".equals(state);
        int tint=error?card.getContext().getColor(R.color.error):caution?0xFF8A5A00:card.getContext().getColor(R.color.stitch_primary);
        view.setTextColor(tint);
        view.setBackgroundResource(error?R.drawable.stitch_badge_error:caution?R.drawable.stitch_badge_caution:R.drawable.stitch_badge_success);
        int icon=error?R.drawable.st_vaccines:caution?R.drawable.st_shield:R.drawable.st_check_circle;
        setLeadingIcon(card,id,icon,tint);
    }
    private static void setLeadingIcon(View root,int id,int resource,int tint) {
        TextView view=root.findViewById(id);
        android.graphics.drawable.Drawable icon=androidx.core.content.ContextCompat.getDrawable(root.getContext(),resource);
        if(icon==null)return;
        icon=icon.mutate(); icon.setTint(tint);
        int size=MobileUi.dp(root.getContext(),14); icon.setBounds(0,0,size,size);
        view.setCompoundDrawablesRelative(icon,null,null,null);
        view.setCompoundDrawablePadding(MobileUi.dp(root.getContext(),4));
    }
}

