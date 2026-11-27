package com.vitavet.backend.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class VeterinarioPhotoStorageTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void storesValidatedPngUnderGeneratedLocalName() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", output);
        MockMultipartFile file = new MockMultipartFile("foto", "profile.png", "image/png", output.toByteArray());

        var response = new VeterinarioPhotoStorage(temporaryDirectory.toString()).store(file);

        assertTrue(response.fotoUrl().startsWith("../assets/images/veterinarios/"));
        assertTrue(response.fotoUrl().endsWith(".png"));
        assertTrue(Files.exists(temporaryDirectory.resolve(Path.of(response.fotoUrl()).getFileName())));
    }

    @Test
    void rejectsUnsupportedImageTypes() {
        MockMultipartFile file = new MockMultipartFile("foto", "profile.gif", "image/gif", new byte[]{1, 2, 3});

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> new VeterinarioPhotoStorage(temporaryDirectory.toString()).store(file));

        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void rejectsInvalidImageBytesEvenWhenMimeClaimsPng() {
        MockMultipartFile file = new MockMultipartFile("foto", "picture.png", "image/png",
                "not an image".getBytes(StandardCharsets.UTF_8));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> new VeterinarioPhotoStorage(temporaryDirectory.toString()).store(file));

        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void rejectsMimeThatDoesNotMatchActualImageFormat() throws Exception {
        byte[] png = encodedImage(2, 2, "png");
        MockMultipartFile file = new MockMultipartFile("foto", "picture.jpg", "image/jpeg", png);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> new VeterinarioPhotoStorage(temporaryDirectory.toString()).store(file));

        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void rejectsImagesLargerThanFiveMegabytes() {
        MockMultipartFile file = new MockMultipartFile("foto", "large.png", "image/png",
                new byte[5 * 1024 * 1024 + 1]);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> new VeterinarioPhotoStorage(temporaryDirectory.toString()).store(file));

        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void rejectsExcessiveImageDimensionsBeforeDecoding() throws Exception {
        MockMultipartFile file = new MockMultipartFile("foto", "wide.png", "image/png",
                encodedImage(4097, 1, "png"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> new VeterinarioPhotoStorage(temporaryDirectory.toString()).store(file));

        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void reencodesImageInsteadOfPreservingTrailingPayload() throws Exception {
        byte[] image = encodedImage(2, 2, "png");
        byte[] marker = "EXECUTABLE-TRAILER-MARKER".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream upload = new ByteArrayOutputStream();
        upload.write(image);
        upload.write(marker);
        MockMultipartFile file = new MockMultipartFile("foto", "mixed.png", "image/png", upload.toByteArray());

        var response = new VeterinarioPhotoStorage(temporaryDirectory.toString()).store(file);
        Path stored = temporaryDirectory.resolve(Path.of(response.fotoUrl()).getFileName());

        assertFalse(new String(Files.readAllBytes(stored), StandardCharsets.ISO_8859_1)
                .contains(new String(marker, StandardCharsets.ISO_8859_1)));
        assertNotNull(ImageIO.read(stored.toFile()));
    }

    @Test
    void replacesOnlyTheRequestedPetPhotoAfterTheNewImageIsStored() throws Exception {
        VeterinarioPhotoStorage storage = newPetStorage();
        byte[] png = encodedImage(2, 2, "png");
        String firstUrl = storage.storePetPhoto(21,
                new MockMultipartFile("foto", "first.png", "image/png", png));
        Path firstPhoto = temporaryDirectory.resolve("private-pets").resolve("mascota-21.png");
        byte[] firstContents = Files.readAllBytes(firstPhoto);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> storage.storePetPhoto(21,
                        new MockMultipartFile("foto", "bad.gif", "image/gif", new byte[]{1, 2, 3})));

        assertEquals(400, error.getStatusCode().value());
        assertEquals(firstUrl, storage.photoUrl(21));
        assertArrayEquals(firstContents, Files.readAllBytes(firstPhoto));
        assertFalse(Files.exists(temporaryDirectory.resolve("private-pets").resolve("mascota-22.png")));
        assertFalse(Files.exists(temporaryDirectory.resolve("public-vets").resolve("mascota-21.png")));
    }

    @Test
    void rejectsWebpAtStorageBoundaryUnlessItHasBeenPreparedAsPngByTheForm() throws Exception {
        VeterinarioPhotoStorage storage = newPetStorage();
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> storage.storePetPhoto(21,
                        new MockMultipartFile("foto", "next.webp", "image/webp",
                                new byte[]{'R', 'I', 'F', 'F', 4, 0, 0, 0, 'W', 'E', 'B', 'P'})));
        assertEquals(400, error.getStatusCode().value());
        assertEquals("", storage.photoUrl(21));
    }

    @Test
    void migratesLegacyPublicPetPhotoOnlyAfterPrivateReferenceIsVerified() throws Exception {
        Path publicDirectory = temporaryDirectory.resolve("public-vets");
        Path privateDirectory = temporaryDirectory.resolve("private-pets");
        Files.createDirectories(publicDirectory);
        byte[] original = encodedImage(2, 2, "png");
        Path legacy = publicDirectory.resolve("mascota-21.png");
        Files.write(legacy, original);

        VeterinarioPhotoStorage storage = new VeterinarioPhotoStorage(
                publicDirectory.toString(), privateDirectory.toString());

        assertFalse(Files.exists(legacy));
        assertArrayEquals(original, Files.readAllBytes(privateDirectory.resolve("mascota-21.png")));
        assertEquals("/api/mascotas/21/foto", storage.photoUrl(21));
        assertArrayEquals(original, storage.readPetPhoto(21).bytes());
    }

    private VeterinarioPhotoStorage newPetStorage() {
        return new VeterinarioPhotoStorage(temporaryDirectory.resolve("public-vets").toString(),
                temporaryDirectory.resolve("private-pets").toString());
    }

    private static byte[] encodedImage(int width, int height, String format) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, output);
        return output.toByteArray();
    }
}
