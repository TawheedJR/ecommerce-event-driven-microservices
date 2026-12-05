package com.team14.amazon.user.controller;

import com.team14.amazon.user.config.SecurityConfig;
import com.team14.amazon.user.model.User;
import com.team14.amazon.user.model.UserRole;
import com.team14.amazon.user.model.UserStatus;
import com.team14.amazon.user.repository.UserRepository;
import com.team14.amazon.user.security.JwtAuthenticationFilter;
import com.team14.amazon.user.security.JwtService;
import com.team14.amazon.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks who may call which endpoint. The JWT is mocked: the token text is the email of
 * the caller, and the filter loads that user from the (mocked) repository.
 */
@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
class UserAccessRulesTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private UserService userService;
    @MockitoBean private JwtService jwtService;
    @MockitoBean private UserRepository userRepository;

    private static User user(long id, String email, UserRole role, UserStatus status) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setName(email);
        u.setRole(role);
        u.setStatus(status);
        return u;
    }

    @BeforeEach
    void setUp() {
        when(jwtService.validateToken(anyString())).thenReturn(true);
        when(jwtService.extractEmail(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user(1, "customer@example.com", UserRole.CUSTOMER, UserStatus.ACTIVE)));
        when(userRepository.findByEmail("admin@example.com"))
                .thenReturn(Optional.of(user(2, "admin@example.com", UserRole.ADMIN, UserStatus.ACTIVE)));
        when(userRepository.findByEmail("gone@example.com"))
                .thenReturn(Optional.of(user(3, "gone@example.com", UserRole.CUSTOMER, UserStatus.DEACTIVATED)));
        when(userService.getAllUsers()).thenReturn(List.of());
        when(userService.searchUsers(any(), any(), any())).thenReturn(List.of());
    }

    private static String bearer(String email) {
        return "Bearer " + email;
    }

    @Test
    void customerCannotReadAnotherUser() throws Exception {
        mvc.perform(get("/api/users/2").header("Authorization", bearer("customer@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCannotListAllUsers() throws Exception {
        mvc.perform(get("/api/users").header("Authorization", bearer("customer@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanListAllUsers() throws Exception {
        mvc.perform(get("/api/users").header("Authorization", bearer("admin@example.com")))
                .andExpect(status().isOk());
    }

    @Test
    void customerCannotSearchUsers() throws Exception {
        mvc.perform(get("/api/users/search").param("name", "a")
                        .header("Authorization", bearer("customer@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCannotSearchByPreferences() throws Exception {
        mvc.perform(get("/api/users/preferences/search").param("key", "language").param("value", "ar")
                        .header("Authorization", bearer("customer@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCannotSeeTopBuyersReport() throws Exception {
        mvc.perform(get("/api/users/reports/top-buyers")
                        .param("startDate", "2026-01-01").param("endDate", "2026-12-31").param("limit", "5")
                        .header("Authorization", bearer("customer@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCannotChangeRoles() throws Exception {
        mvc.perform(put("/api/users/1/role").contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}")
                        .header("Authorization", bearer("customer@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void deactivatedUsersTokenIsRejected() throws Exception {
        mvc.perform(get("/api/users/3").header("Authorization", bearer("gone@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanReadAnotherUser() throws Exception {
        mvc.perform(get("/api/users/1").header("Authorization", bearer("admin@example.com")))
                .andExpect(status().isNotFound());
    }

    @Test
    void requestWithoutTokenIsRejected() throws Exception {
        mvc.perform(get("/api/users/1")).andExpect(status().isUnauthorized());
    }
}
