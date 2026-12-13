package com.nikhil.banking.auth.service;

import com.nikhil.banking.auth.dto.AuthResponse;
import com.nikhil.banking.auth.dto.LoginRequest;
import com.nikhil.banking.auth.dto.RegisterRequest;
import com.nikhil.banking.auth.entity.Role;
import com.nikhil.banking.auth.entity.User;
import com.nikhil.banking.auth.exception.UserAlreadyExistsException;
import com.nikhil.banking.auth.repository.UserRepository;
import com.nikhil.banking.auth.security.JwtService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByUsername(username)) {
            throw new UserAlreadyExistsException("Username '" + username + "' is already taken");
        }
        if (userRepository.existsByEmail(email)) {
            throw new UserAlreadyExistsException("Email is already registered");
        }

        // Public sign-up always creates customers; admins are never self-registered.
        User user = new User(username, email, passwordEncoder.encode(request.password()), Role.CUSTOMER);
        User saved = userRepository.saveAndFlush(user);

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String username = request.username().trim();

        // Delegates to Spring Security: loads the user and checks the BCrypt hash.
        // Throws BadCredentialsException when the username or password is wrong.
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(username, request.password()));

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));

        return toResponse(user);
    }

    private AuthResponse toResponse(User user) {
        return AuthResponse.bearer(
                jwtService.generateToken(user),
                jwtService.getExpirationSeconds(),
                user.getUsername(),
                user.getRole().name());
    }
}
