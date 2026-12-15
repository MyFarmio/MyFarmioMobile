package com.myfarmio.app.ui.main;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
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
import com.myfarmio.app.ui.common.MobileUi;
import com.myfarmio.app.ui.common.RecordText;
import com.myfarmio.app.ui.common.WorkspaceViewModel;
import java.lang.reflect.Type;
import java.util.Map;

/** Full-screen inventory detail using the same live record passed from the collection. */
public class InventoryDetailFragment extends Fragment {
    private Map<String,Object> item;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_inventory_detail,parent,false);
    }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        try {
            Type type=new TypeToken<Map<String,Object>>() {}.getType();
            item=new Gson().fromJson(requireArguments().getString("inventory_data",""),type);
        } catch(RuntimeException ignored) { item=null; }
    }

    @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state) {
        super.onViewCreated(view,state);
        if(item==null) {
            Toast.makeText(requireContext(),"No se pudo abrir este insumo.",Toast.LENGTH_LONG).show();
            NavHostFragment.findNavController(this).navigateUp();
            return;
        }
        bind(view);
        view.findViewById(R.id.inventory_detail_back).setOnClickListener(v->NavHostFragment.findNavController(this).navigateUp());
        view.findViewById(R.id.inventory_detail_edit).setOnClickListener(v->editItem());
        view.findViewById(R.id.inventory_detail_delete).setOnClickListener(v->confirmDelete());
    }

    private void bind(View view) {
        String status=RecordText.value(item,"status");
        boolean critical="critical".equals(status),low="low".equals(status);
        String label=status.isEmpty()?"—":critical?"Crítico":low?"Bajo":available(status)?"Disponible":RecordText.label(status);
        int tint=requireContext().getColor(critical?R.color.error:low?R.color.secondary:available(status)?R.color.stitch_primary:R.color.on_surface_variant);
        TextView badge=view.findViewById(R.id.inventory_detail_status);
        badge.setText(label);
        badge.setTextColor(tint);
        badge.setBackgroundResource(critical?R.drawable.stitch_badge_error:low?R.drawable.stitch_badge_caution:available(status)?R.drawable.stitch_badge_success:R.drawable.stitch_badge_neutral);
        int icon=critical?R.drawable.st_warning:low?R.drawable.ic_eye:available(status)?R.drawable.st_check_circle:R.drawable.st_inventory_2;
        android.graphics.drawable.Drawable leading=androidx.core.content.ContextCompat.getDrawable(requireContext(),icon);
        if(leading!=null) {
            leading=leading.mutate(); leading.setTint(tint);
            int size=MobileUi.dp(requireContext(),14); leading.setBounds(0,0,size,size);
            badge.setCompoundDrawablesRelative(leading,null,null,null); badge.setCompoundDrawablePadding(MobileUi.dp(requireContext(),4));
        }
        MobileUi.text(view,R.id.inventory_detail_name,RecordText.or(item,"name","Sin nombre"));

        String unit=RecordText.value(item,"unit");
        boolean hasQuantity=item.get("quantity")!=null||item.get("current_quantity")!=null;
        double quantity=item.get("quantity")!=null?RecordText.number(item,"quantity"):RecordText.number(item,"current_quantity");
        boolean hasTarget=item.get("capacity")!=null||item.get("target_quantity")!=null;
        double target=item.get("capacity")!=null?RecordText.number(item,"capacity"):RecordText.number(item,"target_quantity");
        MobileUi.text(view,R.id.inventory_detail_quantity,hasQuantity?RecordText.amount(quantity)+(unit.isEmpty()?"":" "+unit):"—");
        String ratio=hasTarget&&target>0&&hasQuantity?RecordText.amount(quantity/target*100)+" % del objetivo":"— del objetivo";
        MobileUi.text(view,R.id.inventory_detail_ratio,ratio);
        int percent=hasTarget&&target>0&&hasQuantity?(int)Math.max(0,Math.min(100,Math.round(quantity/target*100))):0;
        ProgressBar progress=view.findViewById(R.id.inventory_detail_progress);
        progress.setProgress(percent);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(tint));
        TextView stockValue=view.findViewById(R.id.inventory_detail_quantity);
        stockValue.setTextColor(tint);

        String category=RecordText.value(item,"category");
        MobileUi.text(view,R.id.inventory_detail_category,category.isEmpty()?"—":RecordText.label(category));
        MobileUi.text(view,R.id.inventory_detail_lot,RecordText.or(item,"lot","—"));
        MobileUi.text(view,R.id.inventory_detail_target,hasTarget?RecordText.amount(target)+(unit.isEmpty()?"":" "+unit):"—");
        String reorder=RecordText.value(item,"reorder_point");
        MobileUi.text(view,R.id.inventory_detail_reorder,reorder.isEmpty()?"—":RecordText.amount(RecordText.number(item,"reorder_point"))+(unit.isEmpty()?"":" "+unit));
        String expiry=RecordText.value(item,"expiry_date");
        if(expiry.isEmpty()) expiry=RecordText.value(item,"expiry");
        MobileUi.text(view,R.id.inventory_detail_expiry,expiry.isEmpty()?"—":RecordText.dateLabel(expiry));
        MobileUi.text(view,R.id.inventory_detail_location,RecordText.or(item,"location",RecordText.or(item,"depot",RecordText.or(item,"storage_location","—"))));
        String observations=RecordText.or(item,"observations",RecordText.or(item,"description",RecordText.value(item,"notes")));
        MobileUi.text(view,R.id.inventory_detail_observations,observations.isEmpty()?"—":observations);
    }

    private boolean available(String status) { return "ok".equals(status)||"healthy".equals(status); }

    private void editItem() {
        NavController navigation=NavHostFragment.findNavController(this);
        NavBackStackEntry previous=navigation.getPreviousBackStackEntry();
        if(previous==null) return;
        previous.getSavedStateHandle().set("inventory_edit_result",new Gson().toJson(item));
        navigation.navigateUp();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(requireContext()).setTitle("¿Eliminar este insumo?")
            .setMessage("Se ocultará de la lista en la web y en mobile.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(dialog,which)->deleteItem()).show();
    }

    private void deleteItem() {
        WorkspaceViewModel workspace=new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class);
        workspace.prepare(SessionManager.getInstance(requireContext()));
        if(workspace.isDemo()) {
            try { workspace.records().delete("inventory",RecordText.value(item,"id")); finishDelete(); }
            catch(IllegalArgumentException error) {
                new MaterialAlertDialogBuilder(requireContext()).setTitle("No se puede eliminar").setMessage(error.getMessage()).setPositiveButton("Entendido",null).show();
            }
            return;
        }
        SupabaseRecordRepository remote=new SupabaseRecordRepository(requireContext(),SessionManager.getInstance(requireContext()));
        remote.deleteAsync("inventory",RecordText.value(item,"id"),error->{
            if(!isAdded()) return;
            if(error!=null) Toast.makeText(requireContext(),error,Toast.LENGTH_LONG).show(); else finishDelete();
        });
    }

    private void finishDelete() {
        NavController navigation=NavHostFragment.findNavController(this);
        NavBackStackEntry previous=navigation.getPreviousBackStackEntry();
        if(previous!=null) previous.getSavedStateHandle().set("inventory_deleted_result",true);
        navigation.navigateUp();
    }
}
