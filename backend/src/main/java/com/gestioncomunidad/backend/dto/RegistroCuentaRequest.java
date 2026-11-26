package com.gestioncomunidad.backend.dto;

import jakarta.validation.constraints.*;

// Sin rol editable: cada ruta pública fija USUARIO o TECNICO; la invitación fija ADMINISTRADOR.
public record RegistroCuentaRequest(
        @NotBlank @Size(max = 100) String nombre,
        @NotBlank @Size(max = 150) String apellidos,
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Size(min = 12, max = 72) String password,
        @Size(max = 20) String telefono) {}
