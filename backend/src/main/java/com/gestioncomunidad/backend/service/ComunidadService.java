package com.gestioncomunidad.backend.service;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.gestioncomunidad.backend.dto.*;
import com.gestioncomunidad.backend.entity.*;
import com.gestioncomunidad.backend.exception.*;
import com.gestioncomunidad.backend.repositories.*;

@Service
public class ComunidadService {
    private final ComunidadRepository comunidades;
    private final UsuarioRepository usuarios;
    private final UsuarioComunidadRepository pertenencias;
    public ComunidadService(ComunidadRepository comunidades, UsuarioRepository usuarios, UsuarioComunidadRepository pertenencias) {
        this.comunidades = comunidades; this.usuarios = usuarios; this.pertenencias = pertenencias;
    }
    private Usuario administrador(Integer id) {
        Usuario u = usuarios.findById(id).orElseThrow(() -> new OperacionNoPermitidaException("Cuenta no disponible"));
        if (u.getEstado() != EstadoUsuario.ACTIVO || !"ADMINISTRADOR".equals(u.getRol().getNombre()))
            throw new OperacionNoPermitidaException("Solo un administrador activo puede gestionar comunidades");
        return u;
    }
    private ComunidadResponse respuesta(Comunidad c) {
        return new ComunidadResponse(c.getId(), c.getNombre(), c.getDireccion(), c.getCiudad(), c.getCodigoPostal(), c.getDescripcion());
    }
    @Transactional
    public ComunidadResponse crear(Integer actorId, CrearComunidadRequest r) {
        Usuario u = administrador(actorId);
        if (r.nombre().strip().isBlank() || r.direccion().strip().isBlank() || r.ciudad().strip().isBlank())
            throw new DatosNoValidosException("Nombre, dirección y ciudad son obligatorios");
        Comunidad c = new Comunidad(); c.setNombre(r.nombre().strip()); c.setDireccion(r.direccion().strip()); c.setCiudad(r.ciudad().strip());
        c.setCodigoPostal(r.codigoPostal() == null ? null : r.codigoPostal().strip());
        c.setDescripcion(r.descripcion() == null ? null : r.descripcion().strip()); comunidades.saveAndFlush(c);
        // Comunidad y pertenencia se confirman juntas: nunca queda una comunidad sin su administrador creador.
        UsuarioComunidad p = new UsuarioComunidad(); p.setUsuario(u); p.setComunidad(c); p.setEstado(EstadoUsuario.ACTIVO);
        pertenencias.saveAndFlush(p);
        return respuesta(c);
    }
    @Transactional(readOnly = true)
    public List<ComunidadResponse> propias(Integer actorId) {
        administrador(actorId);
        // Ser principal tampoco otorga lectura global de comunidades ajenas.
        return pertenencias.findByUsuario_IdAndEstado(actorId, EstadoUsuario.ACTIVO).stream()
                .map(p -> respuesta(p.getComunidad())).toList();
    }
}
