package com.myfarmio.app.ui.main;

import android.content.Intent;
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
import com.myfarmio.app.ui.common.MobileUi;
import com.myfarmio.app.ui.common.RecordText;
import com.myfarmio.app.ui.common.WorkspaceViewModel;
import java.lang.reflect.Type;
import java.util.Map;

/** Finance movement detail screen; uses the same record and repositories as the history list. */
public final class FinanceDetailFragment extends Fragment {
    private Map<String,Object> item;
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state) { return inflater.inflate(R.layout.fragment_finance_detail,parent,false); }
    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        try { Type type=new TypeToken<Map<String,Object>>(){}.getType(); item=new Gson().fromJson(requireArguments().getString("finance_data",""),type); }
        catch(RuntimeException ignored) { item=null; }
    }
    @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state) {
        if(item==null) { Toast.makeText(requireContext(),"No se pudo abrir este movimiento.",Toast.LENGTH_LONG).show(); NavHostFragment.findNavController(this).navigateUp(); return; }
        bind(view);
        MobileUi.text(view,R.id.inventory_detail_toolbar_title,"Detalle");
        view.findViewById(R.id.inventory_detail_back).setOnClickListener(v->NavHostFragment.findNavController(this).navigateUp());
        view.findViewById(R.id.inventory_detail_edit).setOnClickListener(v->edit());
        view.findViewById(R.id.inventory_detail_delete).setOnClickListener(v->new MaterialAlertDialogBuilder(requireContext()).setTitle("¿Eliminar este movimiento?").setMessage("La eliminación se reflejará en el historial financiero.").setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->delete()).show());
        View export=view.findViewById(R.id.finance_detail_export);
        if(export!=null) export.setOnClickListener(v->share());
    }
    private void bind(View view) {
        boolean income="income".equals(RecordText.value(item,"movement_type"));
        TextView type=view.findViewById(R.id.finance_detail_type); type.setText(income?"↗ Ingreso":"↘ Gasto"); type.setBackgroundResource(income?R.drawable.stitch_badge_success:R.drawable.stitch_badge_error); type.setTextColor(requireContext().getColor(income?R.color.stitch_primary:R.color.error));
        String status=RecordText.value(item,"status"); boolean settled="posted".equals(status)||"paid".equals(status)||"collected".equals(status);
        TextView statusView=view.findViewById(R.id.finance_detail_status); statusView.setText(settled?(income?"Cobrado":"Pagado"):"Pendiente"); statusView.setBackgroundResource(settled?R.drawable.stitch_badge_success:R.drawable.stitch_badge_caution); statusView.setTextColor(requireContext().getColor(settled?R.color.stitch_primary:R.color.secondary));
        MobileUi.text(view,R.id.finance_detail_description,RecordText.or(item,"description","Movimiento"));
        MobileUi.text(view,R.id.finance_detail_amount,(income?"+ ":"− ")+(RecordText.value(item,"currency").isEmpty()?"":RecordText.value(item,"currency")+" ")+RecordText.amount(RecordText.number(item,"amount")));
        ((TextView)view.findViewById(R.id.finance_detail_amount)).setTextColor(requireContext().getColor(income?R.color.stitch_primary:R.color.error));
        MobileUi.text(view,R.id.finance_detail_date,RecordText.dateLabel(RecordText.value(item,"date")));
        MobileUi.text(view,R.id.finance_detail_category,"Categoría: "+dash(RecordText.label(RecordText.value(item,"category"))));
        detailRow(view,R.id.finance_detail_due_row,"Vencimiento",dateValue(RecordText.value(item,"due_date")));
        detailRow(view,R.id.finance_detail_module_row,"Área / módulo",RecordText.label(RecordText.value(item,"finance_module")));
        detailRow(view,R.id.finance_detail_payment_row,"Método de pago",RecordText.label(RecordText.value(item,"payment_method")));
        detailRow(view,R.id.finance_detail_counterparty_row,"Contraparte",RecordText.value(item,"counterparty"));
        detailRow(view,R.id.finance_detail_reference_row,"Comprobante",RecordText.value(item,"reference_code"));
        MobileUi.text(view,R.id.finance_detail_notes,dash(RecordText.value(item,"notes")));
    }
    private String dash(String value) { return value==null||value.trim().isEmpty()?"—":value; }
    private String dateValue(String value) { return value==null||value.trim().isEmpty()?"—":RecordText.dateLabel(value); }
    private void detailRow(View root,int rowId,String label,String value) { View row=root.findViewById(rowId); MobileUi.text(row,R.id.finance_detail_row_label,label); MobileUi.text(row,R.id.finance_detail_row_value,dash(value)); }
    private void edit() {
        WorkspaceViewModel workspace=new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class); workspace.prepare(SessionManager.getInstance(requireContext()));
        MobileUi.Sheet sheet=new MobileUi.Sheet(requireContext(),"Editar movimiento");
        Runnable done=()->{ NavController nav=NavHostFragment.findNavController(this); NavBackStackEntry previous=nav.getPreviousBackStackEntry(); if(previous!=null)previous.getSavedStateHandle().set("finance_refresh_result",true); nav.navigateUp(); };
        if(workspace.isDemo()) com.myfarmio.app.ui.common.StitchDemoEditor.bind(sheet,workspace,"finance",item);
        else new com.myfarmio.app.ui.common.RecordEditor(sheet,"finance",item,new SupabaseRecordRepository(requireContext(),SessionManager.getInstance(requireContext())),done);
        sheet.show();
    }
    private void share() {
        String text=RecordText.or(item,"description","Movimiento")+" · "+RecordText.amount(RecordText.number(item,"amount"))+" · "+RecordText.dateLabel(RecordText.value(item,"date"));
        Intent intent=new Intent(Intent.ACTION_SEND); intent.setType("text/plain"); intent.putExtra(Intent.EXTRA_TEXT,text); startActivity(Intent.createChooser(intent,"Compartir movimiento"));
    }
    private void delete() {
        WorkspaceViewModel workspace=new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class); workspace.prepare(SessionManager.getInstance(requireContext()));
        if(workspace.isDemo()) { try { workspace.records().delete("finance",RecordText.value(item,"id")); finishDelete(); } catch(IllegalArgumentException error) { Toast.makeText(requireContext(),error.getMessage(),Toast.LENGTH_LONG).show(); } return; }
        new SupabaseRecordRepository(requireContext(),SessionManager.getInstance(requireContext())).deleteAsync("finance",RecordText.value(item,"id"),error->{ if(!isAdded())return; if(error!=null)Toast.makeText(requireContext(),error,Toast.LENGTH_LONG).show();else finishDelete(); });
    }
    private void finishDelete() { NavController nav=NavHostFragment.findNavController(this); NavBackStackEntry previous=nav.getPreviousBackStackEntry(); if(previous!=null)previous.getSavedStateHandle().set("finance_deleted_result",true); nav.navigateUp(); }
}
