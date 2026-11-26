package com.gestioncomunidad.backend.controller;

import java.util.List;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.gestioncomunidad.backend.dto.*;
import com.gestioncomunidad.backend.exception.OperacionNoPermitidaException;
import com.gestioncomunidad.backend.repositories.UsuarioRepository;
import com.gestioncomunidad.backend.service.ComunidadService;

@RestController
@RequestMapping("/api/comunidades")
public class ComunidadController {
    private final ComunidadService servicio;
    private final UsuarioRepository usuarios;
    public ComunidadController(ComunidadService servicio, UsuarioRepository usuarios) { this.servicio = servicio; this.usuarios = usuarios; }
    private Integer actor(Authentication auth) {
        return usuarios.findByEmail(auth.getName()).orElseThrow(() -> new OperacionNoPermitidaException("Cuenta no disponible")).getId();
    }
    @PostMapping
    public ResponseEntity<ComunidadResponse> crear(Authentication auth, @Valid @RequestBody CrearComunidadRequest request) {
        ComunidadResponse c = servicio.crear(actor(auth), request);
        return ResponseEntity.status(201).body(c);
    }
    @GetMapping("/mias")
    public List<ComunidadResponse> propias(Authentication auth) { return servicio.propias(actor(auth)); }
}
