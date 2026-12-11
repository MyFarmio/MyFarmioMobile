package com.myfarmio.app.ui.common;

import static com.myfarmio.app.ui.common.RecordText.*;

import android.os.Bundle;
import android.os.Parcelable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.myfarmio.app.R;
import com.myfarmio.app.auth.SessionManager;
import com.myfarmio.app.data.SupabaseRecordRepository;
import com.myfarmio.app.data.demo.RecordRepository;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Shared mobile collection UI. Keeps existing services, models and authentication untouched. */
public abstract class OperationalFragment extends Fragment {
    protected abstract String module();
    protected abstract String title();
    protected abstract String searchHint();
    protected abstract int screenLayout();
    private CollectionViewModel model;
    private View root;
    private RecordAdapter adapter;
    private Parcelable pendingListState;
    private String query = "", status = "", priority = "", due = "", related = "", responsible = "";
    private boolean demo;
    private WorkspaceViewModel workspace;
    private boolean animals;
    private List<Map<String, Object>> herdCache = new ArrayList<>();
    private List<Map<String, Object>> animalCache = new ArrayList<>();
    private boolean animalCacheLoaded;
    private List<Map<String, Object>> source = new ArrayList<>(), visible = new ArrayList<>();
    private MobileUi.Sheet sheet;
    private RecordEditor editor;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        return inflater.inflate(screenLayout(), parent, false);
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        super.onViewCreated(view, saved);
        root = view;
        if (saved != null) {
            query = saved.getString("query", ""); status = saved.getString("status", "");
            priority = saved.getString("priority", ""); due = saved.getString("due", "");
            related = saved.getString("related", ""); responsible = saved.getString("responsible", "");
            animals = saved.getBoolean("animals", false);
            pendingListState = saved.getParcelable("listState");
        }
        workspace = new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class);
        workspace.prepare(SessionManager.getInstance(requireContext()));
        demo = workspace.isDemo();
        boolean fieldsScreen = module().equals("fields"), livestockScreen = module().equals("livestock");
        MobileUi.text(view, R.id.collection_title, fieldsScreen ? "Lotes" : livestockScreen ? "Ganado" : title());
        if (fieldsScreen || livestockScreen) {
            view.findViewById(R.id.collection_eyebrow).setVisibility(View.GONE);
            view.findViewById(R.id.collection_description).setVisibility(View.GONE);
            view.findViewById(R.id.collection_showcase).setVisibility(View.GONE);
            view.findViewById(R.id.collection_projection).setVisibility(View.GONE);
            view.findViewById(R.id.collection_feature).setVisibility(View.GONE);
            view.findViewById(R.id.collection_extra).setVisibility(View.GONE);
        }
        if (livestockScreen) view.findViewById(R.id.collection_animals).setVisibility(View.GONE);
        if (livestockScreen) {
            LinearLayout content = view.findViewById(R.id.collection_content);
            View feature = view.findViewById(R.id.collection_feature);
            content.removeView(feature);
            content.addView(feature, content.indexOfChild(view.findViewById(R.id.collection_feedback)));
        }
        if (fieldsScreen) {
            // Keep the original search available with the secondary tools, without
            // inserting a toolbar between Stitch's KPI grid and its plot cards.
            LinearLayout content = view.findViewById(R.id.collection_content);
            View searchBox = view.findViewById(R.id.collection_search_box);
            content.removeView(searchBox);
            content.addView(searchBox, content.indexOfChild(view.findViewById(R.id.collection_toolbar)));
        }
        TextInputEditText search = view.findViewById(R.id.collection_search);
        search.setHint(livestockScreen && animals ? "Buscar caravana o categoría" : searchHint());
        search.setText(query);
        search.setOnEditorActionListener((v, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                MobileUi.hideKeyboard(root);
                return true;
            }
            return false;
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { query = s.toString(); render(); }
            public void afterTextChanged(Editable s) {}
        });
        RecyclerView list = view.findViewById(R.id.collection_list);
        androidx.recyclerview.widget.GridLayoutManager grid = new androidx.recyclerview.widget.GridLayoutManager(requireContext(),
            getResources().getConfiguration().screenWidthDp >= 700 ? 2 : 1);
        grid.setSpanSizeLookup(new androidx.recyclerview.widget.GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) { return position == 0 ? grid.getSpanCount() : 1; }
        });
        list.setLayoutManager(grid);
        // RecyclerView 1.1.0 has no Adapter.StateRestorationPolicy. Restore explicitly
        // after data arrives so an initially empty adapter cannot consume the position.
        list.setSaveEnabled(false);
        list.setItemAnimator(null); // Avoid motion/reordering while typing or filtering.
        adapter = new RecordAdapter();
        list.setAdapter(adapter);
        view.findViewById(R.id.collection_filter).setOnClickListener(v -> filters());
        ((SwipeRefreshLayout) view.findViewById(R.id.collection_swipe)).setOnRefreshListener(this::refresh);
        model = new ViewModelProvider(this).get(CollectionViewModel.class);
        model.state.observe(getViewLifecycleOwner(), state -> render());
        model.animalRows.observe(getViewLifecycleOwner(), state -> render());
        workspace.revision.observe(getViewLifecycleOwner(), revision -> {
            boolean changedMode = demo != workspace.isDemo();
            demo = workspace.isDemo();
            if (changedMode) {
                animals = false;
                if (module().equals("livestock")) search.setHint(searchHint());
                clear();
            }
            root.findViewById(R.id.collection_kind).setVisibility(module().equals("livestock") ? View.VISIBLE : View.GONE);
            if (module().equals("livestock")) root.findViewById(R.id.livestock_record_count).setVisibility(View.VISIBLE);
            render();
            if (!demo) load(false);
        });
        com.google.android.material.button.MaterialButtonToggleGroup kinds = view.findViewById(R.id.collection_kind);
        kinds.setVisibility(livestockScreen ? View.VISIBLE : View.GONE);
        kinds.check(animals ? R.id.kind_animals : R.id.kind_herds);
        kinds.addOnButtonCheckedListener((group, id, checked) -> {
            if (checked) {
                animals = id == R.id.kind_animals;
                if (module().equals("livestock")) search.setHint(animals ? "Buscar caravana o categoría" : searchHint());
                clear();
                if (!demo) load(false);
            }
        });
        if (!demo) load(false);
        if (saved != null && saved.containsKey("editorDraft") && demo) {
            @SuppressWarnings("unchecked") Map<String,Object> draft = (Map<String,Object>) saved.getSerializable("editorDraft");
            if (draft != null) view.post(() -> {
                if (getView() == view) { edit(draft); editor.markRestored(); }
            });
        }
    }
    private void load(boolean force) {
        SessionManager session = SessionManager.getInstance(requireContext());
        model.load(activeModule(), session.getUserId(), session.getOrganizationId(), force);
        if (module().equals("livestock") && !demo)
            model.loadHerdAnimals(session.getUserId(),session.getOrganizationId(),force || animals);
    }
    private void refresh() {
        if (demo) {
            ((SwipeRefreshLayout) root.findViewById(R.id.collection_swipe)).setRefreshing(false);
            render();
        } else load(true);
    }
    private void render() {
        if (root == null || model == null || adapter == null) return;
        CollectionViewModel.State state = model.state.getValue();
        if (state == null) return;
        source = demo ? workspace.records().list(activeModule()) : state.rows;
        source = new ArrayList<>(source);
        source.sort((left,right)->value(right,"created_at").compareTo(value(left,"created_at")));
        if (module().equals("livestock") && !animals) herdCache = source;
        if (module().equals("livestock")) {
            if (demo) { animalCache=workspace.records().list("animals"); animalCacheLoaded=true; }
            else if (animals) { animalCache=source; animalCacheLoaded=state.loaded; }
            else if (model.animalRows.getValue()!=null) {
                animalCache=model.animalRows.getValue().rows; animalCacheLoaded=model.animalRows.getValue().loaded;
            }
        }
        visible = new ArrayList<>();
        for (Map<String, Object> row : source) if (accepts(row)) visible.add(row);
        boolean initial = !demo && state.loading && source.isEmpty();
        boolean noRows = !initial && visible.isEmpty();
        root.findViewById(R.id.collection_feedback).setVisibility(initial || noRows ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.mobile_skeleton).setVisibility(initial ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.mobile_state).setVisibility(noRows ? View.VISIBLE : View.GONE);
        SwipeRefreshLayout swipe = root.findViewById(R.id.collection_swipe);
        swipe.setVisibility(View.VISIBLE);
        root.findViewById(R.id.collection_list).setVisibility(initial || noRows ? View.GONE : View.VISIBLE);
        swipe.setRefreshing(!demo && state.loading && !source.isEmpty());
        TextView notice = root.findViewById(R.id.collection_notice);
        String message = demo ? ""
            : state.error != null && !source.isEmpty() ? state.error + " Se conserva la última consulta." : "";
        notice.setText(message);
        notice.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        int filters = (status.isEmpty() ? 0 : 1) + (priority.isEmpty() ? 0 : 1)
            + (due.isEmpty() ? 0 : 1) + (related.isEmpty() ? 0 : 1) + (responsible.isEmpty() ? 0 : 1);
        MobileUi.text(root, R.id.collection_filter, filters == 0 ? "Todos · Filtrar" : "Filtros activos (" + filters + ")");
        if (module().equals("tasks")) {
            int active = 0, late = 0;
            for (Map<String, Object> row : source) {
                String taskState = value(row, "status");
                if (!Arrays.asList("completed", "done", "cancelled").contains(taskState)) active++;
                if (overdue(row, LocalDate.now())) late++;
            }
            MobileUi.text(root, R.id.tasks_active_summary, active + " activas · " + late + " vencidas");
            MobileUi.text(root, R.id.tasks_record_count, visible.size() + " de " + source.size() + " registros");
        } else if (module().equals("livestock")) {
            MobileUi.text(root, R.id.livestock_record_count, visible.size() + " de " + source.size()
                + (animals ? " animales" : " rodeos"));
        } else if (module().equals("fields")) {
            MobileUi.text(root,R.id.fields_record_count,visible.size()+" de "+source.size()+" lotes");
        }
        bindStitchShowcase(initial || (!demo && state.error != null && source.isEmpty()));
        if (noRows) {
            if (!demo && state.error != null && source.isEmpty()) {
                MobileUi.state(root, "No pudimos cargar " + title().toLowerCase(), state.error, "Reintentar", () -> load(true));
            } else if (!source.isEmpty() || !query.isEmpty() || filters > 0) {
                String emptyTitle = module().equals("livestock") ? (animals ? "Sin animales coincidentes" : "Sin rodeos coincidentes") : "Sin coincidencias";
                MobileUi.state(root, emptyTitle, "Probá otra búsqueda o quitá los filtros para ver todos los registros.", "Limpiar filtros", this::clear);
            } else {
                MobileUi.state(root, "Todavía no hay registros", "Creá el primero desde el botón +.", null, null);
            }
        }
        adapter.notifyDataSetChanged();
        if (pendingListState != null && !visible.isEmpty()) {
            RecyclerView list = root.findViewById(R.id.collection_list);
            RecyclerView.LayoutManager layout = list.getLayoutManager();
            if (layout != null) {
                layout.onRestoreInstanceState(pendingListState);
                pendingListState = null;
            }
        }
    }
    private void bindStitchShowcase(boolean unavailable) {
        if (module().equals("tasks")) return;
        boolean fields = module().equals("fields");
        if (fields) {
            double area=0, moisture=0; int count=0;
            for(Map<String,Object> row:source) {
                area+=number(row,"area_hectares");
                if(row.containsKey("soil_moisture_percent")) { moisture+=number(row,"soil_moisture_percent"); count++; }
            }
            MobileUi.text(root,R.id.collection_metric_1,unavailable?"—":amount(area)+" ha");
            Map<String,Object> campaign=StitchUi.demo(workspace,"campaign");
            MobileUi.text(root,R.id.collection_metric_2,demo?amount(number(campaign,"projected_tons"))+" t":"—");
            MobileUi.text(root,R.id.collection_metric_3,demo?amount(number(campaign,"visible_jobs")):"—");
            MobileUi.text(root,R.id.collection_metric_4,unavailable||count==0?"—":amount(moisture/count)+"%");
            Map<String,Object> first=source.isEmpty()?java.util.Collections.emptyMap():source.get(0);
            MobileUi.text(root,R.id.collection_feature_eyebrow,"PRÓXIMA VENTANA");
            MobileUi.text(root,R.id.collection_feature_title,source.isEmpty()?"Campos en seguimiento":or(first,"name","Lote")+" listo para decidir");
            MobileUi.text(root,R.id.collection_feature_detail,or(first,"next_action","Sin próxima acción registrada"));
            MobileUi.text(root,R.id.feature_value_1,first.containsKey("progress")?amount(number(first,"progress"))+"%":"—");
            MobileUi.text(root,R.id.feature_label_1,"AVANCE");
            MobileUi.text(root,R.id.feature_value_2,or(first,"estimated_yield","—"));
            MobileUi.text(root,R.id.feature_label_2,"RINDE");
            MobileUi.text(root,R.id.collection_extra_title,"Aplicaciones recientes");
            MobileUi.text(root,R.id.collection_extra_detail,demo?"Sin aplicaciones pendientes":"Sin aplicaciones disponibles");
            MobileUi.text(root,R.id.collection_extra_more,demo?"En estimación agronómica":"Sin proyección disponible");
        } else {
            List<Map<String,Object>> herds=demo?workspace.records().list("livestock"):source;
            List<Map<String,Object>> tracked=new ArrayList<>();
            List<Map<String,Object>> animalRows = animals ? source : (demo ? workspace.records().list("animals") : java.util.Collections.emptyList());
            for(Map<String,Object> animal:animalRows)
                if(attention(value(animal,"health_status"))||value(animal,"health_status").equals("treatment")) tracked.add(animal);
            Map<String,Object> first=herds.isEmpty()?java.util.Collections.emptyMap():herds.get(0);
            MobileUi.text(root,R.id.collection_feature_eyebrow,"PRÓXIMO CONTROL SANITARIO");
            MobileUi.text(root,R.id.collection_feature_title,or(first,"name","Seguimiento ganadero"));
            MobileUi.text(root,R.id.collection_feature_detail,"Resumen de rodeos y sanidad.");
            MobileUi.text(root,R.id.feature_value_1,first.get("quantity")!=null?amount(number(first,"quantity")):"—");
            MobileUi.text(root,R.id.feature_label_1,"ANIMALES");
            MobileUi.text(root,R.id.feature_value_2,first.get("average_weight_kg")!=null?amount(number(first,"average_weight_kg"))+" kg":"—");
            MobileUi.text(root,R.id.feature_label_2,"PESO PROMEDIO");
            LinearLayout cards=root.findViewById(R.id.collection_animals); cards.removeAllViews();
            if(!animals) {
                View heading=getLayoutInflater().inflate(R.layout.item_stitch_collection_header,cards,false);
                MobileUi.text(heading,R.id.summary_value,"Animal a seguir");
                MobileUi.text(heading,R.id.summary_count,tracked.size()+" destacados");
                cards.addView(heading);
                for(Map<String,Object> animal:tracked) {
                    View card=getLayoutInflater().inflate(R.layout.item_stitch_animal,cards,false);
                    StitchUi.animal(card,animal);
                    card.setOnClickListener(v -> {
                        MobileUi.Sheet current=openSheet(or(animal,"tag","Animal"));
                        if (demo) DemoRecordDetails.bind(current,"animals",animal,workspace.records(),() -> {
                            animals=true; ((com.google.android.material.button.MaterialButtonToggleGroup)root.findViewById(R.id.collection_kind)).check(R.id.kind_animals);
                            edit(animal);
                        },this::render);
                        else {
                            current.row("Categoría", value(animal,"category"));
                            current.row("Peso", amount(number(animal,"weight_kg"))+" kg");
                            current.row("Estado sanitario", label(value(animal,"health_status")));
                            current.primary("Editar", () -> { current.dismiss(); edit(animal); });
                        }
                        current.show();
                    });
                    cards.addView(card);
                }
            }
            MobileUi.text(root,R.id.collection_extra_title,"Pastoreo y Cargas");
            MobileUi.text(root,R.id.collection_extra_detail,or(StitchUi.demo(workspace,"pasture"),"detail","Sin información de pastoreo disponible."));
        }
        // TODO: Conectar aplicaciones, proyecciones y pastoreo conservando estos estados vacíos.
    }
    private boolean accepts(Map<String, Object> row) {
        if (!status.isEmpty() && !status.equals(value(row, animals ? "health_status" : "status"))) return false;
        if (!priority.isEmpty() && !priority.equals(value(row, "priority"))) return false;
        if (!related.isEmpty() && !related.equals(value(row, relationKey()))) return false;
        if (!responsible.isEmpty() && !responsible.equals(value(row, demo ? "_responsible" : "responsible_user_id"))) return false;
        if ("Hoy".equals(due) && !LocalDate.now().equals(date(value(row, "due_date")))) return false;
        if ("Vencidas".equals(due) && !overdue(row, LocalDate.now())) return false;
        boolean textMatch=matches(row, query, "title", "name", "description", "category", "current_crop",
            "crop_stage", "zone", "next_action", "related_entity_name", "_responsible", "_location", "tag", "_herd_name")
            || (!query.isEmpty() && normalize(label(value(row, "status"))).contains(normalize(query)));
        return textMatch || (module().equals("livestock") && !animals && !query.isEmpty()
            && normalize(herdNote(row,"location")).contains(normalize(query)));
    }
    private String relationKey() { return module().equals("tasks") ? "related_entity_name" : module().equals("fields") ? "current_crop" : "category"; }
    private void clear() {
        pendingListState = null;
        query = ""; status = ""; priority = ""; due = ""; related = ""; responsible = "";
        ((TextInputEditText) root.findViewById(R.id.collection_search)).setText("");
        render();
    }
    private MobileUi.Sheet openSheet(String heading) {
        MobileUi.hideKeyboard(root);
        if (sheet != null) sheet.dismiss();
        editor = null;
        sheet = new MobileUi.Sheet(requireContext(), heading);
        return sheet;
    }
    private List<String> values(String key) {
        LinkedHashSet<String> options = new LinkedHashSet<>();
        options.add("");
        for (Map<String, Object> row : source) if (!value(row, key).isEmpty()) options.add(value(row, key));
        return new ArrayList<>(options);
    }
    private Spinner selector(MobileUi.Sheet sheet, String title, List<String> values, String selected, boolean translate) {
        TextView labelView = new TextView(requireContext());
        labelView.setTextAppearance(R.style.MobileLabel); labelView.setText(title);
        labelView.setPadding(0, MobileUi.dp(requireContext(), 16), 0, MobileUi.dp(requireContext(), 4));
        sheet.body.addView(labelView);
        Spinner spinner = new Spinner(requireContext());
        spinner.setMinimumHeight(MobileUi.dp(requireContext(), 48));
        spinner.setContentDescription(title);
        List<String> labels = new ArrayList<>();
        for (String option : values) labels.add(option.isEmpty() ? "Todos" : translate
            ? (module().equals("fields")&&"Estado".equals(title)?fieldStatusLabel(option):label(option)) : option);
        ArrayAdapter<String> array = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, labels);
        array.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(array);
        spinner.setSelection(Math.max(0, values.indexOf(selected)));
        sheet.body.addView(spinner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return spinner;
    }
    private void filters() {
        MobileUi.Sheet current = openSheet("Filtrar " + title().toLowerCase());
        List<String> statuses = values(animals ? "health_status" : "status"), relatedValues = values(relationKey());
        Spinner stateSelector = selector(current, "Estado", statuses, status, true);
        Spinner relatedSelector = selector(current, module().equals("tasks") ? "Referencia / campo" : module().equals("fields") ? "Cultivo" : "Categoría", relatedValues, related, false);
        List<String> priorities = values("priority");
        List<String> dates = Arrays.asList("", "Hoy", "Vencidas");
        Spinner prioritySelector = module().equals("tasks") ? selector(current, "Prioridad", priorities, priority, true) : null;
        Spinner dateSelector = module().equals("tasks") ? selector(current, "Vencimiento", dates, due, false) : null;
        String myId = SessionManager.getInstance(requireContext()).getUserId();
        List<String> people = new ArrayList<>(Arrays.asList(""));
        if (demo) people = values("_responsible");
        else if (myId != null && source.stream().anyMatch(row -> myId.equals(value(row, "responsible_user_id")))) people.add("Asignadas a mí");
        final List<String> personOptions = people;
        Spinner personSelector = module().equals("tasks") && people.size() > 1
            ? selector(current, "Responsable", people, demo ? responsible : responsible.isEmpty() ? "" : "Asignadas a mí", false) : null;
        current.button("Limpiar búsqueda y filtros", () -> { clear(); current.dismiss(); });
        current.primary("Mostrar resultados", () -> {
            status = statuses.get(stateSelector.getSelectedItemPosition());
            related = relatedValues.get(relatedSelector.getSelectedItemPosition());
            priority = prioritySelector == null ? "" : priorities.get(prioritySelector.getSelectedItemPosition());
            due = dateSelector == null ? "" : dates.get(dateSelector.getSelectedItemPosition());
            responsible = personSelector == null ? "" : demo ? personOptions.get(personSelector.getSelectedItemPosition())
                : personSelector.getSelectedItemPosition() == 1 ? myId : "";
            render(); current.dismiss();
        });
        current.show();
    }
    public void editExistingRecord(Map<String,Object> row) {
        if (root != null && row != null) edit(new java.util.LinkedHashMap<>(row));
    }
    public void reloadCollection() {
        if (root == null) return;
        if (demo) render(); else load(true);
    }
    private String activeModule() { return module().equals("livestock") && animals ? "animals" : module(); }
    private void edit(Map<String,Object> row) {
        MobileUi.Sheet current = openSheet((row.isEmpty() ? "Crear" : "Editar") + (activeModule().equals("tasks") ? " tarea" : activeModule().equals("fields") ? " lote" : animals ? " animal" : " rodeo"));
        RecordRepository repository;
        if (demo) repository = workspace.records();
        else {
            SupabaseRecordRepository remote = new SupabaseRecordRepository(requireContext(), SessionManager.getInstance(requireContext()));
            remote.seed("livestock", herdCache);
            remote.seed("fields", module().equals("fields") ? source : java.util.Collections.emptyList());
            repository = remote;
        }
        Map<String,Object> editorRow=new java.util.LinkedHashMap<>(row);
        if (!demo && activeModule().equals("livestock")) {
            try {
                JSONObject metadata=new JSONObject(value(row,"notes"));
                if ("myfarmio.livestock_herd.v1".equals(metadata.optString("kind"))) {
                    editorRow.put("notes",metadata.optString("notes",""));
                    editorRow.put("location",metadata.optString("location",""));
                }
            } catch (Exception ignored) { }
        }
        editor = new RecordEditor(current, activeModule(), editorRow, repository, () -> {
            clear();
            android.widget.Toast.makeText(requireContext(), demo ? "Guardado en la demostración" : "Guardado", android.widget.Toast.LENGTH_SHORT).show();
            if (!demo) load(true);
        });
        current.dialog.setOnDismissListener(dialog -> editor = null);
        current.show();
    }
    /** Called by the shared Stitch speed dial after navigating to a collection. */
    public void quickCreate(boolean createAnimal) {
        if (root == null || workspace == null) return;
        if (module().equals("livestock")) {
            animals = createAnimal;
            com.google.android.material.button.MaterialButtonToggleGroup kinds = root.findViewById(R.id.collection_kind);
            if (kinds != null) kinds.check(createAnimal ? R.id.kind_animals : R.id.kind_herds);
            render();
            if (!demo) load(false);
        }
        edit(new java.util.LinkedHashMap<>());
    }
    private String responsible(Map<String, Object> row) {
        if (!value(row, "_responsible").isEmpty()) return value(row, "_responsible");
        String id = value(row, "responsible_user_id");
        if (id.isEmpty()) return "Sin responsable";
        for(String key:Arrays.asList("responsible_name","responsible_user_name","assignee_name"))
            if(!value(row,key).isEmpty()) return value(row,key);
        Object relation=row.get("responsible");
        if(relation instanceof Map) {
            @SuppressWarnings("unchecked") Map<String,Object> profile=(Map<String,Object>)relation;
            for(String key:Arrays.asList("full_name","name","email")) if(!value(profile,key).isEmpty()) return value(profile,key);
        }
        SessionManager session = SessionManager.getInstance(requireContext());
        return id.equals(session.getUserId()) ? (session.getUserName() == null ? "Asignada a mí" : session.getUserName())
            : id;
    }
    private String herdNote(Map<String, Object> row, String key) {
        if (key.equals("location") && !value(row, "_location").isEmpty()) return value(row, "_location");
        String raw = value(row, "notes");
        try {
            JSONObject json = new JSONObject(raw);
            if ("myfarmio.livestock_herd.v1".equals(json.optString("kind"))) return json.optString(key, "");
        } catch (Exception ignored) { }
        return key.equals("notes") ? raw : "";
    }
    private double herdQuantity(Map<String,Object> herd) {
        if (herd.get("quantity") != null) return number(herd,"quantity");
        String id=value(herd,"id");
        if(id.isEmpty() || !animalCacheLoaded) return 0;
        int count=0;
        for(Map<String,Object> animal:animalCache) if(id.equals(value(animal,"herd_id"))) count++;
        return count;
    }
    private double herdAverageWeight(Map<String,Object> herd) {
        if (herd.get("average_weight_kg") != null) return number(herd,"average_weight_kg");
        String id=value(herd,"id"); double total=0; int weighed=0;
        for(Map<String,Object> animal:animalCache) if(id.equals(value(animal,"herd_id"))&&animal.get("weight_kg")!=null) {
            total+=number(animal,"weight_kg"); weighed++;
        }
        return weighed==0?0:Math.round(total/weighed);
    }
    private boolean herdHasQuantity(Map<String,Object> herd) {
        return herd.get("quantity") != null || animalCacheLoaded;
    }
    private boolean herdHasWeight(Map<String,Object> herd) {
        if(herd.get("average_weight_kg") != null) return true;
        if(!animalCacheLoaded) return false;
        for(Map<String,Object> animal:animalCache) if(value(herd,"id").equals(value(animal,"herd_id"))&&animal.get("weight_kg")!=null) return true;
        return false;
    }
    private String animalHerdName(Map<String,Object> animal) {
        if(!value(animal,"_herd_name").isEmpty()) return value(animal,"_herd_name");
        String id=value(animal,"herd_id");
        for(Map<String,Object> herd:herdCache) if(id.equals(value(herd,"id"))) return value(herd,"name");
        return "";
    }
    private void detail(Map<String, Object> row) {
        if (module().equals("tasks")) {
            Bundle arguments = new Bundle();
            arguments.putString("task_data", new JSONObject(row).toString());
            androidx.navigation.fragment.NavHostFragment.findNavController(this).navigate(R.id.nav_task_detail, arguments);
            return;
        }
        if (module().equals("fields")) {
            Bundle arguments=new Bundle();
            arguments.putString("plot_data",new JSONObject(row).toString());
            androidx.navigation.fragment.NavHostFragment.findNavController(this).navigate(R.id.nav_field_detail,arguments);
            return;
        }
        if (module().equals("livestock")) {
            Bundle arguments = new Bundle();
            String kind = animals ? "animal" : "herd";
            arguments.putString("record_kind", kind);
            Map<String,Object> detailRow=new java.util.LinkedHashMap<>(row);
            if (animals) {
                String herdId=value(row,"herd_id");
                Map<String,Object> herd=herdCache.stream().filter(item -> herdId.equals(value(item,"id"))).findFirst().orElse(null);
                arguments.putString("herd_data", herd==null ? "" : new JSONObject(herd).toString());
                List<Map<String,Object>> herdAnimals=new ArrayList<>();
                for(Map<String,Object> animal:animalCache) if(herdId.equals(value(animal,"herd_id"))) herdAnimals.add(animal);
                arguments.putString("animals_data", new org.json.JSONArray(herdAnimals).toString());
                arguments.putBoolean("animals_loaded", animalCacheLoaded);
            } else {
                List<Map<String,Object>> linked=new ArrayList<>();
                for(Map<String,Object> animal:animalCache)
                    if(value(row,"id").equals(value(animal,"herd_id"))) linked.add(animal);
                double heads=herdQuantity(row), average=herdAverageWeight(row);
                detailRow.put("_display_quantity",herdHasQuantity(row)?heads:null);
                detailRow.put("_display_average_weight_kg",herdHasWeight(row)?average:null);
                detailRow.put("_location",herdNote(row,"location"));
                detailRow.put("_notes",herdNote(row,"notes"));
                arguments.putString("animals_data", new org.json.JSONArray(linked).toString());
                arguments.putBoolean("animals_loaded", animalCacheLoaded);
                arguments.putString("herd_data", "");
            }
            arguments.putString("record_data", new JSONObject(detailRow).toString());
            androidx.navigation.fragment.NavHostFragment.findNavController(this).navigate(R.id.nav_livestock_detail, arguments);
            return;
        }
        if (demo) {
            MobileUi.Sheet current = openSheet(or(row, "title", or(row, "name", value(row,"tag"))));
            DemoRecordDetails.bind(current, activeModule(), row, workspace.records(), () -> {
                // Re-read to include checklist or comments changed while this detail was open.
                Map<String,Object> latest = workspace.records().list(activeModule()).stream()
                    .filter(item -> value(item,"id").equals(value(row,"id"))).findFirst().orElse(row);
                edit(latest);
            }, this::render);
            current.show(); return;
        }
        MobileUi.Sheet current = openSheet(or(row, module().equals("tasks") ? "title" : "name", "Detalle"));
        String detailModule=activeModule();
        String detailStatus=animals?value(row,"health_status"):value(row,"status");
        current.detailHeader(MobileUi.detailIcon(detailModule),or(row,module().equals("tasks")?"title":"name",value(row,"tag")),module().equals("fields")?fieldStatusLabel(detailStatus):label(detailStatus),MobileUi.detailStatusColor(detailStatus));
        if(module().equals("tasks")) current.metricRow(R.drawable.st_schedule,R.string.detail_expiry,dateLabel(value(row,"due_date")),R.drawable.st_task_alt,R.string.detail_progress,row.get("progress")==null?"":amount(number(row,"progress"))+"%");
        else if(module().equals("fields")) current.metricRow(R.drawable.st_grass,R.string.detail_crop,value(row,"current_crop"),R.drawable.st_map,R.string.detail_area,row.get("area_hectares")==null?"":amount(number(row,"area_hectares"))+" ha");
        else if(animals) current.metricRow(R.drawable.st_speed,R.string.detail_weight,row.get("weight_kg")==null?"":amount(number(row,"weight_kg"))+" kg",R.drawable.st_calendar_month,R.string.detail_birth,dateLabel(value(row,"birth_date")));
        else current.metricRow(R.drawable.st_pets,R.string.detail_animals,row.get("quantity")==null?"":amount(number(row,"quantity")),R.drawable.st_speed,R.string.detail_average_weight,row.get("average_weight_kg")==null?"":amount(number(row,"average_weight_kg"))+" kg");
        if (module().equals("tasks")) {
            current.row("Prioridad", value(row, "priority").isEmpty() ? "" : label(value(row, "priority")));
            current.row("Descripción", value(row, "description"));
            current.row("Lote / entidad", or(row, "related_entity_name", ""));
            current.row("Responsable", responsible(row));
            current.row("Fecha de inicio", dateLabel(value(row, "start_date")));
            current.row("Observaciones", value(row, "observations"));
            // TODO: Conectar checklist, comentarios y resolución de responsables sin alterar contratos.
            if (demo) {
                List<String> states = Arrays.asList("pending", "planned", "in_progress", "completed", "cancelled");
                Spinner selection = selector(current, "Cambiar estado del ejemplo", states, value(row, "status"), true);
                current.primary("Guardar en el ejemplo", () -> { row.put("status", states.get(selection.getSelectedItemPosition())); render(); current.dismiss(); });
            }
        } else if (module().equals("fields")) {
            current.heading("Resumen productivo");
            current.row("Zona", value(row, "zone"));
            current.row("Etapa", value(row, "crop_stage"));
            current.row("Humedad", row.get("soil_moisture_percent") == null ? "" : amount(number(row, "soil_moisture_percent")) + "%");
            current.row("Rinde estimado", value(row, "estimated_yield"));
            current.row("Responsable", responsible(row));
            current.row("Rotación", value(row, "rotation"));
            current.heading("Próxima acción");
            current.row("Seguimiento del lote", value(row, "next_action"));
            current.row("Notas", value(row, "notes"));
            // TODO: Conectar lecturas y formularios de labores, aplicaciones y cosecha cuando exista su servicio Android.
        } else if (animals) {
            current.heading("Animal");
            current.row("Rodeo", animalHerdName(row));
            current.row("Categoría", value(row, "category"));
            current.row("Estado reproductivo", label(value(row, "reproductive_status")));
            current.row("Observaciones", value(row, "notes"));
        } else {
            current.heading("Resumen del rodeo");
            current.row("Categoría", value(row, "category"));
            List<String> linked=new ArrayList<>();
            for(Map<String,Object> animal:animalCache) if(value(row,"id").equals(value(animal,"herd_id")))
                linked.add(or(animal,"tag","Animal")+" · "+label(value(animal,"health_status")));
            current.row("Animales del rodeo",linked.isEmpty()?"Sin animales asociados":android.text.TextUtils.join("\n",linked));
            current.row("Observaciones", herdNote(row, "notes"));
            // TODO: Conectar animales, sanidad, reproducción, pastoreo y actividades a sus servicios reales.
        }
        if (!demo) {
            current.primary("Editar", () -> { current.dismiss(); edit(row); });
            current.danger("Eliminar", () -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("¿Eliminar registro?").setMessage("Se ocultará de la lista en la web y en mobile.")
                .setNegativeButton("Cancelar", null).setPositiveButton("Eliminar", (dialog, which) -> {
                    SupabaseRecordRepository remote = new SupabaseRecordRepository(requireContext(), SessionManager.getInstance(requireContext()));
                    remote.deleteAsync(activeModule(), value(row, "id"), error -> {
                        if (error != null) android.widget.Toast.makeText(requireContext(), error, android.widget.Toast.LENGTH_LONG).show();
                        else { current.dismiss(); load(true); }
                    });
                }).show());
        }
        current.show();
    }
    private String join(String first, String second) {
        return first.isEmpty() ? second : second.isEmpty() ? first : first + " · " + second;
    }
    private String summary() {
        if (module().equals("tasks")) return source.size() + " tareas";
        if (module().equals("fields")) {
            double area = 0; for (Map<String, Object> row : source) area += number(row, "area_hectares");
            return amount(area) + " ha registradas";
        }
        return source.size() + (animals ? " animales" : " rodeos");
    }
    private String summaryContext() {
        if (module().equals("tasks")) {
            int active = 0, late = 0;
            for (Map<String, Object> row : source) {
                String state = value(row, "status");
                if (!Arrays.asList("completed", "done", "cancelled").contains(state)) active++;
                if (overdue(row, LocalDate.now())) late++;
            }
            return active + " activas · " + late + " vencidas";
        }
        int alerts = 0; double animals = 0;
        for (Map<String, Object> row : source) {
            if (attention(value(row, "status"))) alerts++;
            animals += number(row, "quantity");
        }
        return module().equals("fields") ? source.size() + " lotes · " + alerts + " en seguimiento"
            : this.animals ? "Caravanas y seguimiento individual" : amount(animals) + " animales declarados · " + alerts + " rodeos en seguimiento";
    }
    private final class RecordAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override public int getItemCount() { return module().equals("tasks") ? visible.size() : visible.isEmpty() ? 0 : visible.size() + 1; }
        @Override public int getItemViewType(int position) { return module().equals("tasks") ? 5 : position == 0 ? 0 : module().equals("fields") ? 2 : module().equals("livestock") ? (animals ? 4 : 3) : 1; }
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            int layout = type == 0 ? R.layout.item_stitch_collection_header
                : type == 2 ? R.layout.item_stitch_plot : type == 3 ? R.layout.item_livestock_herd : type == 4 ? R.layout.item_livestock_animal
                : type == 5 ? R.layout.item_task_card : R.layout.item_mobile_record;
            View view = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
            return new RecyclerView.ViewHolder(view) {};
        }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            View card = holder.itemView;
            if (module().equals("tasks")) {
                Map<String, Object> row = visible.get(position);
                bindTaskCard(card, row);
                card.setOnClickListener(v -> detail(row));
                return;
            }
            if (position == 0) {
                if (!module().equals("tasks")) {
                    card.setVisibility(module().equals("fields") ? View.GONE : View.VISIBLE);
                    card.getLayoutParams().height=module().equals("fields")?0:ViewGroup.LayoutParams.WRAP_CONTENT;
                    MobileUi.text(card,R.id.summary_value,animals?"Animales registrados":"Rodeos y potreros");
                    int activeHerds=0;
                    for(Map<String,Object> herd:source) {
                        String herdState=value(herd,"status");
                        if(!Arrays.asList("inactive","deceased","sold","cancelled","archived").contains(herdState)) activeHerds++;
                    }
                    MobileUi.text(card,R.id.summary_count,animals?visible.size()+" fichas":activeHerds+" activos");
                    return;
                }
                MobileUi.text(card, R.id.summary_value, summary());
                MobileUi.text(card, R.id.summary_context, summaryContext());
                MobileUi.text(card, R.id.summary_count, visible.size() + " de " + source.size() + " registros");
                return;
            }
            Map<String, Object> row = visible.get(position - 1);
            if (module().equals("fields")) { StitchUi.plot(card,row); card.setOnClickListener(v -> detail(row)); return; }
            if (module().equals("livestock")) {
                if (animals) StitchUi.animal(card,row);
                else {
                    MobileUi.text(card,R.id.record_title,or(row,"name","Sin nombre"));
                    StitchUi.herdStatus(card,R.id.record_status,value(row,"status"));
                    double heads=herdQuantity(row);
                    MobileUi.text(card,R.id.record_quantity,herdHasQuantity(row)?amount(heads):"—");
                    double average=herdAverageWeight(row);
                    MobileUi.text(card,R.id.record_weight,herdHasWeight(row)?amount(average)+" kg":"—");
                    String location=herdNote(row,"location");
                    MobileUi.text(card,R.id.record_location,location);
                    card.findViewById(R.id.herd_location_divider).setVisibility(location.isEmpty()?View.GONE:View.VISIBLE);
                    card.findViewById(R.id.herd_location_row).setVisibility(location.isEmpty()?View.GONE:View.VISIBLE);
                }
                card.setOnClickListener(v -> detail(row)); return;
            }
            String state = value(row, animals ? "health_status" : "status");
            TextView badge = card.findViewById(R.id.record_status);
            badge.setText(label(state));
            int color = MobileUi.detailStatusColor(state);
            badge.setTextColor(requireContext().getColor(color));
            badge.setBackgroundResource(color==R.color.error?R.drawable.stitch_badge_error
                : color==R.color.status_in_progress||color==R.color.secondary?R.drawable.stitch_badge_caution
                : color==R.color.status_completed?R.drawable.stitch_badge_success:R.drawable.stitch_badge_neutral);
            MobileUi.text(card, R.id.record_title, or(row, module().equals("tasks") ? "title" : animals ? "tag" : "name", "Sin nombre"));
            String signal = "", subtitle = "", meta = "";
            ProgressBar progress = card.findViewById(R.id.record_progress);
            progress.setVisibility(View.GONE);
            card.findViewById(R.id.record_metrics).setVisibility(module().equals("tasks") ? View.GONE : View.VISIBLE);
            if (module().equals("tasks")) {
                signal = value(row, "priority").isEmpty() ? "" : "Prioridad " + label(value(row, "priority")).toLowerCase();
                subtitle = "";
                meta = (overdue(row, LocalDate.now()) ? "Vencida · " : "Vence · ")
                    + (value(row, "due_date").isEmpty() ? "Sin fecha" : dateLabel(value(row, "due_date")));
                if (row.get("progress") != null) {
                    int amount = (int) Math.max(0, Math.min(100, number(row, "progress")));
                    progress.setVisibility(View.VISIBLE); progress.setProgress(amount);
                    progress.setContentDescription("Avance registrado: " + amount + "%");
                }
            } else if (module().equals("fields")) {
                signal = row.get("area_hectares") == null ? "" : amount(number(row, "area_hectares")) + " ha";
                subtitle = join(or(row, "current_crop", "Sin cultivo"), value(row, "crop_stage"));
                meta = or(row, "next_action", "Sin próxima acción registrada");
                MobileUi.text(card, R.id.record_metric_one, "ETAPA\n" + or(row, "crop_stage", "—"));
                MobileUi.text(card, R.id.record_metric_two, "HUMEDAD\n" + (row.get("soil_moisture_percent") == null ? "—" : amount(number(row, "soil_moisture_percent")) + "%"));
                MobileUi.text(card, R.id.record_metric_three, "RINDE\n" + or(row, "estimated_yield", "—"));
            } else {
                signal = animals ? (row.containsKey("weight_kg") ? amount(number(row,"weight_kg")) + " kg" : "") : row.get("quantity") == null ? "" : amount(number(row, "quantity")) + " animales";
                subtitle = join(value(row, "category"), herdNote(row, "location"));
                meta = animals ? value(row,"_herd_name") + " · " + label(value(row,"reproductive_status")) : row.get("average_weight_kg") == null
                    ? "Peso promedio sin registrar" : "Peso promedio · " + amount(number(row, "average_weight_kg")) + " kg";
                MobileUi.text(card, R.id.record_metric_one, animals ? "CATEGORÍA\n" + or(row, "category", "—") : "CABEZAS\n" + (row.get("quantity") == null ? "—" : amount(number(row, "quantity"))));
                MobileUi.text(card, R.id.record_metric_two, "PESO MEDIO\n" + (row.get("average_weight_kg") == null ? "—" : amount(number(row, "average_weight_kg")) + " kg"));
                MobileUi.text(card, R.id.record_metric_three, "UBICACIÓN\n" + (herdNote(row, "location").isEmpty() ? "—" : herdNote(row, "location")));
            }
            MobileUi.text(card, R.id.record_signal, signal);
            MobileUi.text(card, R.id.record_subtitle, subtitle);
            card.findViewById(R.id.record_subtitle).setVisibility(subtitle.isEmpty() ? View.GONE : View.VISIBLE);
            MobileUi.text(card, R.id.record_meta, meta);
            card.setOnClickListener(v -> detail(row));
        }
        private void bindTaskCard(View card, Map<String, Object> row) {
            String taskState = value(row, "status");
            TextView state = card.findViewById(R.id.task_card_status);
            TaskStatusStyle.bind(state,taskState);

            String priority = value(row, "priority");
            TextView priorityView = card.findViewById(R.id.task_card_priority);
            priorityView.setText(priority.isEmpty() ? "" : "Prioridad " + label(priority).toLowerCase(new java.util.Locale("es", "AR")));
            int priorityColor = requireContext().getColor("urgent".equals(priority) || "high".equals(priority)
                ? R.color.error : R.color.on_surface_variant);
            priorityView.setTextColor(priorityColor);
            ImageView priorityIcon = card.findViewById(R.id.task_card_priority_icon);
            priorityIcon.setVisibility(priority.isEmpty() ? View.GONE : View.VISIBLE);
            priorityIcon.setImageTintList(android.content.res.ColorStateList.valueOf(priorityColor));
            MobileUi.text(card, R.id.task_card_title, or(row, "title", "Sin título"));

            boolean late = overdue(row, LocalDate.now());
            String dueDate = value(row, "due_date").isEmpty() ? "Sin fecha" : dateLabel(value(row, "due_date"));
            TextView due = card.findViewById(R.id.task_card_due);
            due.setText((late ? "Vencida · " : "Vence · ") + dueDate);
            due.setTextColor(requireContext().getColor(late ? R.color.error : R.color.on_surface_variant));
            setTaskLeadingIcon(due, late ? R.drawable.st_warning : R.drawable.st_calendar_month, due.getCurrentTextColor(), 16);

            TextView progressValue = card.findViewById(R.id.task_card_progress_value);
            ProgressBar progress = card.findViewById(R.id.task_card_progress);
            boolean hasProgress = row.get("progress") != null;
            if (hasProgress) {
                int amount = (int) Math.max(0, Math.min(100, number(row, "progress")));
                progress.setProgress(amount);
                progress.setContentDescription("Avance registrado: " + amount + "%");
                progressValue.setText(amount + " %");
                progress.setVisibility(View.VISIBLE);
                progressValue.setVisibility(View.VISIBLE);
            } else {
                progress.setVisibility(View.GONE);
                progressValue.setVisibility(View.GONE);
            }
        }
        private void setTaskLeadingIcon(TextView target, int resource, int tint, int sizeDp) {
            android.graphics.drawable.Drawable icon = androidx.core.content.ContextCompat.getDrawable(requireContext(), resource);
            if (icon == null) return;
            icon = icon.mutate();
            icon.setTint(tint);
            int size = Math.round(sizeDp * getResources().getDisplayMetrics().density);
            icon.setBounds(0, 0, size, size);
            target.setCompoundDrawablesRelative(icon, null, null, null);
            target.setCompoundDrawablePadding(Math.round(4 * getResources().getDisplayMetrics().density));
        }
    }
    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        captureListState();
        out.putParcelable("listState", pendingListState);
        out.putString("query", query); out.putString("status", status); out.putString("priority", priority);
        out.putString("due", due); out.putString("related", related); out.putString("responsible", responsible);
        out.putBoolean("animals", animals);
        if (editor != null && sheet != null && sheet.dialog.isShowing())
            out.putSerializable("editorDraft", new java.util.LinkedHashMap<>(editor.snapshot()));
    }
    private void captureListState() {
        if (root == null || adapter == null || adapter.getItemCount() == 0) return;
        RecyclerView list = root.findViewById(R.id.collection_list);
        RecyclerView.LayoutManager layout = list.getLayoutManager();
        if (layout != null) pendingListState = layout.onSaveInstanceState();
    }
    @Override public void onDestroyView() {
        captureListState();
        if (sheet != null) { sheet.dismiss(); sheet = null; }
        if (root != null) ((RecyclerView) root.findViewById(R.id.collection_list)).setAdapter(null);
        root = null; adapter = null;
        super.onDestroyView();
    }
}
