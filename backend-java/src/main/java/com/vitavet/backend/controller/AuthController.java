package com.vitavet.backend.controller;

import com.vitavet.backend.dto.AuthResponse;
import com.vitavet.backend.dto.LoginRequest;
import com.vitavet.backend.security.AuthService;
import com.vitavet.backend.security.RegistroService;
import com.vitavet.backend.dto.RegistroRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import com.vitavet.backend.service.AuditoriaService;
import com.vitavet.backend.model.ResultadoAuditoria;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin
public class AuthController {

    private final AuthService authService;
    private final RegistroService registroService;
    private final AuditoriaService auditoria;

    public AuthController(AuthService authService, RegistroService registroService, AuditoriaService auditoria) {
        this.authService = authService;
        this.registroService = registroService;
        this.auditoria = auditoria;
    }

    @PostMapping("/registro")
    public ResponseEntity<?> registro(@RequestBody RegistroRequest request) {
        try {
            registroService.registrar(request);
            auditoria.registrarUsuario(null, "Sistema", "USUARIOS", "REGISTRO", "Se registró una cuenta nueva.", "Usuario", null, ResultadoAuditoria.EXITOSA, null);
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(Map.of("message", "Cuenta creada correctamente."));
        } catch (ResponseStatusException exception) {
            return ResponseEntity.status(exception.getStatusCode())
                    .body(Map.of("message", exception.getReason()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        try {
            AuthResponse response = authService.login(request);
            auditoria.registrarUsuario(response.idUsuario(), response.nombre() + " " + response.apellido(), "USUARIOS", "LOGIN_EXITOSO", "Inicio de sesión correcto.", "Usuario", response.idUsuario(), ResultadoAuditoria.EXITOSA, null);
            return ResponseEntity.ok(response);
        } catch (BadCredentialsException exception) {
            auditoria.registrarUsuario(null, "Anónimo", "USUARIOS", "LOGIN_FALLIDO", "Intento de inicio de sesión no válido.", null, null, ResultadoAuditoria.FALLIDA, null);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Correo o contraseña incorrectos"));
        } catch (DisabledException exception) {
            auditoria.registrarUsuario(null, "Anónimo", "USUARIOS", "LOGIN_FALLIDO", "Intento de inicio de sesión en cuenta no activa.", null, null, ResultadoAuditoria.FALLIDA, null);
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", exception.getMessage()));
        }
    }
}
