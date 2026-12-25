package com.payflow.service;

import com.payflow.dto.AuthResponse;
import com.payflow.dto.LoginRequest;
import com.payflow.dto.RegisterRequest;
import com.payflow.entity.Role;
import com.payflow.entity.User;
import com.payflow.exception.EmailAlreadyExistsException;
import com.payflow.repository.UserRepository;
import com.payflow.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private WalletService walletService;

    @InjectMocks
    private AuthService authService;

    @Test
    void registerHashesPasswordNormalizesEmailAndAssignsUserRole() {
        RegisterRequest request = new RegisterRequest("  Alice Smith ", "  Alice@Example.COM ", "StrongPass123!");
        when(userRepository.existsByEmailIgnoreCase("alice@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("hashed-password");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", 10L);
            return user;
        });
        when(jwtService.generateToken(10L, "alice@example.com", "USER")).thenReturn("jwt-token");
        when(jwtService.getExpirationMs()).thenReturn(3600_000L);

        AuthResponse response = authService.register(request);

        verify(walletService).createUserWallet(any(User.class));
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User saved = userCaptor.getValue();
        assertThat(saved.getFullName()).isEqualTo("Alice Smith");
        assertThat(saved.getEmail()).isEqualTo("alice@example.com");
        assertThat(saved.getPasswordHash()).isEqualTo("hashed-password");
        assertThat(saved.getRole()).isEqualTo(Role.USER);

        assertThat(response.accessToken()).isEqualTo("jwt-token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.user().id()).isEqualTo(10L);
        assertThat(response.user().role()).isEqualTo("USER");
    }

    @Test
    void registerThrowsConflictWhenEmailAlreadyExists() {
        RegisterRequest request = new RegisterRequest("Bob", "bob@example.com", "StrongPass123!");
        when(userRepository.existsByEmailIgnoreCase("bob@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }

    @Test
    void loginAuthenticatesAndReturnsJwt() {
        User user = new User("Alice", "alice@example.com", "hashed-password", Role.USER);
        ReflectionTestUtils.setField(user, "id", 10L);
        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.of(user));
        when(jwtService.generateToken(10L, "alice@example.com", "USER")).thenReturn("signed-jwt");
        when(jwtService.getExpirationMs()).thenReturn(3600_000L);

        AuthResponse response = authService.login(new LoginRequest("ALICE@example.com", "StrongPass123!"));

        verify(authenticationManager).authenticate(any(UsernamePasswordAuthenticationToken.class));
        assertThat(response.accessToken()).isEqualTo("signed-jwt");
        assertThat(response.user().email()).isEqualTo("alice@example.com");
    }
}
