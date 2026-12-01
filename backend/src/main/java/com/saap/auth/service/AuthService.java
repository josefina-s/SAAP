package com.saap.auth.service;

import com.saap.auth.dto.AuthResponse;
import com.saap.auth.dto.LoginRequest;
import com.saap.auth.dto.RegistroRequest;
import com.saap.auth.excepcion.CredencialesInvalidasException;
import com.saap.auth.excepcion.EmailYaRegistradoException;
import com.saap.auth.model.Usuario;
import com.saap.auth.repository.UsuarioRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

// CU-01: registro e inicio de sesion.
@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public AuthResponse registrar(RegistroRequest request) {
        if (usuarioRepository.existsByEmail(request.email())) {
            throw new EmailYaRegistradoException(request.email());
        }
        Usuario usuario = new Usuario(
            request.nombre(),
            request.email(),
            passwordEncoder.encode(request.password())
        );
        Usuario usuarioGuardado = usuarioRepository.save(usuario);
        return generarRespuesta(usuarioGuardado);
    }

    public AuthResponse login(LoginRequest request) {
        Usuario usuario = usuarioRepository.findByEmail(request.email())
            .orElseThrow(CredencialesInvalidasException::new);

        if (!passwordEncoder.matches(request.password(), usuario.getPasswordHash())) {
            throw new CredencialesInvalidasException();
        }
        return generarRespuesta(usuario);
    }

    private AuthResponse generarRespuesta(Usuario usuario) {
        String token = jwtService.generarToken(usuario);
        return new AuthResponse(token, usuario.getId(), usuario.getNombre(), usuario.getEmail());
    }
}
