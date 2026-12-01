package com.vitavet.backend.service;

import com.vitavet.backend.model.*;
import com.vitavet.backend.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Generates a compact, paginated thermal-ticket style payment PDF. */
@Service
public class PagoPdfService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final int WIDTH = 300, PAGE_HEIGHT = 650, LEFT = 28, RIGHT = WIDTH - LEFT;
    private final CitaRepository citas;
    private final MascotaRepository mascotas;
    private final UsuarioRepository usuarios;
    private final ServicioRepository servicios;
    private final VeterinarioRepository veterinarios;

    public PagoPdfService(CitaRepository citas, MascotaRepository mascotas, UsuarioRepository usuarios,
                          ServicioRepository servicios, VeterinarioRepository veterinarios) {
        this.citas = citas; this.mascotas = mascotas; this.usuarios = usuarios;
        this.servicios = servicios; this.veterinarios = veterinarios;
    }

    public byte[] generar(Pago pago) {
        Cita cita = citas.findById(pago.getIdCita()).orElseThrow(() -> missing("cita"));
        Mascota mascota = mascotas.findById(cita.getIdMascota()).orElseThrow(() -> missing("mascota de la cita"));
        Usuario cliente = usuarios.findById(mascota.getIdUsuario()).orElseThrow(() -> missing("cliente del pago"));
        Servicio servicio = servicios.findById(cita.getIdServicio()).orElseThrow(() -> missing("servicio de la cita"));
        Veterinario veterinario = veterinarios.findById(cita.getIdVeterinario()).orElseThrow(() -> missing("veterinario de la cita"));

        List<Row> rows = new ArrayList<>();
        rows.add(Row.center("VV", 11, true, false));
        rows.add(Row.center("VitaVet", 22, true, true));
        rows.add(Row.center("CLÍNICA VETERINARIA", 9, true, false));
        rows.add(Row.center("COMPROBANTE DE PAGO", 13, true, false));
        rows.add(Row.center(String.format(Locale.ROOT, "N.° VV-PAG-%06d", pago.getIdPago()), 9, false, false));
        rows.add(Row.center("Emisión: " + DATE.format(LocalDateTime.now(ZoneId.of("America/Lima"))), 8, false, false));
        rows.add(Row.rule());
        rows.add(Row.heading("DATOS DE LA CLÍNICA"));
        rows.add(Row.text("VitaVet Clínica Veterinaria"));
        rows.add(Row.text("Lima, Perú"));
        rows.add(Row.rule());
        rows.add(Row.heading("DATOS DEL CLIENTE"));
        rows.add(Row.text("Cliente: " + clean(cliente.getNombre() + " " + cliente.getApellido())));
        rows.add(Row.text("Mascota: " + value(mascota.getNombre())));
        rows.add(Row.text("Especie: " + value(mascota.getTipo())));
        rows.add(Row.rule());
        rows.add(Row.heading("DETALLE DE LA ATENCIÓN"));
        rows.add(Row.text("Código de cita: " + value(cita.getIdCita())));
        rows.add(Row.text("Servicio: " + value(servicio.getNombre())));
        rows.add(Row.text("Veterinario: " + clean(veterinario.getNombre() + " " + veterinario.getApellido())));
        rows.add(Row.text("Cita: " + cita.getFecha() + " " + cita.getHora()));
        rows.add(Row.rule());
        rows.add(Row.heading("RESUMEN ECONÓMICO (S/)"));
        rows.add(Row.amount("Importe del servicio", money(servicio.getPrecio() == null ? pago.getMonto() : servicio.getPrecio()), false));
        boolean verified = "VERIFICADO".equalsIgnoreCase(pago.getEstado());
        rows.add(Row.amount(verified ? "Total pagado" : "Total pendiente", money(pago.getMonto()), true));
        rows.add(Row.rule());
        rows.add(Row.heading("INFORMACIÓN DEL PAGO"));
        rows.add(Row.text("Método: " + paymentMethodLabel(pago.getMetodo())));
        if (present(pago.getNumeroOperacion())) rows.add(Row.text("Operación: " + pago.getNumeroOperacion()));
        rows.add(Row.text("Fecha del pago: " + (pago.getFechaPago() == null ? "No disponible" : DATE.format(pago.getFechaPago()))));
        rows.add(Row.text("Estado: " + paymentStateLabel(pago)));
        if (pago.getFechaVerificacion() != null)
            rows.add(Row.text("Fecha de verificación: " + DATE.format(pago.getFechaVerificacion())));
        if ("RECHAZADO".equalsIgnoreCase(pago.getEstado()) && present(pago.getMotivoRechazo()))
            rows.add(Row.text("Motivo: " + pago.getMotivoRechazo()));
        rows.add(Row.rule());
        rows.add(Row.center("¡Gracias por confiar en VitaVet!", 9, true, false));
        rows.add(Row.center("El bienestar de tu mascota es nuestra prioridad.", 8, false, false));
        return buildPdf(rows);
    }

    private static ResponseStatusException missing(String entity) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró " + entity + ".");
    }

    private static byte[] buildPdf(List<Row> input) {
        try {
            List<Row> rows = new ArrayList<>();
            for (Row row : input) {
                if (row.kind == Kind.RULE) { rows.add(row); continue; }
                if (row.kind == Kind.AMOUNT) {
                    List<String> labels = wrap(row.left, 25), values = wrap(row.right, 13);
                    int count = Math.max(labels.size(), values.size());
                    for (int i = 0; i < count; i++) rows.add(Row.amount(i < labels.size() ? labels.get(i) : "", i < values.size() ? values.get(i) : "", row.bold));
                } else {
                    for (String part : wrap(row.text, row.center ? 39 : 42)) rows.add(new Row(row.kind, part, "", row.size, row.bold, row.center));
                }
            }
            List<List<Row>> pages = new ArrayList<>(); List<Row> page = new ArrayList<>(); int used = 0;
            for (Row row : rows) {
                int height = row.kind == Kind.RULE ? 12 : (row.kind == Kind.HEADING ? 19 : row.size + 7);
                if (used + height > PAGE_HEIGHT - 55 && !page.isEmpty()) { pages.add(page); page = new ArrayList<>(); used = 0; }
                page.add(row); used += height;
            }
            if (!page.isEmpty()) pages.add(page);

            List<byte[]> objects = new ArrayList<>();
            objects.add(bytes("<< /Type /Catalog /Pages 2 0 R >>"));
            StringBuilder kids = new StringBuilder();
            for (int i = 0; i < pages.size(); i++) kids.append(3 + i * 2).append(" 0 R ");
            objects.add(bytes("<< /Type /Pages /Kids [" + kids + "] /Count " + pages.size() + " >>"));
            for (int i = 0; i < pages.size(); i++) {
                int pageObj = 3 + i * 2, streamObj = pageObj + 1;
                objects.add(bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + WIDTH + " " + PAGE_HEIGHT + "] /Resources << /Font << /F1 " + (3 + pages.size() * 2) + " 0 R /F2 " + (4 + pages.size() * 2) + " 0 R >> >> /Contents " + streamObj + " 0 R >>"));
                byte[] stream = render(pages.get(i), i + 1, pages.size());
                objects.add(concat(bytes("<< /Length " + stream.length + " >>\nstream\n"), stream, bytes("endstream")));
            }
            objects.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"));
            objects.add(bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"));
            ByteArrayOutputStream pdf = new ByteArrayOutputStream(); pdf.write(bytes("%PDF-1.4\n%VitaVet\n"));
            List<Integer> offsets = new ArrayList<>(); offsets.add(0);
            for (int i = 0; i < objects.size(); i++) { offsets.add(pdf.size()); pdf.write(bytes((i + 1) + " 0 obj\n")); pdf.write(objects.get(i)); pdf.write(bytes("\nendobj\n")); }
            int xref = pdf.size(); pdf.write(bytes("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n"));
            for (int i = 1; i < offsets.size(); i++) pdf.write(bytes(String.format(Locale.ROOT, "%010d 00000 n \n", offsets.get(i))));
            pdf.write(bytes("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF"));
            return pdf.toByteArray();
        } catch (IOException e) { throw new IllegalStateException("No se pudo generar el comprobante PDF.", e); }
    }

    private static byte[] render(List<Row> rows, int pageNumber, int pageCount) {
        StringBuilder s = new StringBuilder("1 1 1 rg 0 0 300 650 re f\n0.07 0.32 0.25 rg\n");
        int y = 625;
        for (Row row : rows) {
            if (row.kind == Kind.RULE) { s.append("0.72 0.82 0.78 RG 28 ").append(y).append(" m 272 ").append(y).append(" l S\n0.07 0.32 0.25 rg\n"); y -= 12; continue; }
            if (row.kind == Kind.HEADING) { s.append("0.07 0.32 0.25 rg\n"); draw(s, row.text, LEFT, y, 9, true); y -= 19; continue; }
            if (row.kind == Kind.AMOUNT) {
                draw(s, row.left, LEFT, y, row.bold ? 11 : 9, row.bold);
                draw(s, row.right, RIGHT - Math.min(65, row.right.length() * 6), y, row.bold ? 12 : 9, row.bold); y -= row.bold ? 20 : 16; continue;
            }
            int x = row.center ? (int)Math.max(LEFT, (WIDTH - row.text.length() * row.size * 0.52) / 2) : LEFT;
            draw(s, row.text, (int)x, y, row.size, row.bold); y -= row.size + 7;
        }
        if (pageCount > 1) { s.append("0.4 0.4 0.4 rg\n"); draw(s, "Página " + pageNumber + " de " + pageCount, LEFT, 18, 8, false); }
        return s.toString().getBytes(StandardCharsets.ISO_8859_1);
    }
    private static void draw(StringBuilder s, String text, int x, int y, int size, boolean bold) {
        s.append("BT /F").append(bold ? "2" : "1").append(' ').append(size).append(" Tf ").append(x).append(' ').append(y).append(" Td (").append(escape(ascii(text))).append(") Tj ET\n");
    }
    private static List<String> wrap(String text, int width) {
        String remaining = ascii(text); List<String> out = new ArrayList<>();
        while (remaining.length() > width) { int split = remaining.lastIndexOf(' ', width); if (split < 1) split = width; out.add(remaining.substring(0, split)); remaining = remaining.substring(split).stripLeading(); }
        out.add(remaining); return out;
    }
    private static String ascii(String text) {
        StringBuilder safe = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) { char c = text.charAt(i); safe.append(c >= 0x20 && c <= 0xFF ? c : '?'); }
        return safe.toString();
    }
    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] concat(byte[] a, byte[] b, byte[] c) { byte[] out = new byte[a.length+b.length+c.length]; System.arraycopy(a,0,out,0,a.length); System.arraycopy(b,0,out,a.length,b.length); System.arraycopy(c,0,out,a.length+b.length,c.length); return out; }
    private static String escape(String text) { return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)"); }
    private static String money(Double amount) { return String.format(Locale.ROOT, "S/ %.2f", amount == null ? 0d : amount); }
    private static String clean(String value) { return value == null || value.isBlank() ? "No disponible" : value.trim(); }
    private static String value(Object value) { return value == null || value.toString().isBlank() ? "No disponible" : value.toString(); }
    private static boolean present(String value) { return value != null && !value.isBlank(); }
    private static String paymentStateLabel(Pago pago) {
        String state = pago.getEstado() == null ? "" : pago.getEstado().trim().toUpperCase(Locale.ROOT);
        return switch (state) {
            case "VERIFICADO" -> "PAGO VERIFICADO";
            case "RECHAZADO" -> "PAGO RECHAZADO";
            case "PENDIENTE_VERIFICACION" -> "PENDIENTE DE VERIFICACIÓN";
            case "PENDIENTE" -> "PAGO PENDIENTE";
            default -> clean(pago.getEstado());
        };
    }
    private static String paymentMethodLabel(String method) {
        if (method == null) return "No disponible";
        return switch (method.toLowerCase(Locale.ROOT)) { case "yape" -> "Yape"; case "plin" -> "Plin"; case "tarjeta" -> "Tarjeta"; case "efectivo" -> "Efectivo"; default -> method; };
    }
    private enum Kind { TEXT, HEADING, AMOUNT, RULE }
    private static final class Row {
        final Kind kind; final String text, left, right; final int size; final boolean bold, center;
        Row(Kind kind, String text, String left, int size, boolean bold, boolean center) { this.kind=kind; this.text=text; this.left=left; this.right=""; this.size=size; this.bold=bold; this.center=center; }
        private Row(String left, String right, boolean bold) { this.kind=Kind.AMOUNT; this.text=""; this.left=left; this.right=right; this.size=9; this.bold=bold; this.center=false; }
        static Row center(String text,int size,boolean bold,boolean unused) { return new Row(Kind.TEXT,text,"",size,bold,true); }
        static Row text(String text) { return new Row(Kind.TEXT,text,"",9,false,false); }
        static Row heading(String text) { return new Row(Kind.HEADING,text,"",9,true,false); }
        static Row amount(String left,String right,boolean bold) { return new Row(left,right,bold); }
        static Row rule() { return new Row(Kind.RULE,"","",0,false,false); }
    }
}
