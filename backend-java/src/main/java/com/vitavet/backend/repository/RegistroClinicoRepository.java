package com.vitavet.backend.repository;

import com.vitavet.backend.model.RegistroClinico;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RegistroClinicoRepository extends JpaRepository<RegistroClinico, Integer> {
    List<RegistroClinico> findByIdMascotaOrderByFechaAtencionDescIdRegistroDesc(Integer idMascota);
    java.util.Optional<RegistroClinico> findByIdRegistroAndIdMascota(Integer idRegistro, Integer idMascota);
}
