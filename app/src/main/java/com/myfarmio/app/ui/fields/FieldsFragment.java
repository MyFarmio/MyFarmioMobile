package com.myfarmio.app.ui.fields;

import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.fragment.NavHostFragment;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.myfarmio.app.ui.common.OperationalFragment;
import com.myfarmio.app.R;
import java.lang.reflect.Type;
import java.util.Map;

/** Native Campos presentation backed by the existing read endpoint. */
public class FieldsFragment extends OperationalFragment {
    @Override protected int screenLayout() { return R.layout.fragment_fields; }
    @Override protected String module() { return "fields"; }
    @Override protected String title() { return "Campos"; }
    @Override protected String searchHint() { return "Buscar lote, cultivo o zona"; }

    @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state) {
        super.onViewCreated(view,state);
        view.findViewById(R.id.fields_record_count).setVisibility(View.VISIBLE);
        View filter=view.findViewById(R.id.collection_filter);
        android.view.ViewGroup.LayoutParams filterParams=filter.getLayoutParams();
        filterParams.height=Math.round(40*view.getResources().getDisplayMetrics().density);
        filter.setLayoutParams(filterParams);
        filter.setMinimumHeight(filterParams.height);
        NavBackStackEntry entry=NavHostFragment.findNavController(this).getCurrentBackStackEntry();
        if(entry==null) return;
        androidx.lifecycle.SavedStateHandle results=entry.getSavedStateHandle();
        results.<String>getLiveData("field_edit_result").observe(getViewLifecycleOwner(),serialized->{
            if(serialized==null||serialized.isEmpty()) return;
            results.remove("field_edit_result");
            Type type=new TypeToken<Map<String,Object>>() {}.getType();
            Map<String,Object> plot=new Gson().fromJson(serialized,type);
            if(plot!=null) view.post(()->editExistingRecord(plot));
        });
        results.<Boolean>getLiveData("field_deleted_result").observe(getViewLifecycleOwner(),deleted->{
            if(!Boolean.TRUE.equals(deleted)) return;
            results.remove("field_deleted_result");
            reloadCollection();
        });
    }
}
