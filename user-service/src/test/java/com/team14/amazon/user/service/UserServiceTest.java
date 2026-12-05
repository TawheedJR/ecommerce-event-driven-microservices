package com.team14.amazon.user.service;

import com.team14.amazon.contracts.feign.BillingServiceClient;
import com.team14.amazon.contracts.feign.OrderServiceClient;
import com.team14.amazon.user.dto.LoginRequestDTO;
import com.team14.amazon.user.messaging.publishers.UserEventPublisher;
import com.team14.amazon.user.model.User;
import com.team14.amazon.user.model.UserRole;
import com.team14.amazon.user.model.UserStatus;
import com.team14.amazon.user.observer.EntityObserver;
import com.team14.amazon.user.repository.ShippingAddressRepository;
import com.team14.amazon.user.repository.UserRepository;
import com.team14.amazon.user.repository.mongodb.AuthEventRepository;
import com.team14.amazon.user.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private OrderServiceClient orderServiceClient;
    private UserService userService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        jwtService = mock(JwtService.class);
        orderServiceClient = mock(OrderServiceClient.class);
        userService = new UserService(userRepository, mock(ShippingAddressRepository.class), passwordEncoder,
                jwtService, mock(EntityObserver.class), mock(EntityObserver.class),
                mock(AuthEventRepository.class), mock(StringRedisTemplate.class), orderServiceClient,
                mock(BillingServiceClient.class), mock(UserEventPublisher.class));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static User user(long id, UserRole role, UserStatus status, String phone) {
        User u = new User();
        u.setId(id);
        u.setName("User " + id);
        u.setEmail("user" + id + "@example.com");
        u.setPhone(phone);
        u.setPassword("hash");
        u.setRole(role);
        u.setStatus(status);
        return u;
    }

    private static LoginRequestDTO login(String email) {
        LoginRequestDTO req = new LoginRequestDTO();
        req.setEmail(email);
        req.setPassword("secret");
        return req;
    }

    // ---- login -----------------------------------------------------------------------

    @Test
    void deactivatedUserCannotLogIn() {
        User u = user(1, UserRole.CUSTOMER, UserStatus.DEACTIVATED, "0100");
        when(userRepository.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("secret", "hash")).thenReturn(true);

        assertThatThrownBy(() -> userService.loginUser(login(u.getEmail())))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(jwtService, never()).generateToken(anyString(), anyLong(), anyString());
    }

    @Test
    void activeUserCanLogIn() {
        User u = user(1, UserRole.CUSTOMER, UserStatus.ACTIVE, "0100");
        when(userRepository.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("secret", "hash")).thenReturn(true);
        when(jwtService.generateToken(u.getEmail(), 1L, "CUSTOMER")).thenReturn("token");

        assertThat(userService.loginUser(login(u.getEmail())).getToken()).isEqualTo("token");
    }

    @Test
    void wrongPasswordOnDeactivatedAccountStillSaysInvalidCredentials() {
        User u = user(1, UserRole.CUSTOMER, UserStatus.DEACTIVATED, "0100");
        when(userRepository.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("secret", "hash")).thenReturn(false);

        assertThatThrownBy(() -> userService.loginUser(login(u.getEmail())))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    // ---- update and create -----------------------------------------------------------

    @Test
    void updateDoesNotChangeRoleOrStatusFromTheRequestBody() {
        User existing = user(1, UserRole.CUSTOMER, UserStatus.DEACTIVATED, "0100");
        when(userRepository.findById(1L)).thenReturn(Optional.of(existing));
        User body = user(1, UserRole.ADMIN, UserStatus.ACTIVE, "0100");
        body.setName("New name");

        User saved = userService.updateUser(1L, body).orElseThrow();

        assertThat(saved.getName()).isEqualTo("New name");
        assertThat(saved.getRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(saved.getStatus()).isEqualTo(UserStatus.DEACTIVATED);
    }

    @Test
    void updateWorksForAUserWithoutAPhoneNumber() {
        User existing = user(1, UserRole.CUSTOMER, UserStatus.ACTIVE, null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(userRepository.findByPhone("0100")).thenReturn(Optional.empty());

        User saved = userService.updateUser(1L, user(1, UserRole.CUSTOMER, UserStatus.ACTIVE, "0100")).orElseThrow();

        assertThat(saved.getPhone()).isEqualTo("0100");
    }

    @Test
    void createWithoutPhoneDoesNotLookUpPhoneAndStartsActive() {
        User body = user(0, UserRole.ADMIN, null, null);
        body.setId(null);
        when(userRepository.findByEmail(body.getEmail())).thenReturn(Optional.empty());

        User created = userService.createUser(body);

        verify(userRepository, never()).findByPhone(any());
        assertThat(created.getRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(created.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    // ---- language + minimum orders ---------------------------------------------------

    @Test
    void minOrdersZeroNeedsNoCallToOrderService() {
        List<User> arabic = List.of(user(1, UserRole.CUSTOMER, UserStatus.ACTIVE, "1"),
                user(2, UserRole.CUSTOMER, UserStatus.ACTIVE, "2"));
        when(userRepository.findByPreferredLanguage("ar")).thenReturn(arabic);

        assertThat(userService.findUsersByLanguageAndMinOrders("ar", 0)).hasSize(2);
        verify(orderServiceClient, never()).getDeliveredOrderCounts(any());
        verify(userRepository, never()).findAll();
    }

    @Test
    void minOrdersUsesOneBatchCallAndKeepsUsersAtOrAboveTheMinimum() {
        List<User> arabic = List.of(user(1, UserRole.CUSTOMER, UserStatus.ACTIVE, "1"),
                user(2, UserRole.CUSTOMER, UserStatus.ACTIVE, "2"),
                user(3, UserRole.CUSTOMER, UserStatus.ACTIVE, "3"));
        when(userRepository.findByPreferredLanguage("ar")).thenReturn(arabic);
        when(orderServiceClient.getDeliveredOrderCounts(List.of(1L, 2L, 3L)))
                .thenReturn(Map.of(1L, 5L, 2L, 2L, 3L, 0L));

        List<User> result = userService.findUsersByLanguageAndMinOrders("ar", 2);

        assertThat(result).extracting(User::getId).containsExactly(1L, 2L);
        verify(orderServiceClient, times(1)).getDeliveredOrderCounts(any());
        verify(orderServiceClient, never()).getTotalOrderCount(anyLong());
    }

    @Test
    void negativeMinOrdersIsRejected() {
        assertThatThrownBy(() -> userService.findUsersByLanguageAndMinOrders("ar", -1))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    // ---- not found is 404, not 500 ---------------------------------------------------

    @Test
    void orderSummaryOfUnknownUserIs404() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.getUserOrderSummary(99L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void preferencesOfUnknownUserIs404() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.updateUserPreferences(99L, Map.of("language", "ar")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
