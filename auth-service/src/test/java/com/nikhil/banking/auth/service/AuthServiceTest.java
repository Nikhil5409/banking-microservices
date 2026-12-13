package com.nikhil.banking.auth.service;

import com.nikhil.banking.auth.dto.AuthResponse;
import com.nikhil.banking.auth.dto.LoginRequest;
import com.nikhil.banking.auth.dto.RegisterRequest;
import com.nikhil.banking.auth.entity.Role;
import com.nikhil.banking.auth.entity.User;
import com.nikhil.banking.auth.exception.UserAlreadyExistsException;
import com.nikhil.banking.auth.repository.UserRepository;
import com.nikhil.banking.auth.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    @Test
    void registerHashesPasswordNormalisesEmailAndCreatesCustomer() {
        when(passwordEncoder.encode("Secret123")).thenReturn("hashed");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtService.generateToken(any(User.class))).thenReturn("jwt");
        when(jwtService.getExpirationSeconds()).thenReturn(900L);

        AuthResponse response = authService.register(
                new RegisterRequest(" nikhil ", "Nikhil@Example.COM", "Secret123"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("nikhil");
        assertThat(saved.getValue().getEmail()).isEqualTo("nikhil@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hashed");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.CUSTOMER);

        assertThat(response.accessToken()).isEqualTo("jwt");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900L);
    }

    @Test
    void registerRejectsTakenUsername() {
        when(userRepository.existsByUsername("nikhil")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("nikhil", "nikhil@example.com", "Secret123")))
                .isInstanceOf(UserAlreadyExistsException.class);

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void registerRejectsTakenEmail() {
        when(userRepository.existsByEmail("nikhil@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("nikhil", "nikhil@example.com", "Secret123")))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void loginReturnsTokenForValidCredentials() {
        User user = new User("nikhil", "nikhil@example.com", "hashed", Role.CUSTOMER);
        when(userRepository.findByUsername("nikhil")).thenReturn(Optional.of(user));
        when(jwtService.generateToken(user)).thenReturn("jwt");

        AuthResponse response = authService.login(new LoginRequest("nikhil", "Secret123"));

        assertThat(response.accessToken()).isEqualTo("jwt");
        assertThat(response.username()).isEqualTo("nikhil");
    }

    @Test
    void loginPropagatesBadCredentials() {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new BadCredentialsException("bad"));

        assertThatThrownBy(() -> authService.login(new LoginRequest("nikhil", "wrong")))
                .isInstanceOf(BadCredentialsException.class);

        verify(jwtService, never()).generateToken(any());
    }
}
