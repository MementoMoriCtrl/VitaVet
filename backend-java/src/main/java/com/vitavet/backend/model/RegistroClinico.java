package com.vitavet.backend.model;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "historial_clinico")
public class RegistroClinico {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_registro")
    private Integer idRegistro;
    @Column(name = "id_mascota", nullable = false)
    private Integer idMascota;
    @Column(name = "fecha_atencion", nullable = false)
    private LocalDate fechaAtencion;
    @Column(name = "motivo_consulta", nullable = false, length = 160)
    private String motivoConsulta;
    @Column(name = "veterinario", nullable = false, length = 120)
    private String veterinario;
    @Column(name = "evaluacion_general", nullable = false, length = 500)
    private String evaluacionGeneral;
    @Column(name = "observaciones_clinicas", nullable = false, length = 700)
    private String observacionesClinicas;
    @Column(name = "tratamiento_procedimiento", nullable = false, length = 500)
    private String tratamientoProcedimiento;
    @Column(name = "recomendaciones_seguimiento", nullable = false, length = 500)
    private String recomendacionesSeguimiento;
    @Column(name = "es_demostracion", nullable = false)
    private boolean demostracion;

    public Integer getIdRegistro() { return idRegistro; }
    public void setIdRegistro(Integer idRegistro) { this.idRegistro = idRegistro; }
    public Integer getIdMascota() { return idMascota; }
    public void setIdMascota(Integer idMascota) { this.idMascota = idMascota; }
    public LocalDate getFechaAtencion() { return fechaAtencion; }
    public void setFechaAtencion(LocalDate fechaAtencion) { this.fechaAtencion = fechaAtencion; }
    public String getMotivoConsulta() { return motivoConsulta; }
    public void setMotivoConsulta(String motivoConsulta) { this.motivoConsulta = motivoConsulta; }
    public String getVeterinario() { return veterinario; }
    public void setVeterinario(String veterinario) { this.veterinario = veterinario; }
    public String getEvaluacionGeneral() { return evaluacionGeneral; }
    public void setEvaluacionGeneral(String evaluacionGeneral) { this.evaluacionGeneral = evaluacionGeneral; }
    public String getObservacionesClinicas() { return observacionesClinicas; }
    public void setObservacionesClinicas(String observacionesClinicas) { this.observacionesClinicas = observacionesClinicas; }
    public String getTratamientoProcedimiento() { return tratamientoProcedimiento; }
    public void setTratamientoProcedimiento(String tratamientoProcedimiento) { this.tratamientoProcedimiento = tratamientoProcedimiento; }
    public String getRecomendacionesSeguimiento() { return recomendacionesSeguimiento; }
    public void setRecomendacionesSeguimiento(String recomendacionesSeguimiento) { this.recomendacionesSeguimiento = recomendacionesSeguimiento; }
    public boolean isDemostracion() { return demostracion; }
    public void setDemostracion(boolean demostracion) { this.demostracion = demostracion; }
}
