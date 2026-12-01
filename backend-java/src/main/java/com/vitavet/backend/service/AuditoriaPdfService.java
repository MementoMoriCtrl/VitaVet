package com.vitavet.backend.service;

import com.vitavet.backend.dto.AuditoriaResponse;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Minimal paginated PDF writer; avoids loading external binaries or exposing report data elsewhere. */
@Service
public class AuditoriaPdfService {
    public byte[] generar(List<AuditoriaResponse> rows, LocalDate desde, LocalDate hasta, String administrador) {
        List<List<String>> pages = new ArrayList<>();
        List<String> current = new ArrayList<>();
        current.add("VitaVet | Informe de auditoria");
        current.add("Periodo: " + (desde == null ? "Inicio" : desde) + " a " + (hasta == null ? "Hoy" : hasta));
        current.add("Generado: " + java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + " | Administrador: " + safe(administrador));
        long exitosas = rows.stream().filter(a -> a.resultado() == com.vitavet.backend.model.ResultadoAuditoria.EXITOSA).count();
        long fallidas = rows.size() - exitosas;
        current.add("Resumen: " + rows.size() + " actividades | " + exitosas + " exitosas | " + fallidas + " fallidas");
        current.add("ID | Fecha | Usuario | Modulo | Accion | Resultado | Descripcion");
        current.add("--------------------------------------------------------------------------------");
        for (AuditoriaResponse a : rows) {
            if (current.size() >= 45) { pages.add(current); current = new ArrayList<>(); current.add("VitaVet | Informe de auditoria (continuacion)"); }
            current.add(String.format("%s | %s | %s | %s | %s | %s | %s", a.idAuditoria(), a.fechaHora(), safe(a.usuarioResponsable()), safe(a.modulo()), safe(a.accion()), a.resultado(), safe(a.descripcion())));
        }
        pages.add(current);
        try { return writePdf(pages); } catch (Exception e) { throw new IllegalStateException("No se pudo generar el informe PDF.", e); }
    }

    private static byte[] writePdf(List<List<String>> pages) throws Exception {
        int n = pages.size(); int fontId = 3 + 2 * n;
        List<byte[]> objects = new ArrayList<>();
        objects.add(bytes("<< /Type /Catalog /Pages 2 0 R >>"));
        StringBuilder kids = new StringBuilder(); for (int i = 0; i < n; i++) kids.append(3 + 2 * i).append(" 0 R ");
        objects.add(bytes("<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>"));
        for (int i = 0; i < n; i++) {
            int pageId = 3 + 2 * i, streamId = pageId + 1;
            objects.add(bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 842 595] /Resources << /Font << /F1 " + fontId + " 0 R >> >> /Contents " + streamId + " 0 R >>"));
            StringBuilder content = new StringBuilder("BT /F1 8 Tf 36 560 Td 11 TL\n");
            for (String line : pages.get(i)) content.append("(").append(pdfEscape(wrap(line, 150))).append(") Tj T*\n");
            content.append("(Pagina ").append(i + 1).append(" de ").append(n).append(") Tj ET");
            byte[] stream = content.toString().getBytes(StandardCharsets.ISO_8859_1);
            objects.add(concat(bytes("<< /Length " + stream.length + " >>\nstream\n"), stream, bytes("\nendstream")));
        }
        objects.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"));
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(); out.write(bytes("%PDF-1.4\n"));
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) { offsets.add(out.size()); out.write(bytes((i + 1) + " 0 obj\n")); out.write(objects.get(i)); out.write(bytes("\nendobj\n")); }
        int xref = out.size(); out.write(bytes("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n"));
        for (int offset : offsets) out.write(bytes(String.format(Locale.ROOT, "%010d 00000 n \n", offset)));
        out.write(bytes("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF")); return out.toByteArray();
    }
    private static String wrap(String s, int max) { return s.length() <= max ? s : s.substring(0, max); }
    private static String pdfEscape(String s) { return safe(s).replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)"); }
    private static String safe(String s) { return s == null ? "" : s.replaceAll("[^\\x20-\\x7E]", "?"); }
    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] concat(byte[]... arrays) throws Exception { var out = new java.io.ByteArrayOutputStream(); for (var a : arrays) out.write(a); return out.toByteArray(); }
}
