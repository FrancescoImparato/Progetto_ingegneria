package it.unina.sidequest;

import it.unina.sidequest.config.DataInitializer;
import it.unina.sidequest.model.Role;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=classpath:admin-bootstrap-schema.sql",
    "spring.jpa.properties.hibernate.default_schema=admin_bootstrap_test",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.defer-datasource-initialization=false"
})
@Import(TestcontainersConfiguration.class)
class AdminInitializationIntegrationTest {
    @Autowired DataInitializer initializer;
    @Autowired UserRepository users;
    @Autowired MissionRepository missions;
    @Autowired PasswordEncoder encoder;
    @Autowired ConfigurableEnvironment environment;

    private final String nick = UUID.randomUUID().toString();
    private final String email = nick + "@example.test";
    private final String secret = UUID.randomUUID().toString();
    private final Map<String, Object> properties = new HashMap<>();

    @BeforeAll
    static void noAccountsAtStartup(@Autowired UserRepository users) {
        assertEquals(0, users.count());
    }

    private void configure() {
        properties.put("sidequest.admin.enabled", "true");
        properties.put("sidequest.admin.email", email);
        properties.put("sidequest.admin.nickname", nick);
        properties.put("sidequest.admin.password", secret);
        environment.getPropertySources().addFirst(new MapPropertySource("bootstrapTest", properties));
    }

    @AfterEach
    void restoreEnvironment() {
        environment.getPropertySources().remove("bootstrapTest");
    }

    @Test
    void disabledBootstrapDoesNotCreateAccounts() {
        long before = users.count();
        initializer.run();
        assertEquals(before, users.count());
        assertTrue(users.findByEmail(email).isEmpty());
    }

    @Test
    void configuredAdminIsEncodedAndRepeatedRunsDoNotResetIt() {
        configure();
        initializer.run();
        var admin = users.findByEmail(email).orElseThrow();
        assertEquals(Role.ADMIN, admin.getRole());
        assertTrue(encoder.matches(secret, admin.getPasswordHash()));
        properties.put("sidequest.admin.password", UUID.randomUUID().toString());
        initializer.run();
        var same = users.findByEmail(email).orElseThrow();
        assertEquals(admin.getId(), same.getId());
        assertTrue(admin.getPasswordHash().equals(same.getPasswordHash()));
    }

    @Test
    void existingOrdinaryAccountCannotBecomeAdmin() {
        var user = SyntheticUsers.create(users, Role.USER);
        configure();
        properties.put("sidequest.admin.email", user.getEmail());
        properties.put("sidequest.admin.nickname", user.getNickname());
        assertThrows(IllegalStateException.class, initializer::run);
        var unchanged = users.findById(user.getId()).orElseThrow();
        assertEquals(Role.USER, unchanged.getRole());
        assertTrue(user.getPasswordHash().equals(unchanged.getPasswordHash()));
    }

    @Test
    void existingNicknameCannotBeReassigned() {
        var user = SyntheticUsers.create(users, Role.USER);
        configure();
        properties.put("sidequest.admin.nickname", user.getNickname());
        assertThrows(IllegalStateException.class, initializer::run);
        assertTrue(users.findByEmail(email).isEmpty());
    }

    @Test
    void incompleteOrOversizedConfigurationFailsWithoutWriting() {
        configure();
        properties.remove("sidequest.admin.password");
        assertThrows(IllegalStateException.class, initializer::run);
        properties.put("sidequest.admin.password", secret.repeat(3));
        var error = assertThrows(IllegalStateException.class, initializer::run);
        assertFalse(error.getMessage().contains(secret));
        assertTrue(users.findByEmail(email).isEmpty());
    }

    @Test
    void demoSetupIsAtomicAndRepeatable() {
        configure();
        properties.put("sidequest.demo.enabled", "true");
        assertThrows(IllegalStateException.class, initializer::run);
        assertTrue(users.findByEmail(email).isEmpty());
        String demo = UUID.randomUUID().toString();
        properties.put("sidequest.demo.email", demo + "@example.test");
        properties.put("sidequest.demo.nickname", demo);
        properties.put("sidequest.demo.password", UUID.randomUUID().toString());
        initializer.run();
        initializer.run();
        assertEquals(2, missions.count());
        assertEquals(Role.USER, users.findByEmail(demo + "@example.test").orElseThrow().getRole());
    }
}
