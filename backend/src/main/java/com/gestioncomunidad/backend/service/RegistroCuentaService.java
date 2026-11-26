package com.gestioncomunidad.backend.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.gestioncomunidad.backend.dto.*;
import com.gestioncomunidad.backend.entity.*;
import com.gestioncomunidad.backend.exception.*;
import com.gestioncomunidad.backend.repositories.*;

@Service
public class RegistroCuentaService {
    private final UsuarioRepository usuarios;
    private final RolRepository roles;
    private final PasswordEncoder encoder;
    private final JdbcTemplate db;
    private final SecureRandom random = new SecureRandom();

    public RegistroCuentaService(UsuarioRepository usuarios, RolRepository roles, PasswordEncoder encoder, JdbcTemplate db) {
        this.usuarios = usuarios; this.roles = roles; this.encoder = encoder; this.db = db;
    }

    private String email(String email) { return email.strip().toLowerCase(Locale.ROOT); }

    private CuentaResponse crear(RegistroCuentaRequest r, String rol) {
        // BCrypt limita por bytes, no por caracteres; evitar truncamientos de contraseñas Unicode.
        if (r.password().length() < 12 || r.password().getBytes(StandardCharsets.UTF_8).length > 72)
            throw new DatosNoValidosException("La contraseña debe tener al menos 12 caracteres y como máximo 72 bytes UTF-8");
        if (r.nombre().strip().isBlank() || r.apellidos().strip().isBlank())
            throw new DatosNoValidosException("Nombre y apellidos son obligatorios");
        String correo = email(r.email());
        if (usuarios.existsByEmail(correo)) throw new ConflictoException("Ya existe una cuenta con ese correo");
        Usuario u = new Usuario();
        u.setNombre(r.nombre().strip()); u.setApellidos(r.apellidos().strip()); u.setEmail(correo);
        u.setTelefono(r.telefono() == null ? null : r.telefono().strip());
        u.setPasswordHash(encoder.encode(r.password())); u.setEstado(EstadoUsuario.ACTIVO);
        u.setRol(roles.findByNombre(rol).orElseThrow(() -> new IllegalStateException("Falta el rol de la cuenta")));
        try { usuarios.saveAndFlush(u); }
        catch (org.springframework.dao.DataIntegrityViolationException e) {
            // La restricción única sigue protegiendo el correo si dos registros llegan simultáneamente.
            throw new ConflictoException("No se pudo registrar la cuenta; comprueba si el correo ya está registrado");
        }
        return new CuentaResponse(u.getId(), u.getNombre(), u.getApellidos(), u.getEmail(), rol);
    }

    @Transactional
    public CuentaResponse vecino(RegistroCuentaRequest r) {
        // Activar una cuenta no concede pertenencia: deberá solicitarla y obtener aprobación.
        return crear(r, "USUARIO");
    }

    @Transactional
    public CuentaResponse tecnico(RegistroCuentaRequest r) {
        // Alta pública independiente: queda disponible para asignación, sin acceso global a incidencias.
        return crear(r, "TECNICO");
    }

    private Usuario administrador(Integer id) {
        Usuario u = usuarios.findById(id).orElseThrow(() -> new OperacionNoPermitidaException("Cuenta no disponible"));
        if (u.getEstado() != EstadoUsuario.ACTIVO || !"ADMINISTRADOR".equals(u.getRol().getNombre()))
            throw new OperacionNoPermitidaException("Se requiere un administrador activo");
        return u;
    }

    private boolean principal(Integer id) {
        return db.queryForObject("SELECT COUNT(*) FROM administrador_principal WHERE id=1 AND id_usuario=?", Integer.class, id) == 1;
    }

    @Transactional
    public InvitacionCuentaResponse invitar(Integer actorId, InvitarCuentaRequest r) {
        administrador(actorId);
        if (!"ADMINISTRADOR".equals(r.rol()))
            throw new DatosNoValidosException("Rol de invitación no válido");
        if (!principal(actorId))
            throw new OperacionNoPermitidaException("Solo el administrador principal puede invitar administradores");
        String correo = email(r.email());
        if (usuarios.existsByEmail(correo)) throw new ConflictoException("Ya existe una cuenta con ese correo");
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime ahora = LocalDateTime.now(), caducidad = ahora.plusHours(48);
        // El secreto no se almacena ni se registra en logs; solo su hash SHA-256.
        db.update("INSERT INTO invitaciones_cuenta(email,rol,token_hash,id_emisor,fecha_creacion,fecha_caducidad) VALUES (?,?,?,?,?,?)",
                correo, r.rol(), hash(token), actorId, ahora, caducidad);
        return new InvitacionCuentaResponse(token, correo, r.rol(), caducidad);
    }

    private String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    @Transactional
    public CuentaResponse aceptar(AceptarInvitacionRequest r) {
        // Bloquear la invitación hace atómicos su consumo y el alta, incluso con peticiones simultáneas.
        var filas = db.queryForList("SELECT * FROM invitaciones_cuenta WHERE token_hash=? FOR UPDATE", hash(r.token()));
        if (filas.isEmpty()) throw new DatosNoValidosException("Invitación no válida o caducada");
        var f = filas.getFirst();
        // Connector/J entrega DATETIME como LocalDateTime; admitir también Timestamp de otros drivers.
        Object fecha = f.get("fecha_caducidad");
        LocalDateTime caducidad = fecha instanceof LocalDateTime local ? local : ((java.sql.Timestamp) fecha).toLocalDateTime();
        if (f.get("fecha_uso") != null || !caducidad.isAfter(LocalDateTime.now()))
            throw new DatosNoValidosException("Invitación no válida o caducada");
        if (!f.get("email").equals(email(r.cuenta().email())))
            throw new DatosNoValidosException("El correo no coincide con la invitación");
        int emisor = ((Number) f.get("id_emisor")).intValue();
        administrador(emisor);
        String rol = (String) f.get("rol");
        if ("ADMINISTRADOR".equals(rol) && !principal(emisor))
            throw new OperacionNoPermitidaException("La invitación ya no está autorizada");
        CuentaResponse cuenta = crear(r.cuenta(), rol);
        db.update("UPDATE invitaciones_cuenta SET fecha_uso=? WHERE id_invitacion=?", LocalDateTime.now(), f.get("id_invitacion"));
        return cuenta;
    }

    @Transactional
    public void inicializarPrincipal(RegistroCuentaRequest r) {
        // El perfil de arranque no promueve cuentas existentes ni cambia contraseñas al reiniciar.
        var fila = db.queryForMap("SELECT id_usuario FROM administrador_principal WHERE id=1 FOR UPDATE");
        if (fila.get("id_usuario") != null) return;
        CuentaResponse cuenta = crear(r, "ADMINISTRADOR");
        db.update("UPDATE administrador_principal SET id_usuario=? WHERE id=1", cuenta.id());
    }
}
