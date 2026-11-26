package com.gestioncomunidad.backend;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.gestioncomunidad.backend.dto.RegistroCuentaRequest;
import com.gestioncomunidad.backend.service.RegistroCuentaService;

// HTTP y MySQL reales. Solo limpia correos e identificadores exclusivos de cada prueba.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RegistroHttpMysqlTests {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Autowired RegistroCuentaService servicio;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.gestioncomunidad.backend.repositories.UsuarioComunidadRepository pertenencias;
    final ObjectMapper json = new ObjectMapper();
    String tag, password;
    final List<String> correos = new ArrayList<>();
    final List<Integer> comunidades = new ArrayList<>();
    int admin;
    String adminEmail;

    @BeforeEach void preparar() {
        tag = UUID.randomUUID().toString(); password = UUID.randomUUID().toString();
        adminEmail = correo("admin");
        db.update("INSERT INTO usuarios(nombre,apellidos,email,password,estado,id_rol) SELECT 'Admin','Prueba',?,?,'ACTIVO',id_rol FROM roles WHERE nombre='ADMINISTRADOR'", adminEmail, encoder.encode(password));
        admin = db.queryForObject("SELECT id_usuario FROM usuarios WHERE email=?", Integer.class, adminEmail);
    }
    @AfterEach void limpiar() {
        org.mockito.Mockito.reset(pertenencias);
        for (int id : comunidades) {
            db.update("DELETE h FROM historial_pertenencias h JOIN usuarios_comunidades p ON p.id_usuario_comunidad=h.id_usuario_comunidad WHERE p.id_comunidad=?", id);
            db.update("DELETE FROM usuarios_comunidades WHERE id_comunidad=?", id);
            db.update("DELETE FROM comunidades WHERE id_comunidad=?", id);
        }
        for (String correo : correos) {
            db.update("DELETE i FROM invitaciones_cuenta i JOIN usuarios u ON u.id_usuario=i.id_emisor WHERE u.email=?", correo);
            db.update("UPDATE administrador_principal p JOIN usuarios u ON u.id_usuario=p.id_usuario SET p.id_usuario=NULL WHERE u.email=?", correo);
            db.update("DELETE FROM usuarios WHERE email=?", correo);
        }
    }
    String correo(String nombre) { String c = nombre + "-" + tag + "@example.test"; correos.add(c); return c; }
    String cuenta(String email) { return json.writeValueAsString(Map.of("nombre","Prueba","apellidos","Registro","email",email,"password",password)); }
    class Sesion implements AutoCloseable {
        final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        JsonNode csrf;
        Sesion() throws Exception { csrf = json.readTree(call("GET", "/api/csrf", null, false).body()); }
        HttpResponse<String> call(String metodo, String ruta, String body, boolean token) throws Exception {
            var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta)).timeout(Duration.ofSeconds(20));
            if (token) b.header(csrf.get("headerName").asText(), csrf.get("token").asText());
            if (body != null) b.header("Content-Type", "application/json");
            return client.send(b.method(metodo, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        }
        void login(String email) throws Exception {
            String form = "username=" + URLEncoder.encode(email, StandardCharsets.UTF_8) + "&password=" + password + "&" + csrf.get("parameterName").asText() + "=" + URLEncoder.encode(csrf.get("token").asText(), StandardCharsets.UTF_8);
            client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/login")).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(email, json.readTree(call("GET","/api/sesion",null,false).body()).get("email").asText());
            csrf = json.readTree(call("GET", "/api/csrf", null, false).body());
        }
        public void close() { client.close(); }
    }
    void principalDePrueba() {
        // Nunca sustituye al principal real. Los casos de bootstrap requieren una BD de desarrollo sin él.
        Assumptions.assumeTrue(db.update("UPDATE administrador_principal SET id_usuario=? WHERE id=1 AND id_usuario IS NULL", admin) == 1,
                "Hay un principal real configurado: usar una BD de pruebas sin principal para este caso");
    }
    String invitar(Sesion s, String email) throws Exception {
        var r = s.call("POST","/api/invitaciones",json.writeValueAsString(Map.of("email",email,"rol","ADMINISTRADOR")),true);
        assertEquals(201,r.statusCode(),r.body());
        assertEquals("no-store",r.headers().firstValue("Cache-Control").orElseThrow());
        return json.readTree(r.body()).get("token").asText();
    }
    String aceptacion(String token, String email) { return "{\"token\":\""+token+"\",\"cuenta\":"+cuenta(email)+"}"; }
    String comunidad() { return json.writeValueAsString(Map.of("nombre","Comunidad " + tag,"direccion","Calle prueba","ciudad","Madrid")); }

    @Test void registrosPublicosFijanRolYCifranPasswordSinPertenencia() throws Exception {
        for (String tipo : List.of("vecinos","tecnicos")) try (var s = new Sesion()) {
            String email = correo(tipo);
            // Incluso si se añade un rol al JSON, nunca se utiliza para conceder privilegios.
            var body = cuenta(email).replace("}",",\"rol\":\"ADMINISTRADOR\"}");
            var r = s.call("POST","/api/registro/"+tipo,body,true);
            assertEquals(201,r.statusCode(),r.body());
            assertEquals(tipo.equals("vecinos")?"USUARIO":"TECNICO",json.readTree(r.body()).get("rol").asText());
            assertFalse(r.body().contains("password"));
            String hash = db.queryForObject("SELECT password FROM usuarios WHERE email=?",String.class,email);
            assertNotEquals(password,hash); assertTrue(encoder.matches(password,hash));
            assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM usuarios_comunidades p JOIN usuarios u ON u.id_usuario=p.id_usuario WHERE u.email=?",Integer.class,email));
            s.login(email);
            assertEquals(403,s.call("POST","/api/comunidades",comunidad(),true).statusCode());
        }
    }
    @Test void registroValidaCsrfDuplicadosYPassword() throws Exception {
        try(var s = new Sesion()) {
            String email = correo("vecino");
            assertEquals(403,s.call("POST","/api/registro/vecinos",cuenta(email),false).statusCode());
            assertEquals(400,s.call("POST","/api/registro/vecinos",cuenta(email).replace(password,"corta"),true).statusCode());
            assertEquals(400,s.call("POST","/api/registro/vecinos",cuenta(email).replace(password,"á".repeat(40)),true).statusCode());
            assertEquals(201,s.call("POST","/api/registro/vecinos",cuenta(email),true).statusCode());
            assertEquals(409,s.call("POST","/api/registro/tecnicos",cuenta(email.toUpperCase(Locale.ROOT)),true).statusCode());
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM usuarios WHERE email=?",Integer.class,email));
        }
    }
    @Test void soloPrincipalInvitaYNoSeConcedeAccesoGlobal() throws Exception {
        try(var s = new Sesion()) {
            var body = json.writeValueAsString(Map.of("email",correo("invitado"),"rol","ADMINISTRADOR"));
            assertEquals(302,s.call("POST","/api/invitaciones",body,true).statusCode());
            s.login(adminEmail);
            assertEquals(403,s.call("POST","/api/invitaciones",body,true).statusCode());
            principalDePrueba();
            assertEquals(403,s.call("POST","/api/invitaciones",body,false).statusCode());
            assertEquals(400,s.call("POST","/api/invitaciones",body.replace("ADMINISTRADOR","TECNICO"),true).statusCode());
            assertEquals(0,json.readTree(s.call("GET","/api/comunidades/mias",null,false).body()).size());
            db.update("UPDATE usuarios SET estado='INACTIVO' WHERE id_usuario=?",admin);
            assertEquals(403,s.call("POST","/api/invitaciones",body,true).statusCode());
        }
    }
    @Test void invitadoCreaComunidadYApruebaVecino() throws Exception {
        principalDePrueba();
        try(var principal = new Sesion(); var nuevo = new Sesion(); var vecino = new Sesion()) {
            principal.login(adminEmail);
            String email = correo("invitado"), token = invitar(principal,email);
            assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM invitaciones_cuenta WHERE token_hash=?",Integer.class,token));
            var r = nuevo.call("POST","/api/registro/invitaciones/aceptacion",aceptacion(token,email),true);
            assertEquals(201,r.statusCode(),r.body());
            assertEquals("ADMINISTRADOR",json.readTree(r.body()).get("rol").asText());
            nuevo.login(email);
            assertEquals(403,nuevo.call("POST","/api/invitaciones",json.writeValueAsString(Map.of("email",correo("tercero"),"rol","ADMINISTRADOR")),true).statusCode());
            r = nuevo.call("POST","/api/comunidades",comunidad(),true);
            assertEquals(201,r.statusCode(),r.body());
            int id = json.readTree(r.body()).get("id").asInt(); comunidades.add(id);
            assertEquals(1,json.readTree(nuevo.call("GET","/api/comunidades/mias",null,false).body()).size());
            assertEquals(0,json.readTree(principal.call("GET","/api/comunidades/mias",null,false).body()).size());
            String emailVecino = correo("vecino");
            assertEquals(201,vecino.call("POST","/api/registro/vecinos",cuenta(emailVecino),true).statusCode()); vecino.login(emailVecino);
            r = vecino.call("POST","/api/pertenencias/solicitudes","{\"comunidadId\":"+id+",\"motivo\":\"Soy residente\"}",true);
            assertEquals(200,r.statusCode(),r.body()); int pertenencia = json.readTree(r.body()).get("id").asInt();
            r = nuevo.call("POST","/api/pertenencias/"+pertenencia+"/resolucion","{\"aprobar\":true,\"motivo\":\"Residencia comprobada\"}",true);
            assertEquals(204,r.statusCode(),r.body());
            assertEquals("ACTIVO",db.queryForObject("SELECT estado FROM usuarios_comunidades WHERE id_usuario_comunidad=?",String.class,pertenencia));
        }
    }
    @Test void invitacionCaducadaUsadaCorreoDistintoYEmisorInactivo() throws Exception {
        principalDePrueba();
        try(var s = new Sesion(); var anon = new Sesion()) {
            s.login(adminEmail); String email = correo("invitado"), token = invitar(s,email);
            String ruta = "/api/registro/invitaciones/aceptacion";
            assertEquals(400,anon.call("POST",ruta,aceptacion(token,correo("otro")),true).statusCode());
            assertEquals(403,anon.call("POST",ruta,aceptacion(token,email),false).statusCode());
            db.update("UPDATE usuarios SET estado='INACTIVO' WHERE id_usuario=?",admin);
            assertEquals(403,anon.call("POST",ruta,aceptacion(token,email),true).statusCode());
            db.update("UPDATE usuarios SET estado='ACTIVO' WHERE id_usuario=?",admin);
            db.update("UPDATE invitaciones_cuenta SET fecha_caducidad=DATE_SUB(NOW(),INTERVAL 1 DAY) WHERE id_emisor=?",admin);
            assertEquals(400,anon.call("POST",ruta,aceptacion(token,email),true).statusCode());
            token = invitar(s,email);
            assertEquals(201,anon.call("POST",ruta,aceptacion(token,email),true).statusCode());
            assertEquals(400,anon.call("POST",ruta,aceptacion(token,email),true).statusCode());
        }
    }
    @Test void consumoConcurrenteSoloCreaUnaCuenta() throws Exception {
        principalDePrueba();
        try(var s = new Sesion(); var a = new Sesion(); var b = new Sesion(); var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            s.login(adminEmail); String email = correo("invitado"), token = invitar(s,email);
            var inicio = new java.util.concurrent.CountDownLatch(1);
            var uno = pool.submit(() -> { inicio.await(); return a.call("POST","/api/registro/invitaciones/aceptacion",aceptacion(token,email),true).statusCode(); });
            var dos = pool.submit(() -> { inicio.await(); return b.call("POST","/api/registro/invitaciones/aceptacion",aceptacion(token,email),true).statusCode(); });
            inicio.countDown(); var resultados = new ArrayList<>(List.of(uno.get(),dos.get()));
            Collections.sort(resultados); assertEquals(List.of(201,400),resultados);
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM usuarios WHERE email=?",Integer.class,email));
        }
    }
    @Test void comunidadValidaYRevierteSiFallaPertenencia() throws Exception {
        try(var s = new Sesion()) {
            assertEquals(302,s.call("POST","/api/comunidades",comunidad(),true).statusCode()); s.login(adminEmail);
            assertEquals(403,s.call("POST","/api/comunidades",comunidad(),false).statusCode());
            assertEquals(400,s.call("POST","/api/comunidades","{\"nombre\":\" \"}",true).statusCode());
            org.mockito.Mockito.doThrow(new IllegalStateException("Fallo provocado de pertenencia")).when(pertenencias).saveAndFlush(org.mockito.ArgumentMatchers.any());
            assertEquals(500,s.call("POST","/api/comunidades",comunidad(),true).statusCode());
            assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM comunidades WHERE nombre=?",Integer.class,"Comunidad " + tag));
        }
    }
    @Test void bootstrapNoReemplazaPrincipalNiCambiaSuPassword() {
        Assumptions.assumeTrue(db.queryForObject("SELECT COUNT(*) FROM administrador_principal WHERE id=1 AND id_usuario IS NULL",Integer.class)==1);
        String email = correo("principal");
        servicio.inicializarPrincipal(new RegistroCuentaRequest("Principal","Prueba",email,password,null));
        Integer id = db.queryForObject("SELECT id_usuario FROM usuarios WHERE email=?",Integer.class,email);
        assertEquals(id,db.queryForObject("SELECT id_usuario FROM administrador_principal WHERE id=1",Integer.class));
        servicio.inicializarPrincipal(new RegistroCuentaRequest("Otro","Prueba",correo("reemplazo"),password,null));
        assertEquals(id,db.queryForObject("SELECT id_usuario FROM administrador_principal WHERE id=1",Integer.class));
        assertTrue(encoder.matches(password,db.queryForObject("SELECT password FROM usuarios WHERE id_usuario=?",String.class,id)));
    }
}
