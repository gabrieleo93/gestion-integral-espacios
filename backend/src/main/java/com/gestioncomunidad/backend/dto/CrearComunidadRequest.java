package com.gestioncomunidad.backend.dto;
import jakarta.validation.constraints.*;
public record CrearComunidadRequest(
        @NotBlank @Size(max = 150) String nombre,
        @NotBlank @Size(max = 255) String direccion,
        @NotBlank @Size(max = 100) String ciudad,
        @Size(max = 10) String codigoPostal,
        @Size(max = 5000) String descripcion) {}
