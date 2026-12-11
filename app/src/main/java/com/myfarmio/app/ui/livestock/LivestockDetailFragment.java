package com.myfarmio.app.ui.livestock;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import com.myfarmio.app.ui.common.CollectionViewModel;
import com.myfarmio.app.ui.common.MobileUi;
import com.myfarmio.app.ui.common.RecordText;
import com.myfarmio.app.ui.common.StitchUi;
import com.myfarmio.app.ui.common.WorkspaceViewModel;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Native detail pages for a herd and an individual animal. */
public class LivestockDetailFragment extends Fragment {
    private String kind = "herd";
    private Map<String,Object> record = new LinkedHashMap<>();
    private Map<String,Object> linkedHerd = new LinkedHashMap<>();
    private List<Map<String,Object>> associatedAnimals = new ArrayList<>();
    private boolean animalsLoaded;
    private View page;

    public LivestockDetailFragment() { super(); }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        Bundle args = requireArguments();
        kind = args.getString("record_kind", "herd");
        record = parseObject(args.getString("record_data", ""));
        linkedHerd = parseObject(args.getString("herd_data", ""));
        associatedAnimals = parseList(args.getString("animals_data", "[]"));
        animalsLoaded = args.getBoolean("animals_loaded", false);
    }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        return inflater.inflate("animal".equals(kind) ? R.layout.fragment_livestock_detail_animal : R.layout.fragment_livestock_detail_herd, parent, false);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        page = view;
        if (record.isEmpty()) {
            Toast.makeText(requireContext(), "No se pudo cargar este registro.", Toast.LENGTH_LONG).show();
            NavHostFragment.findNavController(this).navigateUp();
            return;
        }
        boolean animal = "animal".equals(kind);
        MobileUi.text(view, R.id.livestock_detail_title, animal ? "Detalle de animal" : "Detalle de rodeo");
        view.findViewById(R.id.livestock_detail_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        view.findViewById(R.id.livestock_detail_edit).setOnClickListener(v -> editRecord());
        view.findViewById(R.id.livestock_detail_delete).setOnClickListener(v -> confirmDelete());
        if (animal) bindAnimal(view); else bindHerd(view);
    }

    private void bindHerd(View view) {
        String status = RecordText.value(record, "status");
        if (status.isEmpty()) {
            TextView badge=view.findViewById(R.id.detail_herd_status);
            badge.setText("—"); badge.setVisibility(View.VISIBLE);
        } else StitchUi.herdStatus(view,R.id.detail_herd_status,status);
        MobileUi.text(view,R.id.detail_herd_title,RecordText.or(record,"name","Sin nombre"));
        double heads=RecordText.number(record,"_display_quantity");
        if(record.get("_display_quantity")==null) heads=RecordText.number(record,"quantity");
        double average=RecordText.number(record,"_display_average_weight_kg");
        if(record.get("_display_average_weight_kg")==null) average=RecordText.number(record,"average_weight_kg");
        boolean hasHeads=record.get("_display_quantity")!=null||record.get("quantity")!=null;
        boolean hasAverage=record.get("_display_average_weight_kg")!=null||record.get("average_weight_kg")!=null;
        MobileUi.text(view,R.id.detail_herd_heads,hasHeads?RecordText.amount(heads):"—");
        MobileUi.text(view,R.id.detail_herd_weight,hasAverage?RecordText.amount(average)+" kg":"—");
        MobileUi.text(view,R.id.detail_herd_category,RecordText.or(record,"category","—"));
        String location=RecordText.or(record,"_location",RecordText.or(record,"location",herdMetadata("location")));
        MobileUi.text(view,R.id.detail_herd_location,location.isEmpty()?"—":location);
        String notes=RecordText.or(record,"_notes",RecordText.or(record,"observations",herdMetadata("notes")));
        MobileUi.text(view,R.id.detail_herd_notes,notes.isEmpty()?"—":notes);
        if (animalsLoaded) showAssociatedAnimals(view,associatedAnimals);
        else {
            TextView state=view.findViewById(R.id.detail_herd_animal_state);
            state.setText("Cargando animales asociados…"); state.setVisibility(View.VISIBLE);
            loadAssociatedAnimals(view);
        }
    }

    private void showAssociatedAnimals(View view,List<Map<String,Object>> rows) {
        List<Map<String,Object>> linked=new ArrayList<>();
        String herdId=RecordText.value(record,"id");
        for(Map<String,Object> animal:rows) if(herdId.equals(RecordText.value(animal,"herd_id"))) linked.add(animal);
        TextView count=view.findViewById(R.id.detail_herd_animal_count);
        count.setText(linked.size()+ (linked.size()==1?" animal":" animales"));
        TextView state=view.findViewById(R.id.detail_herd_animal_state);
        android.widget.LinearLayout list=view.findViewById(R.id.detail_herd_animal_list);
        list.removeAllViews();
        if(linked.isEmpty()) {
            state.setText(animalsLoaded?"Sin animales registrados en este rodeo.":"No se pudieron cargar los animales asociados.");
            state.setVisibility(View.VISIBLE);
            return;
        }
        state.setVisibility(View.GONE);
        for(Map<String,Object> animal:linked) {
            View card=getLayoutInflater().inflate(R.layout.item_livestock_detail_animal,list,false);
            MobileUi.text(card,R.id.associated_animal_tag,RecordText.or(animal,"tag","—"));
            String category=RecordText.value(animal,"category");
            String weight=RecordText.number(animal,"weight_kg")>0?RecordText.amount(RecordText.number(animal,"weight_kg"))+" kg":"";
            MobileUi.text(card,R.id.associated_animal_description,category.isEmpty()?weight:weight.isEmpty()?category:category+" · "+weight);
            String health=RecordText.value(animal,"health_status");
            StitchUi.animalStatus(card,R.id.associated_animal_status,health);
            card.setOnClickListener(v->openAnimal(animal));
            list.addView(card);
        }
    }

    private void loadAssociatedAnimals(View view) {
        CollectionViewModel model=new ViewModelProvider(this).get(CollectionViewModel.class);
        SessionManager session=SessionManager.getInstance(requireContext());
        model.animalRows.observe(getViewLifecycleOwner(),result->{
            if(result==null||!isAdded())return;
            if(result.loaded||!result.loading||!result.rows.isEmpty()) {
                associatedAnimals=result.rows;
                animalsLoaded=result.loaded||!result.loading;
                if(result.error!=null&&result.rows.isEmpty()) animalsLoaded=false;
                showAssociatedAnimals(view,result.rows);
            }
        });
        model.loadHerdAnimals(session.getUserId(),session.getOrganizationId(),false);
    }

    private void bindAnimal(View view) {
        String status=RecordText.value(record,"health_status");
        if(status.isEmpty()) {
            TextView badge=view.findViewById(R.id.detail_animal_status);
            badge.setText("—"); badge.setVisibility(View.VISIBLE);
        } else StitchUi.animalStatus(view,R.id.detail_animal_status,status);
        MobileUi.text(view,R.id.detail_animal_tag,RecordText.or(record,"tag","Sin caravana"));
        MobileUi.text(view,R.id.detail_animal_category,RecordText.or(record,"category","—"));
        double weight=RecordText.number(record,"weight_kg");
        MobileUi.text(view,R.id.detail_animal_weight,weight>0?RecordText.amount(weight)+" kg":"—");
        String birth=RecordText.value(record,"birth_date");
        MobileUi.text(view,R.id.detail_animal_birth,birth.isEmpty()?"—":RecordText.dateLabel(birth));
        String reproductive=RecordText.value(record,"reproductive_status");
        MobileUi.text(view,R.id.detail_animal_reproductive,reproductive.isEmpty()?"—":RecordText.label(reproductive));
        String observations=RecordText.animalObservations(record);
        MobileUi.text(view,R.id.detail_animal_observations,observations.isEmpty()?"—":observations);
        showLinkedHerd(view);
        if(linkedHerd.isEmpty()&&!RecordText.value(record,"herd_id").isEmpty()) loadLinkedHerd(view);
    }

    private void showLinkedHerd(View view) {
        String name=RecordText.or(linkedHerd,"name",RecordText.or(record,"_herd_name","—"));
        TextView nameView=view.findViewById(R.id.detail_animal_herd_name);
        nameView.setText(name);
        boolean available=!RecordText.value(linkedHerd,"id").isEmpty()&&!name.equals("—");
        View row=view.findViewById(R.id.detail_animal_herd_row);
        row.setEnabled(available);
        row.setOnClickListener(available?v->openHerd(linkedHerd):null);
    }

    private void loadLinkedHerd(View view) {
        TextView nameView=view.findViewById(R.id.detail_animal_herd_name);
        if(RecordText.value(record,"_herd_name").isEmpty()) nameView.setText("Cargando…");
        CollectionViewModel model=new ViewModelProvider(this).get(CollectionViewModel.class);
        SessionManager session=SessionManager.getInstance(requireContext());
        model.state.observe(getViewLifecycleOwner(),result->{
            if(result==null||!isAdded())return;
            String herdId=RecordText.value(record,"herd_id");
            for(Map<String,Object> row:result.rows) if(herdId.equals(RecordText.value(row,"id"))) {
                linkedHerd=row;
                showLinkedHerd(view);
                return;
            }
            if(!result.loading&&result.error!=null) nameView.setText("—");
        });
        model.load("livestock",session.getUserId(),session.getOrganizationId(),false);
    }

    private void openAnimal(Map<String,Object> animal) {
        Bundle args=new Bundle();
        args.putString("record_kind","animal");
        args.putString("record_data",new Gson().toJson(animal));
        args.putString("herd_data",new Gson().toJson(record));
        args.putString("animals_data",new Gson().toJson(associatedAnimals));
        args.putBoolean("animals_loaded",true);
        NavHostFragment.findNavController(this).navigate(R.id.nav_livestock_detail,args);
    }

    private void openHerd(Map<String,Object> herd) {
        Bundle args=new Bundle();
        args.putString("record_kind","herd");
        args.putString("record_data",new Gson().toJson(herd));
        args.putString("animals_data",new Gson().toJson(associatedAnimals));
        args.putBoolean("animals_loaded",animalsLoaded);
        args.putString("herd_data","");
        NavHostFragment.findNavController(this).navigate(R.id.nav_livestock_detail,args);
    }

    private void editRecord() {
        NavController nav=NavHostFragment.findNavController(this);
        NavBackStackEntry collection=nav.getBackStackEntry(R.id.nav_ganado);
        collection.getSavedStateHandle().set("livestock_edit_result",new Gson().toJson(record));
        collection.getSavedStateHandle().set("livestock_edit_kind",kind);
        nav.popBackStack(R.id.nav_ganado,false);
    }

    private void confirmDelete() {
        String type="animal".equals(kind)?"animal":"rodeo";
        new MaterialAlertDialogBuilder(requireContext()).setTitle("¿Eliminar este "+type+"?")
            .setMessage("Se eliminará de Ganado.").setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(d,w)->deleteRecord()).show();
    }

    private void deleteRecord() {
        String module="animal".equals(kind)?"animals":"livestock";
        WorkspaceViewModel workspace=new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class);
        workspace.prepare(SessionManager.getInstance(requireContext()));
        if(workspace.isDemo()) {
            try { workspace.records().delete(module,RecordText.value(record,"id")); finishDelete(); }
            catch(IllegalArgumentException error) {
                new MaterialAlertDialogBuilder(requireContext()).setTitle("No se puede eliminar")
                    .setMessage(error.getMessage()).setPositiveButton("Entendido",null).show();
            }
            return;
        }
        SupabaseRecordRepository remote=new SupabaseRecordRepository(requireContext(),SessionManager.getInstance(requireContext()));
        remote.deleteAsync(module,RecordText.value(record,"id"),error->{
            if(!isAdded())return;
            if(error!=null)Toast.makeText(requireContext(),error,Toast.LENGTH_LONG).show();
            else finishDelete();
        });
    }

    private void finishDelete() {
        NavController nav=NavHostFragment.findNavController(this);
        nav.getBackStackEntry(R.id.nav_ganado).getSavedStateHandle().set("livestock_deleted_result",true);
        nav.popBackStack(R.id.nav_ganado,false);
    }

    private Map<String,Object> parseObject(String json) {
        if(json==null||json.isEmpty())return new LinkedHashMap<>();
        Type type=new TypeToken<Map<String,Object>>(){}.getType();
        Map<String,Object> value=new Gson().fromJson(json,type);
        return value==null?new LinkedHashMap<>():value;
    }

    private List<Map<String,Object>> parseList(String json) {
        if(json==null||json.isEmpty())return new ArrayList<>();
        Type type=new TypeToken<List<Map<String,Object>>>(){}.getType();
        List<Map<String,Object>> value=new Gson().fromJson(json,type);
        return value==null?new ArrayList<>():value;
    }

    private String herdMetadata(String key) {
        String raw=RecordText.value(record,"notes");
        try {
            org.json.JSONObject data=new org.json.JSONObject(raw);
            if("myfarmio.livestock_herd.v1".equals(data.optString("kind"))) return data.optString(key,"");
        } catch(Exception ignored) { }
        return "notes".equals(key)?raw:"";
    }
}
