package com.vitavet.backend.service;

import com.vitavet.backend.model.Servicio;
import com.vitavet.backend.model.Veterinario;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class ServiceCompatibility {
    private static final Map<String, Set<String>> RULES = Map.of(
            "consulta general", Set.of("medicina general"),
            "control preventivo", Set.of("medicina general"),
            "vacunacion", Set.of("medicina general"),
            "desparasitacion", Set.of("medicina general"),
            "consulta dermatologica", Set.of("dermatologia", "dermatologia veterinaria"),
            "cardiologia", Set.of("cardiologia veterinaria")
    );

    public List<Veterinario> compatibleVeterinarians(Servicio service, List<Veterinario> veterinarians) {
        if (service == null || veterinarians == null) return List.of();
        Set<String> specialties = RULES.get(normalize(service.getNombre()));
        if (specialties == null || specialties.isEmpty()) return List.of();
        return veterinarians.stream()
                .filter(vet -> specialties.contains(normalize(vet.getEspecialidad())))
                .toList();
    }

    public boolean isCompatible(Servicio service, Veterinario veterinarian) {
        if (service == null || veterinarian == null) return false;
        Set<String> specialties = RULES.get(normalize(service.getNombre()));
        return specialties != null && specialties.contains(normalize(veterinarian.getEspecialidad()));
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
    }
}
