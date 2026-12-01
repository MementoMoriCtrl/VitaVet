package com.vitavet.backend.config;

import com.vitavet.backend.model.ResultadoAuditoria;
import com.vitavet.backend.service.AuditoriaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class AuditoriaFallosWebConfig implements WebMvcConfigurer {
    private final AuditoriaService auditoria;
    public AuditoriaFallosWebConfig(AuditoriaService auditoria) { this.auditoria = auditoria; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new FailedWriteInterceptor(auditoria)).addPathPatterns("/api/**");
    }

    private static final class FailedWriteInterceptor implements HandlerInterceptor {
        private final AuditoriaService auditoria;
        private FailedWriteInterceptor(AuditoriaService auditoria) { this.auditoria = auditoria; }

        @Override
        public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                Object handler, Exception exception) {
            String method = request.getMethod();
            if (response.getStatus() < 400 || !(method.equals("POST") || method.equals("PUT")
                    || method.equals("PATCH") || method.equals("DELETE"))) return;
            String path = request.getRequestURI();
            if (path.equals("/api/auth/login") || path.startsWith("/api/auditoria")) return;
            String modulo = modulo(path);
            if (modulo == null) return;
            String[] parts = path.split("/");
            String id = parts.length > 0 && parts[parts.length - 1].matches("\\d{1,20}") ? parts[parts.length - 1] : null;
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            Jwt jwt = auth != null && auth.getPrincipal() instanceof Jwt token ? token : null;
            auditoria.registrar(jwt, modulo, "OPERACION_FALLIDA",
                    "La operación " + method + " no se completó (HTTP " + response.getStatus() + ").",
                    null, id, ResultadoAuditoria.FALLIDA, null, null);
        }

        private static String modulo(String path) {
            if (path.startsWith("/api/auth") || path.startsWith("/api/usuarios")) return "USUARIOS";
            if (path.contains("/historial")) return "HISTORIAL_CLINICO";
            if (path.startsWith("/api/mascotas")) return "MASCOTAS";
            if (path.startsWith("/api/veterinarios")) return "VETERINARIOS";
            if (path.startsWith("/api/servicios")) return "SERVICIOS";
            if (path.startsWith("/api/citas")) return "CITAS";
            if (path.startsWith("/api/pagos")) return "PAGOS";
            return null;
        }
    }
}
