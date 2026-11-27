package com.vitavet.backend.service;

import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.model.Veterinario;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServiceCompatibilityTest {
    private final ServiceCompatibility compatibility = new ServiceCompatibility();

    @Test
    void allowsOnlyTheConfiguredServiceSpecialties() {
        assertTrue(compatibility.isCompatible(service("Consulta dermatológica"), vet("Dermatología veterinaria")));
        assertTrue(compatibility.isCompatible(service("Consulta dermatológica"), vet("Dermatología")));
        assertTrue(compatibility.isCompatible(service("Vacunación"), vet("Medicina general")));
        assertTrue(compatibility.isCompatible(service("Cardiología"), vet("Cardiología veterinaria")));
        assertFalse(compatibility.isCompatible(service("Consulta general"), vet("Medicina interna")));
        assertFalse(compatibility.isCompatible(service("Cardiología"), vet("Medicina general")));
        assertTrue(compatibility.compatibleVeterinarians(service("Cardiología"),
                List.of(vet("Medicina general"))).isEmpty());
        assertFalse(compatibility.isCompatible(service("Servicio sin regla"), vet("Medicina general")));
    }

    private static Servicio service(String name) {
        Servicio value = new Servicio();
        value.setNombre(name);
        return value;
    }

    private static Veterinario vet(String specialty) {
        Veterinario value = new Veterinario();
        value.setEspecialidad(specialty);
        return value;
    }
}
