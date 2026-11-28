package com.vitavet.backend.repository;

import com.vitavet.backend.model.Pago;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

@Repository
public interface PagoRepository extends JpaRepository<Pago, Integer> {

    Optional<Pago> findByIdCita(Integer idCita);

    List<Pago> findAllByEstadoIgnoreCaseAndFechaVerificacionGreaterThanEqualAndFechaVerificacionLessThan(
            String estado, LocalDateTime inicio, LocalDateTime fin);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Pago p WHERE p.idPago = :idPago")
    Optional<Pago> findByIdForUpdate(@Param("idPago") Integer idPago);

    @Query("SELECT p FROM Pago p, Cita c, Mascota m WHERE p.idCita = c.idCita " +
            "AND c.idMascota = m.idMascota AND m.idUsuario = :idUsuario")
    List<Pago> findAllByUsuarioId(@Param("idUsuario") Integer idUsuario);

    @Query("SELECT p FROM Pago p, Cita c, Mascota m WHERE p.idCita = c.idCita " +
            "AND c.idMascota = m.idMascota AND p.idPago = :idPago AND m.idUsuario = :idUsuario")
    Optional<Pago> findByIdPagoAndUsuarioId(
            @Param("idPago") Integer idPago,
            @Param("idUsuario") Integer idUsuario);

    @Query("SELECT COUNT(p) > 0 FROM Pago p, Cita c, Mascota m WHERE p.idCita = c.idCita " +
            "AND c.idMascota = m.idMascota AND p.idPago = :idPago AND m.idUsuario = :idUsuario")
    boolean existsByIdPagoAndUsuarioId(
            @Param("idPago") Integer idPago,
            @Param("idUsuario") Integer idUsuario);
}
