package com.vitavet.backend.service;

import com.vitavet.backend.dto.VeterinarioFotoResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@Service
public class VeterinarioPhotoStorage {
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final int MAX_WIDTH = 4096;
    private static final int MAX_HEIGHT = 4096;
    private static final long MAX_PIXELS = 12_000_000L;
    private final Path imageDirectory;
    private final Path petImageDirectory;

    @Autowired
    public VeterinarioPhotoStorage(
            @Value("${vitavet.veterinarios.image-directory}") String veterinarianDirectory,
            @Value("${vitavet.mascotas.image-directory}") String petDirectory) {
        this.imageDirectory = Path.of(veterinarianDirectory).toAbsolutePath().normalize();
        this.petImageDirectory = Path.of(petDirectory).toAbsolutePath().normalize();
        if (this.petImageDirectory.startsWith(this.imageDirectory)) {
            throw new IllegalArgumentException("Las fotos privadas de mascotas deben estar fuera del directorio público de veterinarios.");
        }
        validatePrivateDirectory();
        migrateLegacyPetPhotos();
    }

    public VeterinarioPhotoStorage(String directory) {
        this(Path.of(directory).toAbsolutePath().normalize().toString(),
                Path.of(directory).toAbsolutePath().normalize().getParent().resolve("vitavet-private-mascotas").toString());
    }

