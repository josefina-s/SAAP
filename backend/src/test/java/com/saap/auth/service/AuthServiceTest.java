package com.saap.auth.service;

import com.saap.auth.dto.AuthResponse;
import com.saap.auth.dto.LoginRequest;
import com.saap.auth.dto.RegistroRequest;
import com.saap.auth.excepcion.CredencialesInvalidasException;
import com.saap.auth.excepcion.EmailYaRegistradoException;
import com.saap.auth.model.Usuario;
import com.saap.auth.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Tests de CU-01 (registro/login) con el repositorio simulado: no
// dependen de PostgreSQL, por eso corren siempre en "mvn verify".
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final JwtService jwtService = new JwtService("clave-de-pruebas-bien-larga-para-hs256", 60);

    private AuthService crearServicio() {
        return new AuthService(usuarioRepository, passwordEncoder, jwtService);
    }

    @Test
    void registrarUnUsuarioNuevoGeneraUnTokenValido() {
        when(usuarioRepository.existsByEmail("ana@mail.com")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(invocacion -> {
            Usuario usuario = invocacion.getArgument(0);
            return new Usuario(1, usuario.getNombre(), usuario.getEmail(), usuario.getPasswordHash(), usuario.getFechaRegistro());
        });

        AuthService authService = crearServicio();
        AuthResponse respuesta = authService.registrar(new RegistroRequest("Ana", "ana@mail.com", "contraseña123"));

        assertThat(respuesta.token()).isNotBlank();
        assertThat(respuesta.email()).isEqualTo("ana@mail.com");
        verify(usuarioRepository).save(any(Usuario.class));
    }

    @Test
    void registrarConUnCorreoYaRegistradoFalla() {
        when(usuarioRepository.existsByEmail("ana@mail.com")).thenReturn(true);

        AuthService authService = crearServicio();

        assertThatThrownBy(() ->
            authService.registrar(new RegistroRequest("Ana", "ana@mail.com", "contraseña123"))
        ).isInstanceOf(EmailYaRegistradoException.class);
    }

    @Test
    void loginConCredencialesCorrectasDevuelveToken() {
        Usuario usuario = new Usuario(1, "Ana", "ana@mail.com", passwordEncoder.encode("contraseña123"), java.time.LocalDateTime.now());
        when(usuarioRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(usuario));

        AuthService authService = crearServicio();
        AuthResponse respuesta = authService.login(new LoginRequest("ana@mail.com", "contraseña123"));

        assertThat(respuesta.token()).isNotBlank();
    }

    @Test
    void loginConContraseñaIncorrectaFalla() {
        Usuario usuario = new Usuario(1, "Ana", "ana@mail.com", passwordEncoder.encode("contraseña123"), java.time.LocalDateTime.now());
        when(usuarioRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(usuario));

        AuthService authService = crearServicio();

        assertThatThrownBy(() ->
            authService.login(new LoginRequest("ana@mail.com", "otra-contraseña"))
        ).isInstanceOf(CredencialesInvalidasException.class);
    }

    @Test
    void loginConCorreoInexistenteFalla() {
        when(usuarioRepository.findByEmail("nadie@mail.com")).thenReturn(Optional.empty());

        AuthService authService = crearServicio();

        assertThatThrownBy(() ->
            authService.login(new LoginRequest("nadie@mail.com", "cualquiera"))
        ).isInstanceOf(CredencialesInvalidasException.class);
    }
}
