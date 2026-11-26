package com.gestioncomunidad.backend.config;

import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import com.gestioncomunidad.backend.dto.RegistroCuentaRequest;
import com.gestioncomunidad.backend.service.RegistroCuentaService;

// Desactivado por defecto: el primer administrador solo se provisiona desde el entorno del servidor.
@Component
@ConditionalOnProperty(name = "app.admin-inicial.habilitado", havingValue = "true")
public class AdministradorInicialConfig implements CommandLineRunner {
    private final RegistroCuentaService servicio;
    private final Validator validator;
    private final RegistroCuentaRequest cuenta;
    public AdministradorInicialConfig(RegistroCuentaService servicio, Validator validator,
            @Value("${ADMIN_INICIAL_NOMBRE}") String nombre,
            @Value("${ADMIN_INICIAL_APELLIDOS}") String apellidos,
            @Value("${ADMIN_INICIAL_EMAIL}") String email,
            @Value("${ADMIN_INICIAL_PASSWORD}") String password) {
        this.servicio = servicio; this.validator = validator;
        this.cuenta = new RegistroCuentaRequest(nombre, apellidos, email, password, null);
    }
    @Override public void run(String... args) {
        // No incluir valores ni errores de validación completos: podrían revelar la contraseña.
        if (!validator.validate(cuenta).isEmpty()) throw new IllegalStateException("Revisa los datos del administrador inicial");
        servicio.inicializarPrincipal(cuenta);
    }
}
