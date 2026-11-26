package com.gestioncomunidad.backend.dto;
import jakarta.validation.constraints.*;
public record InvitarCuentaRequest(
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Pattern(regexp = "ADMINISTRADOR") String rol) {}
