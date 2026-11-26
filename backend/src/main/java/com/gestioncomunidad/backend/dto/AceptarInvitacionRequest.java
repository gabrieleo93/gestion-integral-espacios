package com.gestioncomunidad.backend.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
public record AceptarInvitacionRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
        @NotNull @Valid RegistroCuentaRequest cuenta) {}
