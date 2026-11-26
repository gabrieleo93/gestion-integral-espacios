package com.gestioncomunidad.backend.dto;
// No expone contraseñas ni sus hashes.
public record CuentaResponse(Integer id, String nombre, String apellidos, String email, String rol) {}
