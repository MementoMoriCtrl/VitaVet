package com.vitavet.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// Estos campos nunca forman parte de los datos aceptados por el registro público.
@JsonIgnoreProperties({"rol", "perfil", "estado", "idUsuario", "nombreUsuario"})
public record RegistroRequest(String nombre, String apellido, String dni,
        String correo, String telefono, String password) {
    @Override
    public String toString() {
        return "RegistroRequest[datos protegidos]";
    }
}
