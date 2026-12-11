package com.myfarmio.app.ui.common;

import java.text.Normalizer;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

/** Display formatting only; does not rewrite stored values or status rules. */
public final class RecordText {
    private RecordText() {}
    public static String value(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? "" : String.valueOf(value).trim();
    }
    public static String or(Map<String, Object> row, String key, String fallback) {
        String text = value(row, key);
        return text.isEmpty() ? fallback : text;
    }
    public static double number(Map<String, Object> row, String key) {
        try { double n = Double.parseDouble(value(row, key)); return Double.isFinite(n) ? n : 0; }
        catch (NumberFormatException e) { return 0; }
    }
    public static String amount(double number) {
        NumberFormat format = NumberFormat.getNumberInstance(new Locale("es", "AR"));
        format.setMaximumFractionDigits(1);
        return format.format(number);
    }
    public static String animalObservations(Map<String,Object> row) {
        String observations=value(row,"observations");
        if(!observations.isEmpty()) return observations;
        String notes=value(row,"notes");
        if(notes.isEmpty()) return "";
        try {
            JSONObject metadata=new JSONObject(notes);
            if("myfarmio.livestock_animal.v1".equals(metadata.optString("kind")))
                return metadata.optString("notes","");
            return notes;
        } catch(Exception ignored) {
            if(!notes.contains("myfarmio.livestock_animal.v1")) return notes;
            int start=notes.indexOf("\"notes\"");
            int colon=start<0?-1:notes.indexOf(':',start);
            if(colon<0) return notes;
            int end=notes.indexOf(",\"paddock\"",colon);
            if(end<0) end=notes.indexOf(", \"paddock\"",colon);
            if(end<0) end=notes.lastIndexOf('}');
            if(end<0) return notes;
            String text=notes.substring(colon+1,end).trim();
            if(text.startsWith("\"")) text=text.substring(1);
            if(text.endsWith("\"")) text=text.substring(0,text.length()-1);
            return text.replace("\\\"","\"").replace("\\\\","\\");
        }
    }
    public static String normalize(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }
    public static String label(String key) {
        switch (key) {
            case "healthy": return "Al día";
            case "observation": return "En observación";
            case "health_risk": return "Riesgo sanitario";
            case "treatment": return "En tratamiento";
            case "open": return "Vacía";
            case "pregnant": return "Preñada";
            case "served": return "Servida";
            case "dry": return "Seca";
            case "calving": return "En parto";
            case "pending": return "Pendiente";
            case "paid": return "Pagado";
            case "collected": return "Cobrado";
            case "scheduled": return "Programado";
            case "overdue": return "Vencido";
            case "income": return "Ingreso";
            case "expense": return "Gasto";
            case "attention": return "Riesgo sanitario";
            case "quarantine": return "En cuarentena";
            case "deceased": return "Fallecido";
            case "sold": return "Vendido";
            case "lactating": return "En lactancia";
            case "breeding": return "En servicio";
            case "not_applicable": return "No corresponde";
            case "ok": return "Disponible";
            case "planned": return "Planificada";
            case "in_progress": return "En progreso";
            case "in_review": return "En revisión";
            case "completed": case "done": return "Completada";
            case "cancelled": return "Cancelada";
            case "low": return "Baja";
            case "medium": return "Media";
            case "high": return "Alta";
            case "urgent": return "Crítica";
            case "optimal": return "Óptimo";
            case "active": return "Activo";
            case "todo": return "Pendiente";
            case "draft": return "Borrador";
            case "archived": return "Archivado";
            case "assigned": return "Asignada";
            case "waiting": return "En espera";
            case "monitoring": case "watch": case "warning": case "vigilar": return "En seguimiento";
            case "issue": case "problem": return "Problema";
            case "harvest": case "harvesting": return "Listo para cosecha";
            case "resting": case "rest": return "Descanso";
            case "inactive": return "Inactivo";
            case "delayed": return "Atrasado";
            case "stable": case "estable": return "Estable";
            case "critical": case "critico": return "Crítico";
            case "sick": return "Enfermo";
            case "herbicidas": return "Herbicidas";
            case "fungicidas": return "Fungicidas";
            case "insecticidas": return "Insecticidas";
            case "otros": return "Otros";
            case "ventas": return "Ventas";
            case "venta_granos": return "Venta de granos";
            case "venta_hacienda": return "Venta de hacienda";
            case "servicios_prestados": return "Servicios prestados";
            case "alquileres": return "Alquileres";
            case "otros_ingresos": return "Otros ingresos";
            case "insumos": return "Insumos";
            case "semillas": return "Semillas";
            case "fertilizantes": return "Fertilizantes";
            case "agroquimicos": return "Agroquímicos";
            case "maquinaria": return "Maquinaria";
            case "sanidad": return "Sanidad";
            case "alimentacion_animal": return "Alimentación animal";
            case "combustible": return "Combustible";
            case "servicios": return "Servicios";
            case "servicios_contratados": return "Servicios contratados";
            case "transporte": return "Transporte";
            case "mano_obra": return "Mano de obra";
            case "mantenimiento": return "Mantenimiento";
            case "impuestos": return "Impuestos";
            case "salarios": return "Salarios";
            case "general": return "General";
            case "agricultura": return "Agricultura";
            case "ganaderia": return "Ganadería";
            case "administracion": return "Administración";
            case "transferencia": return "Transferencia";
            case "efectivo": return "Efectivo";
            case "tarjeta": return "Tarjeta";
            case "cheque": return "Cheque";
            case "mercado_pago": return "Mercado Pago";
            case "cuenta_corriente": return "Cuenta corriente";
            case "canje": return "Canje";
            case "otro": return "Otro";
            default: return key.isEmpty() ? "Sin estado" : key.replace('_', ' ');
        }
    }
    public static String fieldStatusLabel(String key) {
        if ("monitoring".equals(key)) return "Seguimiento";
        if ("harvest".equals(key)) return "Cosecha";
        return label(key);
    }
    public static boolean attention(String status) {
        return status.equals("issue") || status.equals("problem") || status.equals("monitoring")
            || status.equals("health_risk") || status.equals("critical") || status.equals("sick") || status.equals("treatment") || status.equals("observation") || status.equals("urgent")
            || status.equals("watch") || status.equals("warning") || status.equals("critico") || status.equals("vigilar");
    }
    public static LocalDate date(String raw) {
        try { return LocalDate.parse(raw.length() >= 10 ? raw.substring(0, 10) : raw); }
        catch (Exception ignored) { return null; }
    }
    public static String dateLabel(String raw) {
        LocalDate date = date(raw);
        return date == null ? (raw.isEmpty() ? "Sin fecha" : raw)
            : date.format(DateTimeFormatter.ofPattern("d MMM yyyy", new Locale("es", "AR")));
    }
    public static boolean overdue(Map<String, Object> row, LocalDate today) {
        String status = value(row, "status");
        LocalDate due = date(value(row, "due_date"));
        return due != null && due.isBefore(today) && !status.equals("completed")
            && !status.equals("done") && !status.equals("cancelled");
    }
    public static boolean matches(Map<String, Object> row, String query, String... keys) {
        StringBuilder haystack = new StringBuilder();
        for (String key : keys) haystack.append(value(row, key)).append(' ');
        return normalize(haystack.toString()).contains(normalize(query));
    }
}
