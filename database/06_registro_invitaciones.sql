USE gestion_espacios;

-- Separar al administrador principal evita conceder invitaciones administrativas
-- a todos los administradores de comunidades. La fila fija serializa el arranque inicial.
CREATE TABLE administrador_principal (
    id TINYINT PRIMARY KEY,
    id_usuario INT UNIQUE NULL,
    CONSTRAINT chk_principal_unico CHECK (id = 1),
    CONSTRAINT fk_principal_usuario FOREIGN KEY (id_usuario) REFERENCES usuarios(id_usuario)
);
INSERT INTO administrador_principal(id, id_usuario) VALUES (1, NULL);

-- Solo se almacena el resumen del secreto; la invitación original se entrega una vez.
CREATE TABLE invitaciones_cuenta (
    id_invitacion INT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(150) NOT NULL,
    rol VARCHAR(50) NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    id_emisor INT NOT NULL,
    fecha_creacion DATETIME(6) NOT NULL,
    fecha_caducidad DATETIME(6) NOT NULL,
    fecha_uso DATETIME(6) NULL,
    CONSTRAINT chk_rol_invitado CHECK (rol IN ('ADMINISTRADOR', 'TECNICO')),
    CONSTRAINT fk_invitacion_emisor FOREIGN KEY (id_emisor) REFERENCES usuarios(id_usuario)
);
