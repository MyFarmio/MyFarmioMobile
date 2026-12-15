package com.myfarmio.app.ui.main;
import static com.myfarmio.app.ui.common.RecordText.*;
import android.os.Bundle;
import android.view.*;
import androidx.annotation.*;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.myfarmio.app.R;
import com.myfarmio.app.auth.SessionManager;
import com.myfarmio.app.auth.AccountSessionValidator;
import com.myfarmio.app.ui.auth.LoginViewModel;
import com.myfarmio.app.ui.common.*;
import java.util.*;

public class ProfileFragment extends Fragment {
    private WorkspaceViewModel workspace;
    private SessionManager session;
    private View root;
    private AccountSessionValidator validator;
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state) { return inflater.inflate(R.layout.fragment_profile,parent,false); }
    @Override public void onViewCreated(@NonNull View view,@Nullable Bundle state) {
        root=view; session=SessionManager.getInstance(requireContext());
        view.findViewById(R.id.profile_personal_section).setVisibility(View.GONE);
        view.findViewById(R.id.profile_permissions_section).setVisibility(View.GONE);
        workspace=new ViewModelProvider(requireActivity()).get(WorkspaceViewModel.class); workspace.prepare(session);
        workspace.revision.observe(getViewLifecycleOwner(),revision->render());
        if (!workspace.isDemo() && session.hasStoredSession()) {
            long revision = session.getRevision();
            validator = new AccountSessionValidator(session, revision, result -> {
                if (getView() == null || workspace.isDemo()) return;
                if (result.valid) { render(); return; }
                if (result.failure == AccountSessionValidator.Failure.CONNECTION) { render(); return; }
                workspace.clear();
                new ViewModelProvider(requireActivity()).get(LoginViewModel.class).reportValidationError(result.message);
                if (androidx.navigation.Navigation.findNavController(requireView()).getCurrentDestination() != null
                    && androidx.navigation.Navigation.findNavController(requireView()).getCurrentDestination().getId() == R.id.mainFragment) {
                    androidx.navigation.Navigation.findNavController(requireView()).navigate(R.id.action_main_to_login);
                }
            });
            validator.validate();
        }
        view.findViewById(R.id.profile_logout).setOnClickListener(v->new MaterialAlertDialogBuilder(requireContext())
            .setTitle("¿Cerrar sesión?").setMessage("Los datos de demostración de esta sesión se descartarán. Los registros de tu organización no se eliminan.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Cerrar sesión",(d,w)->{
                if (validator != null) { validator.cancel(); validator = null; }
                new ViewModelProvider(requireActivity()).get(LoginViewModel.class).cancelPendingAndReset();
                session.clearSession(); workspace.clear();
                NavHostFragment.findNavController(requireParentFragment().requireParentFragment()).navigate(R.id.action_main_to_login);
            }).show());
    }
    private void render() {
        Map<String,Object> data=StitchUi.demo(workspace,"profile"); boolean demo=workspace.isDemo();
        String name=demo?value(data,"name"):safe(session.getUserName(),getString(R.string.profile_name_not_reported));
        String org=demo?value(data,"organization"):safe(session.getOrganizationName(),getString(R.string.profile_not_reported));
        MobileUi.text(root,R.id.profile_avatar,name.isEmpty()?"?":name.substring(0,1).toUpperCase());
        MobileUi.text(root,R.id.profile_name,name);
        MobileUi.text(root,R.id.profile_email,demo?value(data,"email"):safe(session.getUserEmail(),"Correo no informado"));
        MobileUi.text(root,R.id.profile_role_badge,demo?value(data,"role").toUpperCase():"MI PERFIL");
        MobileUi.text(root,R.id.profile_provider_badge,demo?"DEMO LOCAL":"CUENTA");
        MobileUi.text(root,R.id.profile_identity_title,demo?"Identidad y contacto":"Datos personales");
        int[] personal={R.id.profile_personal_0,R.id.profile_personal_1,R.id.profile_personal_2,R.id.profile_personal_3,R.id.profile_personal_4,R.id.profile_personal_5};
        String[] keys={"name","role","phone","timezone","created","last_access"};
        for(int i=0;i<personal.length;i++) MobileUi.text(root,personal[i],i==0?name:or(data,keys[i],"No informado"));
        int[] membership={R.id.profile_member_0,R.id.profile_member_1,R.id.profile_member_2,R.id.profile_member_3,R.id.profile_member_4};
        String[] memberKeys={"organization","plan","membership_role","plan_status","organization_status"};
        String[] realValues={org,safe(session.getPlanName(),getString(R.string.profile_not_available)),
            safe(session.getMemberRole(),getString(R.string.profile_not_reported)),
            statusLabel(session.getPlanStatus()), statusLabel(session.getOrganizationStatus())};
        for(int i=0;i<membership.length;i++) MobileUi.text(root,membership[i],demo?or(data,memberKeys[i],getString(R.string.profile_not_reported)):realValues[i]);
        MobileUi.text(root,R.id.profile_membership_status,demo?"EJEMPLO":getString(R.string.profile_membership_active));
        MobileUi.text(root,R.id.profile_permission_badge,demo?"DEMO":"—");
        MobileUi.text(root,R.id.profile_permissions_detail,demo?"Explorá los módulos con datos ficticios. Las altas, ediciones y eliminaciones se guardan solo durante esta sesión.":"Los permisos detallados de tu organización todavía no están disponibles en esta vista.");
        int[] permissions={R.id.profile_permission_0,R.id.profile_permission_1,R.id.profile_permission_2,R.id.profile_permission_3,R.id.profile_permission_4,R.id.profile_permission_5};
        for(int id:permissions) MobileUi.text(root,id,demo?"EXPLORAR DEMO":"SIN INFORMACIÓN");
        MobileUi.text(root,R.id.profile_footer,demo?"Entorno de demostración · datos locales ficticios.":"Gestión agropecuaria en tu dispositivo.");
    }
    private String safe(String value,String fallback) { return value==null||value.isEmpty()?fallback:value; }
    private String statusLabel(String value) {
        if (value == null || value.isEmpty()) return getString(R.string.profile_not_reported);
        if ("active".equalsIgnoreCase(value)) return getString(R.string.profile_status_active);
        if ("no_plan".equalsIgnoreCase(value)) return getString(R.string.profile_plan_none);
        if ("unknown".equalsIgnoreCase(value)) return getString(R.string.profile_plan_unknown);
        if ("pending".equalsIgnoreCase(value)) return getString(R.string.profile_plan_pending);
        if ("expired".equalsIgnoreCase(value)) return getString(R.string.profile_plan_expired);
        if ("cancelled".equalsIgnoreCase(value)) return getString(R.string.profile_plan_cancelled);
        if ("suspended".equalsIgnoreCase(value)) return getString(R.string.profile_organization_suspended);
        if ("archived".equalsIgnoreCase(value)) return getString(R.string.profile_organization_archived);
        return value;
    }
    @Override public void onDestroyView() { if (validator != null) { validator.cancel(); validator = null; } root=null; super.onDestroyView(); }
}

