package com.finance.service;

import com.finance.entity.User;
import com.finance.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The answer set from the Admin Panel (no password) is shown with the account's password, and only with it. */
class SecurityAnswerViewTest {
    private final UserRepository repository = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final UserService service = new UserService(repository, encoder);
    private User user;

    @BeforeEach
    void user() {
        // an account from before the key pair
        user = User.builder().username("admin").passwordHash(encoder.encode("secret1"))
                .role(User.UserRole.values()[0]).status(User.UserStatus.active).build();
        when(repository.findById(1L)).thenReturn(Optional.of(user));
        when(repository.findByUsername("admin")).thenReturn(Optional.of(user));
        when(repository.save(any(User.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void shownAfterLoginAndSet() {
        service.authenticateUser("admin", "secret1");
        service.setSecurityQuestion(1L, "pin", "৩৬৬৬ ab");
        assertEquals("৩৬৬৬ ab", service.revealSecurityAnswer(1L, "secret1"));
        assertNull(service.revealSecurityAnswer(1L, "wrong"));
    }

    @Test
    void withoutLoginTheEyeMakesTheKeyAndSettingAgainShowsIt() {
        service.setSecurityQuestion(1L, "pin", "3666");
        assertNull(service.revealSecurityAnswer(1L, "secret1"));
        service.setSecurityQuestion(1L, "pin", "3666");
        assertEquals("3666", service.revealSecurityAnswer(1L, "secret1"));
    }

    @Test
    void staysViewableAfterPasswordChangeAndReset() {
        service.authenticateUser("admin", "secret1");
        service.setSecurityQuestion(1L, "pin", "3666");
        service.changePassword(1L, "secret1", "secret2");
        assertEquals("3666", service.revealSecurityAnswer(1L, "secret2"));
        service.resetPassword("admin", "secret3", "3666");
        assertEquals("3666", service.revealSecurityAnswer(1L, "secret3"));
    }
}
