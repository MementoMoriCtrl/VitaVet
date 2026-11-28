package com.vitavet.backend.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

class PagoComprobanteStorageTest {
    @TempDir Path directory;

    @Test
    void storesSanitizedImageUnderOpaqueReferenceOutsidePublicAssets() throws Exception {
        PagoComprobanteStorage storage = new PagoComprobanteStorage(directory.toString(), "", "");
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", content);
        var stored = storage.store(new MockMultipartFile("comprobante", "../../cliente.png", "image/png", content.toByteArray()));
        assertTrue(stored.reference().matches("^[a-f0-9-]{36}\\.png$"));
        assertEquals("image/png", storage.read(stored.reference()).contentType());
        assertTrue(directory.resolve(stored.reference()).normalize().startsWith(directory));
        assertNull(storage.read("../../cliente.png"));
    }

    @Test
    void rejectsInvalidTypesAndFilesOverFiveMegabytes() {
        PagoComprobanteStorage storage = new PagoComprobanteStorage(directory.toString(), "", "");
        assertThrows(ResponseStatusException.class, () -> storage.store(
                new MockMultipartFile("comprobante", "comprobante.gif", "image/gif", new byte[]{1, 2, 3})));
        assertThrows(ResponseStatusException.class, () -> storage.store(
                new MockMultipartFile("comprobante", "grande.png", "image/png", new byte[5 * 1024 * 1024 + 1])));
    }

    @Test
    void refusesPublicAssetDirectories() {
        assertThrows(IllegalStateException.class, () -> new PagoComprobanteStorage(
                directory.resolve("assets").toString(), "", ""));
    }

    @Test
    void acceptsValidImageAtFiveMegabytes() throws Exception {
        PagoComprobanteStorage storage = new PagoComprobanteStorage(directory.resolve("private").toString(), "", "");
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", png);
        byte[] exactlyFiveMb = Arrays.copyOf(png.toByteArray(), 5 * 1024 * 1024);
        var stored = storage.store(new MockMultipartFile("comprobante", "limite.png", "image/png", exactlyFiveMb));
        assertEquals("image/png", stored.contentType());
    }

    @Test
    void rejectsConfiguredDirectoryThroughSymlinkToPublic() throws Exception {
        Path publicTarget = directory.resolve("public-target");
        Files.createDirectories(publicTarget);
        Path link = directory.resolve("private-link");
        try {
            Files.createSymbolicLink(link, publicTarget);
        } catch (UnsupportedOperationException | java.io.IOException | SecurityException exception) {
            Assumptions.assumeTrue(false, "The system does not allow symlink creation in this run.");
        }
        assertThrows(IllegalStateException.class,
                () -> new PagoComprobanteStorage(link.resolve("receipts").toString(), "", ""));
    }
}
