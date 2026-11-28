package com.vitavet.backend.service;

import com.vitavet.backend.dto.HistorialClinicoResponse;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class HistorialClinicoPdfService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public byte[] generar(HistorialClinicoResponse historial) {
        List<String> lines = new ArrayList<>(List.of(
                "VitaVet | HISTORIAL CLÍNICO VETERINARIO",
                "Mascota: " + historial.nombreMascota() + " | " + historial.tipo() + " | " + historial.raza()
                        + " | " + historial.edad() + (historial.edad() == 1 ? " año" : " años"),
                "Propietario: " + historial.propietario(),
                "Registros ordenados del más reciente al más antiguo",
                ""
        ));
        if (historial.registros().isEmpty()) lines.add("No hay atenciones registradas.");
        for (HistorialClinicoResponse.Registro registro : historial.registros()) {
            lines.add("ATENCIÓN " + DATE.format(registro.fechaAtencion())
                    + (registro.demostracion() ? " | DATO DE DEMOSTRACIÓN ACADÉMICA" : ""));
            lines.add("Motivo: " + registro.motivoConsulta());
            lines.add("Veterinario responsable: " + registro.veterinario());
            lines.add("Evaluación general: " + registro.evaluacionGeneral());
            lines.add("Observaciones clínicas: " + registro.observacionesClinicas());
            lines.add("Tratamiento o procedimiento: " + registro.tratamientoProcedimiento());
            lines.add("Recomendaciones y seguimiento: " + registro.recomendacionesSeguimiento());
            lines.add("");
        }
        List<String> wrapped = new ArrayList<>();
        for (String line : lines) wrap(line, wrapped);
        List<List<String>> pages = new ArrayList<>();
        for (int i = 0; i < wrapped.size(); i += 42) pages.add(wrapped.subList(i, Math.min(i + 42, wrapped.size())));
        return buildPdf(pages);
    }

    private static void wrap(String value, List<String> lines) {
        String remaining = ascii(value);
        if (remaining.isBlank()) { lines.add(""); return; }
        while (remaining.length() > 88) {
            int split = remaining.lastIndexOf(' ', 88);
            if (split < 1) split = 88;
            lines.add(remaining.substring(0, split));
            remaining = remaining.substring(split).stripLeading();
        }
        lines.add(remaining);
    }

    private static byte[] buildPdf(List<List<String>> pages) {
        int pageCount = pages.size();
        int fontId = 3 + pageCount * 2;
        List<byte[]> objects = new ArrayList<>();
        objects.add(bytes("<< /Type /Catalog /Pages 2 0 R >>"));
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pageCount; i++) kids.append(3 + i * 2).append(" 0 R ");
        objects.add(bytes("<< /Type /Pages /Kids [" + kids + "] /Count " + pageCount + " >>"));
        for (int i = 0; i < pageCount; i++) {
            int pageId = 3 + i * 2;
            int streamId = pageId + 1;
            StringBuilder content = new StringBuilder("BT\n/F1 10 Tf\n48 790 Td\n14 TL\n");
            for (String line : pages.get(i)) content.append('(').append(escape(line)).append(") Tj\nT*\n");
            content.append("0 -8 Td\n/F1 8 Tf\n(Pagina ").append(i + 1).append(" de ").append(pageCount).append(") Tj\nET");
            byte[] stream = bytes(content.toString());
            objects.add(bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 842] /Resources << /Font << /F1 "
                    + fontId + " 0 R >> >> /Contents " + streamId + " 0 R >>"));
            objects.add(concat(bytes("<< /Length " + stream.length + " >>\nstream\n"), stream, bytes("\nendstream")));
        }
        objects.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, "%PDF-1.4\n%VV\n");
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(out.size());
            write(out, (i + 1) + " 0 obj\n");
            out.writeBytes(objects.get(i));
            write(out, "\nendobj\n");
        }
        int xref = out.size();
        write(out, "xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n");
        for (int i = 1; i < offsets.size(); i++) write(out, String.format("%010d 00000 n \n", offsets.get(i)));
        write(out, "trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF");
        return out.toByteArray();
    }

    private static String ascii(String text) {
        return (text == null ? "" : text).replaceAll("[^\\x20-\\xFF]", "?");
    }
    private static String escape(String text) { return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)"); }
    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] concat(byte[] first, byte[] second, byte[] third) {
        byte[] result = new byte[first.length + second.length + third.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        System.arraycopy(third, 0, result, first.length + second.length, third.length);
        return result;
    }
    private static void write(ByteArrayOutputStream out, String text) { out.writeBytes(bytes(text)); }
}
