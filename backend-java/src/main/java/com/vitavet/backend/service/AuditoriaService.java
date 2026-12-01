package com.vitavet.backend.service;

import com.vitavet.backend.dto.AuditoriaEstadisticas;
import com.vitavet.backend.dto.AuditoriaResponse;
import com.vitavet.backend.model.Auditoria;
import com.vitavet.backend.model.ResultadoAuditoria;
import com.vitavet.backend.repository.AuditoriaRepository;
import com.vitavet.backend.repository.UsuarioRepository;
import com.vitavet.backend.security.JwtIdentity;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.*;
import java.util.*;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuditoriaService {
    private static final Logger log = LoggerFactory.getLogger(AuditoriaService.class);
    private static final ZoneId ZONA = ZoneId.of("America/Lima");
    private final AuditoriaRepository repository;
    private final EntityManager entityManager;
    private final UsuarioRepository usuarios;
    private final AuditoriaWriter writer;

    public AuditoriaService(AuditoriaRepository repository, EntityManager entityManager, UsuarioRepository usuarios, AuditoriaWriter writer) { this.repository = repository; this.entityManager = entityManager; this.usuarios = usuarios; this.writer = writer; }

    public void registrar(Jwt jwt, String modulo, String accion, String descripcion,
            String entidad, Object idEntidad, ResultadoAuditoria resultado, String ip, String detalles) {
        Integer idUsuario = jwt == null ? null : JwtIdentity.userId(jwt);
        String nombre = jwt == null ? "Sistema" : String.join(" ",
                Objects.toString(jwt.getClaimAsString("nombre"), ""),
                Objects.toString(jwt.getClaimAsString("apellido"), "")).trim();
        registrarInterno(idUsuario, nombre, modulo, accion, descripcion, entidad, idEntidad, resultado, ip, detalles);
    }

    public void registrarUsuario(Integer idUsuario, String nombre, String modulo, String accion, String descripcion,
            String entidad, Object idEntidad, ResultadoAuditoria resultado, String detalles) {
        registrarInterno(idUsuario, nombre, modulo, accion, descripcion, entidad, idEntidad, resultado, null, detalles);
    }

    public void registrarActual(String modulo, String accion, String descripcion, String entidad, Object idEntidad, ResultadoAuditoria resultado) {
        Object principal = SecurityContextHolder.getContext().getAuthentication() == null ? null
                : SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        registrar(principal instanceof Jwt jwt ? jwt : null, modulo, accion, descripcion, entidad, idEntidad, resultado, null, null);
    }

    @Transactional(readOnly = true)
    public String nombreUsuario(Integer id) {
        if (id == null) return "Administrador";
        return usuarios.findById(id).map(u -> u.getNombre() + " " + u.getApellido()).orElse("Usuario " + id);
    }

    private void registrarInterno(Integer idUsuario, String nombre, String modulo, String accion, String descripcion,
            String entidad, Object idEntidad, ResultadoAuditoria resultado, String ip, String detalles) {
        Auditoria a = new Auditoria();
        a.setIdUsuario(idUsuario);
        if ((nombre == null || nombre.isBlank()) && idUsuario != null) {
            nombre = usuarios.findById(idUsuario).map(u -> u.getNombre() + " " + u.getApellido()).orElse(null);
        }
        a.setUsuarioResponsable(nombre == null || nombre.isBlank() ? (a.getIdUsuario() == null ? "Sistema" : "Usuario " + a.getIdUsuario()) : nombre);
        a.setFechaHora(LocalDateTime.now(ZONA));
        a.setModulo(recortar(modulo, 40)); a.setAccion(recortar(accion, 60));
        a.setDescripcion(recortar(descripcion, 255)); a.setEntidad(recortar(entidad, 60));
        a.setIdEntidad(idEntidad == null ? null : recortar(String.valueOf(idEntidad), 80));
        a.setResultado(resultado); a.setIpOrigen(recortar(ip == null ? ipRemota() : ip, 45)); a.setDetalles(recortar(detalles, 500));
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { guardarSinAfectarOperacion(a); }
            });
        } else {
            guardarSinAfectarOperacion(a);
        }
    }

    private void guardarSinAfectarOperacion(Auditoria evento) {
        try { writer.guardar(evento); }
        catch (RuntimeException exception) {
            // Best effort policy: never turn a completed business write into an API failure.
            // The gap is visible in server logs and can be reconciled operationally.
            log.error("No se pudo persistir el evento de auditoría para {} / {}", evento.getModulo(), evento.getAccion(), exception);
        }
    }

    private static String ipRemota() {
        try {
            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes servlet) return servlet.getRequest().getRemoteAddr();
        } catch (RuntimeException ignored) { /* background/system action */ }
        return null;
    }

    @Transactional(readOnly = true)
    public Page<AuditoriaResponse> listar(LocalDate desde, LocalDate hasta, String usuario,
            String modulo, String accion, ResultadoAuditoria resultado, int pagina, int tamano) {
        validarFechas(desde, hasta);
        Pageable pageable = PageRequest.of(Math.max(0, pagina), Math.min(Math.max(1, tamano), 100),
                Sort.by(Sort.Direction.DESC, "fechaHora").and(Sort.by(Sort.Direction.DESC, "idAuditoria")));
        return repository.findAll(filtro(desde, hasta, usuario, modulo, accion, resultado), pageable).map(this::dto);
    }

    @Transactional(readOnly = true)
    public AuditoriaResponse detalle(long id) {
        return repository.findById(id).map(this::dto).orElseThrow(() -> new NoSuchElementException("No se encontró la actividad."));
    }

    @Transactional(readOnly = true)
    public AuditoriaEstadisticas estadisticas(LocalDate desde, LocalDate hasta, String usuario,
            String modulo, String accion, ResultadoAuditoria resultado) {
        validarFechas(desde, hasta);
        Specification<Auditoria> base = filtro(desde, hasta, usuario, modulo, accion, resultado);
        long total = repository.count(base);
        LocalDate hoy = LocalDate.now(ZONA);
        Specification<Auditoria> hoySpec = base.and((root, query, cb) -> cb.and(
                cb.greaterThanOrEqualTo(root.get("fechaHora"), hoy.atStartOfDay()),
                cb.lessThan(root.get("fechaHora"), hoy.plusDays(1).atStartOfDay())));
        long hoyCount = repository.count(hoySpec);
        long usuarios = countDistinctUsers(base);
        long fallidas = resultado == ResultadoAuditoria.EXITOSA ? 0
                : repository.count(base.and((root, query, cb) -> cb.equal(root.get("resultado"), ResultadoAuditoria.FALLIDA)));
        return new AuditoriaEstadisticas(total, hoyCount, usuarios, fallidas);
    }

    @Transactional(readOnly = true)
    public List<AuditoriaResponse> exportar(LocalDate desde, LocalDate hasta, String usuario,
            String modulo, String accion, ResultadoAuditoria resultado) {
        validarFechas(desde, hasta);
        // Hard cap keeps memory bounded for the in-process PDF renderer.
        return repository.findAll(filtro(desde, hasta, usuario, modulo, accion, resultado),
                PageRequest.of(0, 5000, Sort.by(Sort.Direction.DESC, "fechaHora"))).map(this::dto).getContent();
    }

    @Transactional(readOnly = true)
    public long contarExportacion(LocalDate desde, LocalDate hasta, String usuario,
            String modulo, String accion, ResultadoAuditoria resultado) {
        validarFechas(desde, hasta);
        return repository.count(filtro(desde, hasta, usuario, modulo, accion, resultado));
    }

    private Specification<Auditoria> filtro(LocalDate desde, LocalDate hasta, String usuario,
            String modulo, String accion, ResultadoAuditoria resultado) {
        return (root, query, cb) -> {
            validarFiltroTexto(usuario, 120, "usuario", false);
            validarFiltroTexto(modulo, 40, "módulo", true);
            validarFiltroTexto(accion, 60, "acción", true);
            List<Predicate> ps = new ArrayList<>();
            if (desde != null) ps.add(cb.greaterThanOrEqualTo(root.get("fechaHora"), desde.atStartOfDay()));
            if (hasta != null) ps.add(cb.lessThan(root.get("fechaHora"), hasta.plusDays(1).atStartOfDay()));
            if (usuario != null && !usuario.isBlank()) {
                String term = "%" + usuario.trim().toLowerCase(Locale.ROOT) + "%";
                Predicate byName = cb.like(cb.lower(root.get("usuarioResponsable")), term);
                try { ps.add(cb.or(byName, cb.equal(root.get("idUsuario"), Integer.valueOf(usuario.trim())))); }
                catch (NumberFormatException ignored) { ps.add(byName); }
            }
            if (modulo != null && !modulo.isBlank()) ps.add(cb.equal(cb.lower(root.get("modulo")), modulo.trim().toLowerCase(Locale.ROOT)));
            if (accion != null && !accion.isBlank()) ps.add(cb.equal(cb.lower(root.get("accion")), accion.trim().toLowerCase(Locale.ROOT)));
            if (resultado != null) ps.add(cb.equal(root.get("resultado"), resultado));
            return cb.and(ps.toArray(Predicate[]::new));
        };
    }

    private AuditoriaResponse dto(Auditoria a) { return new AuditoriaResponse(a.getIdAuditoria(), a.getIdUsuario(), a.getUsuarioResponsable(), a.getFechaHora(), a.getModulo(), a.getAccion(), a.getDescripcion(), a.getEntidad(), a.getIdEntidad(), a.getResultado(), a.getIpOrigen(), a.getDetalles()); }
    private long countDistinctUsers(Specification<Auditoria> spec) {
        var cb = entityManager.getCriteriaBuilder();
        var query = cb.createQuery(Long.class);
        var root = query.from(Auditoria.class);
        query.select(cb.countDistinct(root.get("idUsuario"))).where(spec.toPredicate(root, query, cb));
        return entityManager.createQuery(query).getSingleResult();
    }
    private static void validarFechas(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) throw new IllegalArgumentException("La fecha inicial no puede superar la fecha final.");
        if (desde != null && hasta != null && hasta.isAfter(desde.plusYears(5))) throw new IllegalArgumentException("El periodo máximo de consulta es de cinco años.");
    }
    private static void validarFiltroTexto(String valor, int max, String campo, boolean identificador) {
        if (valor == null || valor.isBlank()) return;
        String value = valor.trim();
        if (value.length() > max || (identificador && !value.matches("(?i)[a-z_]+")))
            throw new IllegalArgumentException("El filtro de " + campo + " no tiene un formato válido.");
    }
    private static String recortar(String s, int max) { if (s == null) return null; String v = s.replaceAll("[\\r\\n\\t]", " ").trim(); return v.length() <= max ? v : v.substring(0, max); }
}
