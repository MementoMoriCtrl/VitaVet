package com.vitavet.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

/** Private, non-static storage for payment receipt images and optional clinic QR images. */
@Service
public class PagoComprobanteStorage {
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private final Path directory;
    private final Path yapeQr;
    private final Path plinQr;

    public PagoComprobanteStorage(
            @Value("${vitavet.pagos.image-directory:${user.home}/.vitavet/pagos-privados}") String directory,
            @Value("${vitavet.pagos.qr-yape-file:}") String yapeQr,
            @Value("${vitavet.pagos.qr-plin-file:}") String plinQr) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        ensurePrivateDirectory(this.directory);
        this.yapeQr = configuredPath(yapeQr);
        this.plinQr = configuredPath(plinQr);
    }

    public StoredImage store(MultipartFile file) {
        if (file == null || file.isEmpty()) throw badRequest("Adjunta una imagen del comprobante.");
        if (file.getSize() > MAX_BYTES) throw badRequest("El comprobante no debe superar 5 MB.");
        Sanitized sanitized = sanitize(file);
        String reference = UUID.randomUUID() + sanitized.extension;
        Path target = directory.resolve(reference).normalize();
        Path staged = directory.resolve("upload-" + UUID.randomUUID() + ".tmp").normalize();
        if (!target.startsWith(directory) || !staged.startsWith(directory)) {
            throw badRequest("No se pudo validar el comprobante.");
        }
        try {
            Files.createDirectories(directory);
            ensurePrivateDirectory(directory);
            Files.write(staged, sanitized.bytes);
            try {
                Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(staged, target);
            }
            return new StoredImage(reference, sanitized.contentType);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo guardar el comprobante.", exception);
        } finally {
            try { Files.deleteIfExists(staged); } catch (IOException ignored) { /* Best effort temp cleanup. */ }
        }
    }

    public StoredImage read(String reference) {
        if (reference == null || !reference.matches("^[a-f0-9-]{36}\\.(png|jpg)$")) return null;
        Path file = directory.resolve(reference).normalize();
        ensurePrivateDirectory(directory);
        if (!file.startsWith(directory) || Files.isSymbolicLink(file) || !Files.isRegularFile(file)) return null;
        try {
            return new StoredImage(reference, Files.readAllBytes(file), reference.endsWith(".png")
                    ? "image/png" : "image/jpeg");
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo leer el comprobante.", exception);
        }
    }

    public StoredImage readQr(String method) {
        Path file = "yape".equalsIgnoreCase(method) ? yapeQr
                : "plin".equalsIgnoreCase(method) ? plinQr : null;
        if (file == null || !Files.isRegularFile(file)) return null;
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length > MAX_BYTES) return null;
            String extension = file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png") ? ".png" : ".jpg";
            verify(bytes, extension);
            return new StoredImage(null, bytes, extension.equals(".png") ? "image/png" : "image/jpeg");
        } catch (IOException exception) {
            return null;
        }
    }

    private Sanitized sanitize(MultipartFile file) {
        String declared = file.getContentType();
        if (!"image/jpeg".equalsIgnoreCase(declared) && !"image/png".equalsIgnoreCase(declared)) {
            throw badRequest("El comprobante debe ser una imagen JPEG o PNG. Convierte los archivos WEBP a PNG antes de subirlos.");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(file.getInputStream())) {
            if (input == null) throw badRequest("El comprobante no es una imagen válida.");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw badRequest("El comprobante no es una imagen válida.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                String extension = format.equals("png") ? ".png" : format.equals("jpeg") || format.equals("jpg") ? ".jpg" : null;
                if (extension == null || extension.equals(".png") != "image/png".equalsIgnoreCase(declared)) {
                    throw badRequest("El formato real del comprobante no coincide con su tipo de archivo.");
                }
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 4096 || height > 4096 || (long) width * height > 12_000_000L) {
                    throw badRequest("El comprobante excede las dimensiones permitidas.");
                }
                BufferedImage image = reader.read(0);
                if (image == null) throw badRequest("No se pudo decodificar el comprobante.");
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                if (!ImageIO.write(image, extension.equals(".png") ? "png" : "jpg", output)) {
                    throw badRequest("No se pudo procesar el comprobante.");
                }
            byte[] sanitizedBytes = output.toByteArray();
            if (sanitizedBytes.length > MAX_BYTES) throw badRequest("El comprobante procesado supera 5 MB.");
            return new Sanitized(sanitizedBytes, extension,
                        extension.equals(".png") ? "image/png" : "image/jpeg");
            } finally {
                reader.dispose();
            }
        } catch (IOException exception) {
            throw badRequest("El comprobante está dañado o no se puede leer.");
        }
    }

    private static void verify(byte[] bytes, String extension) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            if (input == null) throw new IOException("Invalid image");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Invalid image");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                boolean png = extension.equals(".png");
                if (png != format.equals("png") || (!png && !format.equals("jpeg") && !format.equals("jpg"))) {
                    throw new IOException("QR format mismatch");
                }
            } finally { reader.dispose(); }
        }
    }

    private static Path configuredPath(String value) {
        if (value == null || value.isBlank()) return null;
        return Path.of(value).toAbsolutePath().normalize();
    }

    private static void ensurePrivateDirectory(Path directory) {
        Path current = directory.getRoot();
        for (Path part : directory) {
            String name = part.toString().toLowerCase(Locale.ROOT);
            if (name.equals("static") || name.equals("public") || name.equals("assets") || name.equals("www")) {
                throw new IllegalStateException("Los comprobantes de pago deben almacenarse fuera de directorios públicos.");
            }
            current = current == null ? part : current.resolve(part);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalStateException("El almacenamiento de comprobantes no puede atravesar enlaces simbólicos.");
            }
        }
        // Resolve existing ancestors too, to catch aliases such as junctions or symlinked parents.
        Path existing = directory;
        while (existing != null && !Files.exists(existing, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            existing = existing.getParent();
        }
        if (existing != null) {
            try {
                Path real = existing.toRealPath();
                for (Path part : real) {
                    String name = part.toString().toLowerCase(Locale.ROOT);
                    if (name.equals("static") || name.equals("public") || name.equals("assets") || name.equals("www")) {
                        throw new IllegalStateException("Los comprobantes de pago deben almacenarse fuera de directorios públicos.");
                    }
                }
            } catch (IOException exception) {
                throw new IllegalStateException("No se pudo validar la ruta privada de comprobantes.", exception);
            }
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private record Sanitized(byte[] bytes, String extension, String contentType) { }
    public record StoredImage(String reference, byte[] bytes, String contentType) {
        private StoredImage(String reference, String contentType) { this(reference, null, contentType); }
    }
}