    public VeterinarioFotoResponse store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw badRequest("Selecciona una fotografía.");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw badRequest("La fotografía no debe superar 5 MB.");
        }
        SanitizedImage sanitized = sanitize(file);

        try {
            Files.createDirectories(imageDirectory);
            String fileName = UUID.randomUUID() + sanitized.extension();
            Path destination = imageDirectory.resolve(fileName).normalize();
            if (!destination.startsWith(imageDirectory)) throw badRequest("La ruta de la fotografía no es válida.");
            Files.write(destination, sanitized.bytes());
            return new VeterinarioFotoResponse("../assets/images/veterinarios/" + fileName);
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo guardar la fotografía del veterinario.", exception);
        }
    }

    public String storePetPhoto(Integer petId, MultipartFile file) {
        if (petId == null || petId <= 0 || file == null || file.isEmpty()) {
            throw badRequest("Selecciona una fotografía válida.");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) throw badRequest("La fotografía no debe superar 5 MB.");

        SanitizedImage sanitized = sanitize(file);
        String extension = sanitized.extension();
        Path destination = petImageDirectory.resolve("mascota-" + petId + extension).normalize();
        if (!destination.startsWith(petImageDirectory)) throw badRequest("La ruta de la fotografía no es válida.");
        Path staged = petImageDirectory.resolve("mascota-temporal-" + UUID.randomUUID() + extension);
        Path backup = petImageDirectory.resolve("mascota-anterior-" + petId + "-" + UUID.randomUUID());
        boolean backedUp = false;
        try {
            Files.createDirectories(petImageDirectory);
            Files.write(staged, sanitized.bytes());
            verifyImage(Files.readAllBytes(staged), extension);
            if (Files.exists(destination)) {
                move(destination, backup);
                backedUp = true;
            }
            move(staged, destination);
            verifyImage(Files.readAllBytes(destination), extension);
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(destination);
                if (backedUp && Files.exists(backup)) move(backup, destination);
            } catch (IOException ignored) {
                exception.addSuppressed(ignored);
            }
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo actualizar la fotografía de la mascota.", exception);
        }
        try {
            if (backedUp) Files.deleteIfExists(backup);
            for (String oldExtension : new String[]{".jpg", ".png"}) {
                Path oldPhoto = petImageDirectory.resolve("mascota-" + petId + oldExtension);
                if (!oldPhoto.equals(destination)) Files.deleteIfExists(oldPhoto);
            }
        } catch (IOException ignored) {
            // La nueva foto ya quedó guardada; una copia anterior no invalida el guardado.
        } finally {
            try {
                Files.deleteIfExists(staged);
            } catch (IOException ignored) {
                // El archivo temporal no afecta la foto activa.
            }
        }
        deleteLegacyPetPhoto(petId);
        return photoUrl(petId);
    }

    public String photoUrl(Integer petId) {
        return newestPetPhoto(petId) == null ? "" : "/api/mascotas/" + petId + "/foto";
    }

    public PetPhoto readPetPhoto(Integer petId) {
        Path photo = newestPetPhoto(petId);
        if (photo == null) return null;
        String extension = photo.getFileName().toString().endsWith(".png") ? ".png" : ".jpg";
        try {
            return new PetPhoto(Files.readAllBytes(photo), ".png".equals(extension) ? "image/png" : "image/jpeg");
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "No se pudo leer la fotografía de la mascota.", exception);
        }
    }

    private SanitizedImage sanitize(MultipartFile file) {
        String declaredType = file.getContentType();
        byte[] bytes;
        String extension;
        try (ImageInputStream input = ImageIO.createImageInputStream(file.getInputStream())) {
            if (input == null) throw badRequest("El archivo no es una imagen PNG o JPEG válida.");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw badRequest("El archivo no es una imagen PNG o JPEG válida.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                extension = extensionFor(format, declaredType);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_WIDTH || height > MAX_HEIGHT
                        || (long) width * height > MAX_PIXELS) {
                    throw badRequest("La imagen excede las dimensiones permitidas (4096 × 4096 y 12 megapíxeles).");
                }
                BufferedImage decoded = reader.read(0);
                if (decoded == null) throw badRequest("No se pudo decodificar la imagen.");
                bytes = reencode(decoded, format);
            } catch (IOException exception) {
                throw badRequest("El archivo de imagen está dañado o no se puede decodificar.");
            } finally {
                reader.dispose();
            }
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw badRequest("No se pudo leer una imagen PNG o JPEG válida.");
        }
        return new SanitizedImage(bytes, extension);
    }

    private Path newestPetPhoto(Integer petId) {
        Path newest = null;
        for (String extension : new String[]{".jpg", ".png"}) {
            Path candidate = petImageDirectory.resolve("mascota-" + petId + extension);
            try {
                if (Files.isRegularFile(candidate) && (newest == null
                        || Files.getLastModifiedTime(candidate).compareTo(Files.getLastModifiedTime(newest)) > 0)) {
                    newest = candidate;
                }
            } catch (IOException ignored) {
                // La ruta alternativa puede seguir siendo válida.
            }
        }
        return newest;
    }

    private void migrateLegacyPetPhotos() {
        if (!Files.isDirectory(imageDirectory)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(imageDirectory)) {
            for (Path legacy : files) {
                String name = legacy.getFileName().toString();
                if (!name.matches("mascota-[1-9][0-9]*\\.(jpg|png)")) continue;
                int petId = Integer.parseInt(name.substring("mascota-".length(), name.lastIndexOf('.')));
                byte[] oldBytes = Files.readAllBytes(legacy);
                Path current = newestPetPhoto(petId);
                if (current == null) {
                    String extension = name.substring(name.lastIndexOf('.'));
                    current = petImageDirectory.resolve(name);
                    Path staged = petImageDirectory.resolve("migracion-" + UUID.randomUUID() + extension);
                    Files.createDirectories(petImageDirectory);
                    Files.write(staged, oldBytes);
                    try {
                        verifyImage(Files.readAllBytes(staged), extension);
                        move(staged, current);
                    } finally {
                        Files.deleteIfExists(staged);
                    }
                }
                String extension = current.getFileName().toString().endsWith(".png") ? ".png" : ".jpg";
                byte[] newBytes = Files.readAllBytes(current);
                verifyImage(newBytes, extension);
                // Solo borra la copia pública después de verificar que la referencia privada se puede leer.
                Files.delete(legacy);
            }
        } catch (IOException | NumberFormatException exception) {
            throw new IllegalStateException("No se pudo migrar de forma segura una foto pública de mascota.", exception);
        }
    }

    private void validatePrivateDirectory() {
        try {
            Files.createDirectories(petImageDirectory);
            Path privateRealPath = petImageDirectory.toRealPath();
            Path publicRealPath = Files.exists(imageDirectory) ? imageDirectory.toRealPath() : imageDirectory;
            if (privateRealPath.startsWith(publicRealPath)) {
                throw new IllegalArgumentException("Las fotos privadas de mascotas no pueden estar bajo una carpeta pública.");
            }
        } catch (IOException exception) {
            throw new IllegalStateException("No se pudo preparar el directorio privado de fotos de mascotas.", exception);
        }
    }

    private void deleteLegacyPetPhoto(Integer petId) {
        for (String extension : new String[]{".jpg", ".png"}) {
            try {
                Files.deleteIfExists(imageDirectory.resolve("mascota-" + petId + extension));
            } catch (IOException ignored) {
                // El endpoint sirve primero la copia privada; no borrar otras imágenes.
            }
        }
    }

    private static void verifyImage(byte[] bytes, String extension) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null || image.getWidth() < 1 || image.getHeight() < 1
                || image.getWidth() > MAX_WIDTH || image.getHeight() > MAX_HEIGHT
                || (long) image.getWidth() * image.getHeight() > MAX_PIXELS) {
            throw new IOException("La foto privada no se pudo validar.");
        }
        String format = extension.equals(".png") ? "png" : "jpeg";
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("El tipo de foto no coincide con la extensión.");
            ImageReader reader = readers.next();
            try {
                if (!reader.getFormatName().equalsIgnoreCase(format)) {
                    throw new IOException("El tipo de foto no coincide con la extensión.");
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private record SanitizedImage(byte[] bytes, String extension) { }

    public record PetPhoto(byte[] bytes, String contentType) { }

    private static void move(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static byte[] reencode(BufferedImage source, String format) throws IOException {
        BufferedImage image = source;
        if ("jpeg".equals(format) && source.getColorModel().hasAlpha()) {
            image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            try {
                graphics.drawImage(source, 0, 0, null);
            } finally {
                graphics.dispose();
            }
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, format, output)) throw new IOException("No image writer for " + format);
            return output.toByteArray();
        }
    }

    private static String extensionFor(String format, String contentType) {
        if ("png".equals(format) && "image/png".equalsIgnoreCase(contentType)) return ".png";
        if ("jpeg".equals(format) && "image/jpeg".equalsIgnoreCase(contentType)) return ".jpg";
        throw badRequest("El contenido real y el tipo declarado deben ser PNG o JPEG coincidentes.");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
