package com.gestioncomunidad.backend.controller;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.gestioncomunidad.backend.dto.*;
import com.gestioncomunidad.backend.exception.OperacionNoPermitidaException;
import com.gestioncomunidad.backend.repositories.UsuarioRepository;
import com.gestioncomunidad.backend.service.RegistroCuentaService;

@RestController
@RequestMapping("/api")
public class RegistroCuentaController {
    private final RegistroCuentaService servicio;
    private final UsuarioRepository usuarios;
    public RegistroCuentaController(RegistroCuentaService servicio, UsuarioRepository usuarios) {
        this.servicio = servicio; this.usuarios = usuarios;
    }
    @PostMapping("/registro/vecinos")
    public ResponseEntity<CuentaResponse> vecino(@Valid @RequestBody RegistroCuentaRequest request) {
        return ResponseEntity.status(201).body(servicio.vecino(request));
    }
    @PostMapping("/invitaciones")
    public ResponseEntity<InvitacionCuentaResponse> invitar(Authentication auth, @Valid @RequestBody InvitarCuentaRequest request) {
        Integer actor = usuarios.findByEmail(auth.getName()).orElseThrow(() -> new OperacionNoPermitidaException("Cuenta no disponible")).getId();
        // La respuesta contiene un secreto de un solo uso; evitar su almacenamiento en cachés.
        return ResponseEntity.status(201).header("Cache-Control", "no-store").body(servicio.invitar(actor, request));
    }
    @PostMapping("/registro/tecnicos")
    public ResponseEntity<CuentaResponse> tecnico(@Valid @RequestBody RegistroCuentaRequest request) {
        return ResponseEntity.status(201).body(servicio.tecnico(request));
    }
    @PostMapping("/registro/invitaciones/aceptacion")
    public ResponseEntity<CuentaResponse> aceptar(@Valid @RequestBody AceptarInvitacionRequest request) {
        return ResponseEntity.status(201).body(servicio.aceptar(request));
    }
}
