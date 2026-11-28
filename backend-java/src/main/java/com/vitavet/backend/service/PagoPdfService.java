package com.vitavet.backend.service;

import com.vitavet.backend.model.Cita;
import com.vitavet.backend.model.Mascota;
import com.vitavet.backend.model.Pago;
import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.model.Usuario;
import com.vitavet.backend.model.Veterinario;
import com.vitavet.backend.repository.CitaRepository;
import com.vitavet.backend.repository.MascotaRepository;
import com.vitavet.backend.repository.ServicioRepository;
import com.vitavet.backend.repository.UsuarioRepository;
import com.vitavet.backend.repository.VeterinarioRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Minimal one-page PDF generation without a third-party payment or PDF service. */
@Service
public class PagoPdfService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final CitaRepository citas;
    private final MascotaRepository mascotas;
    private final UsuarioRepository usuarios;
    private final ServicioRepository servicios;
    private final VeterinarioRepository veterinarios;

    public PagoPdfService(CitaRepository citas, MascotaRepository mascotas, UsuarioRepository usuarios,
                          ServicioRepository servicios, VeterinarioRepository veterinarios) {
        this.citas = citas;
        this.mascotas = mascotas;
        this.usuarios = usuarios;
        this.servicios = servicios;
        this.veterinarios = veterinarios;
    }

    public byte[] generar(Pago pago) {
        Cita cita = citas.findById(pago.getIdCita())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la cita del pago."));
        Mascota mascota = mascotas.findById(cita.getIdMascota())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró la mascota de la cita."));
        Usuario usuario = usuarios.findById(mascota.getIdUsuario())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el cliente del pago."));
        Servicio servicio = servicios.findById(cita.getIdServicio())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el servicio de la cita."));
        Veterinario veterinario = veterinarios.findById(cita.getIdVeterinario())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el veterinario de la cita."));

        String state = paymentStateLabel(pago);
        boolean reservationCertificate = isClinicReservation(pago);
        List<String> lines = new ArrayList<>(List.of(
                reservationCertificate ? "CONSTANCIA DE RESERVA" : "CONSTANCIA DE PAGO",
                "Documento administrativo. No es factura, boleta ni comprobante bancario.",
                "Código del documento: " + (reservationCertificate
                        ? String.format(Locale.ROOT, "VV-RES-%06d", cita.getIdCita())
                        : String.format(Locale.ROOT, "VV-PAG-%06d", pago.getIdPago())),
                "Fecha y hora de emisión: " + DATE.format(LocalDateTime.now()),
                "@IDENTIFICACION",
                "ID de pago: " + value(pago.getIdPago() == null ? null : String.valueOf(pago.getIdPago())),
                "ID de cita: " + value(String.valueOf(cita.getIdCita())),
                "@CLIENTE",
                "Nombre: " + usuario.getNombre() + " " + usuario.getApellido(),
                "Correo: " + value(usuario.getCorreo()),
                "Teléfono: " + value(usuario.getTelefono()),
                "@MASCOTA",
                "ID de mascota: " + value(String.valueOf(mascota.getIdMascota())),
                "Nombre: " + value(mascota.getNombre()),
                "Especie: " + value(mascota.getTipo()),
                "Raza: " + value(mascota.getRaza()),
                "@CITA",
                "Servicio veterinario: " + value(servicio.getNombre()),
                "Veterinario: " + veterinario.getNombre() + " " + veterinario.getApellido(),
                "Especialidad: " + value(veterinario.getEspecialidad()),
                "Fecha y hora de atención: " + cita.getFecha() + " " + cita.getHora(),
                "Estado de la cita: " + value(cita.getEstado()),
                "@PAGO",
                "Modalidad: " + modalityLabel(pago.getModalidad()),
                "Método: " + paymentMethodLabel(pago.getMetodo()),
                "Número de operación: " + value(pago.getNumeroOperacion()),
                String.format(Locale.ROOT, "Importe: S/ %.2f", pago.getMonto() == null ? 0 : pago.getMonto()),
                "Fecha de registro: " + (pago.getFechaPago() == null ? "No disponible" : DATE.format(pago.getFechaPago())),
                "Estado: " + state
        ));
        if ("PENDIENTE_VERIFICACION".equalsIgnoreCase(pago.getEstado())
                || "PENDIENTE".equalsIgnoreCase(pago.getEstado())) {
            if ("tarjeta".equalsIgnoreCase(pago.getMetodo())) {
                lines.add("SOLICITUD CON TARJETA PENDIENTE. No se procesó ningún cobro; VitaVet no tiene pasarela integrada.");
            } else if ("efectivo".equalsIgnoreCase(pago.getMetodo())) {
                lines.add("PAGO PRESENCIAL PENDIENTE. Esta constancia no acredita un pago realizado.");
            } else {
                lines.add("PENDIENTE DE VERIFICACIÓN. Esta constancia no acredita un pago bancario realizado.");
            }
        }
        if (pago.getFechaVerificacion() != null) {
            if ("VERIFICADO".equalsIgnoreCase(pago.getEstado())) {
                lines.add("Verificado: " + DATE.format(pago.getFechaVerificacion()));
            } else if ("RECHAZADO".equalsIgnoreCase(pago.getEstado())) {
                lines.add("Rechazado el: " + DATE.format(pago.getFechaVerificacion()));
            }
        }
        if (pago.getMotivoRechazo() != null && !pago.getMotivoRechazo().isBlank()) {
            lines.add("Motivo de rechazo: " + pago.getMotivoRechazo());
        }
        return buildPdf(lines);
    }

    private static byte[] buildPdf(List<String> lines) {
        try {
            StringBuilder stream = new StringBuilder();
            stream.append("0.08 0.36 0.28 rg 50 735 42 42 re f\n");
            stream.append("1 1 1 rg\n");
            stream.append("BT /F1 18 Tf 59 749 Td (VV) Tj ET\n");
            stream.append("0.08 0.36 0.28 rg\n");
            stream.append("BT /F1 22 Tf 105 752 Td (VitaVet) Tj ET\n");
            stream.append("0.08 0.36 0.28 RG 50 720 m 545 720 l S\n");
            List<String> printableLines = new ArrayList<>();
            for (String line : lines) {
                if (line.startsWith("@")) printableLines.add(line);
                else printableLines.addAll(wrap(List.of(line), 88));
            }
            int y = 690;
            for (int index = 0; index < printableLines.size(); index++) {
                String line = printableLines.get(index);
                if (line.startsWith("@")) {
                    stream.append("0.08 0.36 0.28 rg BT /F2 11 Tf 50 ").append(y).append(" Td (")
                            .append(escape(line.substring(1))).append(") Tj ET\n0 0 0 rg\n");
                    y -= 20;
                    continue;
                }
                int size = index == 0 ? 18 : 10;
                stream.append("BT /F1 ").append(size).append(" Tf 50 ").append(y).append(" Td (")
                        .append(escape(ascii(line))).append(") Tj ET\n");
                y -= index == 0 ? 30 : 16;
            }
            stream.append("0.5 0.5 0.5 rg\nBT /F1 9 Tf 50 60 Td (Documento informativo generado por VitaVet.) Tj ET\n");
            byte[] content = stream.toString().getBytes(StandardCharsets.ISO_8859_1);

            List<byte[]> objects = List.of(
                    bytes("<< /Type /Catalog /Pages 2 0 R >>"),
                    bytes("<< /Type /Pages /Kids [3 0 R] /Count 1 >>"),
                    bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>"),
                    bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"),
                    bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"),
                    concat(bytes("<< /Length " + content.length + " >>\nstream\n"), content, bytes("endstream"))
            );
            ByteArrayOutputStream pdf = new ByteArrayOutputStream();
            pdf.write(bytes("%PDF-1.4\n%VitaVet\n"));
            List<Integer> offsets = new ArrayList<>();
            offsets.add(0);
            for (int index = 0; index < objects.size(); index++) {
                offsets.add(pdf.size());
                pdf.write(bytes((index + 1) + " 0 obj\n"));
                pdf.write(objects.get(index));
                pdf.write(bytes("\nendobj\n"));
            }
            int xref = pdf.size();
            pdf.write(bytes("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n"));
            for (int index = 1; index < offsets.size(); index++) {
                pdf.write(bytes(String.format("%010d 00000 n \n", offsets.get(index))));
            }
            pdf.write(bytes("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF"));
            return pdf.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo generar el comprobante PDF.", exception);
        }
    }

    private static String ascii(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replaceAll("[^\\x20-\\x7E]", "?");
    }
    private static List<String> wrap(List<String> lines, int width) {
        List<String> result = new ArrayList<>();
        for (String line : lines) {
            String remaining = ascii(line);
            while (remaining.length() > width) {
                int split = remaining.lastIndexOf(' ', width);
                if (split <= 0) split = width;
                result.add(remaining.substring(0, split));
                remaining = remaining.substring(split).stripLeading();
            }
            result.add(remaining);
        }
        return result;
    }
    private static String escape(String text) { return text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)"); }
    private static String value(String text) { return text == null || text.isBlank() ? "No disponible" : text; }
    private static String paymentStateLabel(Pago pago) {
        String state = pago.getEstado() == null ? "" : pago.getEstado().trim().toUpperCase(Locale.ROOT);
        if (state.equals("VERIFICADO")) return "PAGO VERIFICADO";
        if (state.equals("RECHAZADO")) return "PAGO RECHAZADO";
        if (state.equals("PENDIENTE") || state.equals("PENDIENTE_VERIFICACION")) {
            if ("efectivo".equalsIgnoreCase(pago.getMetodo())) return "PAGO PRESENCIAL PENDIENTE";
            if ("tarjeta".equalsIgnoreCase(pago.getMetodo())) return "SOLICITUD CON TARJETA PENDIENTE";
            return "PENDIENTE DE VERIFICACIÓN";
        }
        return value(pago.getEstado());
    }
    private static boolean isClinicReservation(Pago pago) {
        String state = pago.getEstado() == null ? "" : pago.getEstado().trim().toUpperCase(Locale.ROOT);
        return "presencial".equalsIgnoreCase(pago.getModalidad())
                && "efectivo".equalsIgnoreCase(pago.getMetodo())
                && (state.equals("PENDIENTE") || state.equals("PENDIENTE_VERIFICACION"));
    }
    private static String modalityLabel(String modality) {
        if (modality == null) return "No disponible";
        return switch (modality.toLowerCase(Locale.ROOT)) {
            case "online" -> "Pago en línea";
            case "presencial" -> "Pago presencial";
            default -> modality;
        };
    }
    private static String paymentMethodLabel(String method) {
        if (method == null) return "No disponible";
        return switch (method.toLowerCase(Locale.ROOT)) {
            case "yape" -> "Yape";
            case "plin" -> "Plin";
            case "tarjeta" -> "Tarjeta";
            case "efectivo" -> "Efectivo";
            default -> method;
        };
    }
    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] concat(byte[] first, byte[] second, byte[] third) {
        byte[] result = new byte[first.length + second.length + third.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        System.arraycopy(third, 0, result, first.length + second.length, third.length);
        return result;
    }
}
