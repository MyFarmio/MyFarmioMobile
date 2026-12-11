package com.myfarmio.app.ui.fields;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import com.myfarmio.app.data.demo.DemoRepository;
import com.myfarmio.app.ui.common.MobileUi;
import com.myfarmio.app.ui.common.RecordText;
import com.myfarmio.app.ui.common.StitchUi;
import com.myfarmio.app.ui.common.WorkspaceViewModel;
import java.lang.reflect.Type;
import java.util.Map;

/** Full-screen lot details backed by the same plot row used by Campos. */
public class FieldDetailFragment extends Fragment {
    private Map<String,Object> plot;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_field_detail,parent,false);
    }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        try {
            Type type=new TypeToken<Map<String,Object>>() {}.getType();
            plot=new Gson().fromJson(requireArguments().getString("plot_data",""),type);
        } catch(RuntimeException ignored) { plot=null; }
    }

    @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state) {
        super.onViewCreated(view,state);
        if(plot==null) {
            Toast.makeText(requireContext(),"No se pudo abrir este lote.",Toast.LENGTH_LONG).show();
            NavHostFragment.findNavController(this).navigateUp();
            return;
        }
        bind(view);
        view.findViewById(R.id.field_detail_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        view.findViewById(R.id.field_detail_edit).setOnClickListener(v -> editPlot());
        view.findViewById(R.id.field_detail_delete).setOnClickListener(v -> confirmDelete());
    }

    private void bind(View view) {
        StitchUi.plotStatus(view,R.id.field_detail_status,RecordText.value(plot,"status"));
        MobileUi.text(view,R.id.field_detail_name,RecordText.or(plot,"name","Sin nombre"));
        String crop=RecordText.or(plot,"current_crop","—");
        String area=plot.get("area_hectares")==null?"—":RecordText.amount(RecordText.number(plot,"area_hectares"))+" ha";
        MobileUi.text(view,R.id.field_detail_crop_area,crop+" · "+area);

        MobileUi.text(view,R.id.field_detail_type,plotTypeLabel(RecordText.value(plot,"plot_type")));
        MobileUi.text(view,R.id.field_detail_zone,RecordText.or(plot,"zone","—"));
        MobileUi.text(view,R.id.field_detail_responsible,responsibleLabel());
        MobileUi.text(view,R.id.field_detail_stage,RecordText.or(plot,"crop_stage","—"));
        MobileUi.text(view,R.id.field_detail_moisture,plot.get("soil_moisture_percent")==null?"—":RecordText.amount(RecordText.number(plot,"soil_moisture_percent"))+" %");
        MobileUi.text(view,R.id.field_detail_yield,RecordText.or(plot,"estimated_yield","—"));
        MobileUi.text(view,R.id.field_detail_rotation,RecordText.or(plot,"rotation","—"));
        MobileUi.text(view,R.id.field_detail_progress,plot.get("progress")==null?"Sin registrar":RecordText.amount(RecordText.number(plot,"progress"))+" %");
        MobileUi.text(view,R.id.field_detail_next_action,RecordText.or(plot,"next_action","—"));
        MobileUi.text(view,R.id.field_detail_notes,RecordText.or(plot,"notes","—"));
    }

    private String plotTypeLabel(String type) {
        switch(type) {
            case "agriculture": return "Agricultura";
            case "livestock": return "Ganadería";
            case "mixed": return "Mixto";
            case "forestry": return "Forestal";
            case "other": return "Otro";
            default: return type.isEmpty()?"—":type;
        }
    }

    private String responsibleLabel() {
        for(String key:new String[]{"responsible_name","responsible_user_name","assignee_name"}) {
            String value=RecordText.value(plot,key);
            if(!value.isEmpty()) return value;
        }
        Object relation=plot.get("responsible");
        if(relation instanceof Map) {
            @SuppressWarnings("unchecked") Map<String,Object> person=(Map<String,Object>)relation;
            for(String key:new String[]{"full_name","name","email"}) {
                String value=RecordText.value(person,key);
                if(!value.isEmpty()) return value;
            }
        }
        String id=RecordText.value(plot,"responsible_user_id");
        if(id.isEmpty()) return "—";
        SessionManager session=SessionManager.getInstance(requireContext());
        if(id.equals(session.getUserId())&&session.getUserName()!=null) return session.getUserName();
        return id;
    }

    private void editPlot() {
        NavController navigation=NavHostFragment.findNavController(this);
        NavBackStackEntry previous=navigation.getPreviousBackStackEntry();
        if(previous==null) return;
        previous.getSavedStateHandle().set("field_edit_result",new Gson().toJson(plot));
        navigation.navigateUp();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(requireContext())
            .setTitle("¿Eliminar este lote?")
            .setMessage("Se ocultará de la lista en la web y en mobile.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(dialog,which)->deletePlot())
            .show();
    }

    private void deletePlot() {
        WorkspaceViewModel workspace=new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class);
        workspace.prepare(SessionManager.getInstance(requireContext()));
        if(workspace.isDemo()) {
            try {
                workspace.records().delete("fields",RecordText.value(plot,"id"));
                finishDelete();
            } catch(IllegalArgumentException error) {
                new MaterialAlertDialogBuilder(requireContext()).setTitle("No se puede eliminar")
                    .setMessage(error.getMessage()).setPositiveButton("Entendido",null).show();
            }
            return;
        }
        SupabaseRecordRepository remote=new SupabaseRecordRepository(requireContext(),SessionManager.getInstance(requireContext()));
        remote.deleteAsync("fields",RecordText.value(plot,"id"),error->{
            if(!isAdded()) return;
            if(error!=null) Toast.makeText(requireContext(),error,Toast.LENGTH_LONG).show();
            else finishDelete();
        });
    }

    private void finishDelete() {
        NavController navigation=NavHostFragment.findNavController(this);
        NavBackStackEntry previous=navigation.getPreviousBackStackEntry();
        if(previous!=null) previous.getSavedStateHandle().set("field_deleted_result",true);
        navigation.navigateUp();
    }
}
