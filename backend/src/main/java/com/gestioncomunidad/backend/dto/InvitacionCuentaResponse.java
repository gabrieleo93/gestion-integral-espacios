package com.gestioncomunidad.backend.dto;
import java.time.LocalDateTime;
public record InvitacionCuentaResponse(String token, String email, String rol, LocalDateTime caducidad) {}
