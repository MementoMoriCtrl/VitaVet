package com.vitavet.backend.repository;

import com.vitavet.backend.model.Cita;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

import com.vitavet.backend.dto.IntervaloCita;

@Repository
public interface CitaRepository extends JpaRepository<Cita, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Cita c WHERE c.idCita = :idCita")
    Optional<Cita> findByIdForUpdate(@Param("idCita") Integer idCita);

    @Query("SELECT c.hora AS horaInicio, s.duracionMinutos AS duracionMinutos " +
            "FROM Cita c, Servicio s WHERE c.idServicio = s.idServicio " +
            "AND c.idVeterinario = :idVeterinario AND c.fecha = :fecha " +
            "AND UPPER(c.estado) = 'PROGRAMADA' " +
            "AND (:idCitaExcluir IS NULL OR c.idCita <> :idCitaExcluir)")
    List<IntervaloCita> findIntervalosProgramados(
            @Param("idVeterinario") Integer idVeterinario,
            @Param("fecha") java.time.LocalDate fecha,
            @Param("idCitaExcluir") Integer idCitaExcluir);

    @Query("SELECT c FROM Cita c, Mascota m WHERE c.idMascota = m.idMascota AND m.idUsuario = :idUsuario")
    List<Cita> findAllByUsuarioId(@Param("idUsuario") Integer idUsuario);

    @Query("SELECT c FROM Cita c, Mascota m WHERE c.idMascota = m.idMascota " +
            "AND c.idCita = :idCita AND m.idUsuario = :idUsuario")
    Optional<Cita> findByIdCitaAndUsuarioId(
            @Param("idCita") Integer idCita,
            @Param("idUsuario") Integer idUsuario);

    @Query("SELECT COUNT(c) > 0 FROM Cita c, Mascota m WHERE c.idMascota = m.idMascota " +
            "AND c.idCita = :idCita AND m.idUsuario = :idUsuario")
    boolean existsByIdCitaAndUsuarioId(
            @Param("idCita") Integer idCita,
            @Param("idUsuario") Integer idUsuario);
}
