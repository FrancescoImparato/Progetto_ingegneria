package it.unina.sidequest.config;

import it.unina.sidequest.dto.RegisterRequest;
import it.unina.sidequest.model.*;
import it.unina.sidequest.repository.MissionRepository;
import it.unina.sidequest.repository.UserRepository;
import jakarta.validation.Validator;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Component
public class DataInitializer implements CommandLineRunner {
    private final UserRepository users;
    private final MissionRepository missionRepo;
    private final PasswordEncoder encoder;
    private final Validator validator;
    private final Environment environment;

    public DataInitializer(UserRepository users, MissionRepository missionRepo, PasswordEncoder encoder,
                           Validator validator, Environment environment) {
        this.users = users;
        this.missionRepo = missionRepo;
        this.encoder = encoder;
        this.validator = validator;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!enabled("sidequest.admin")) {
            return;
        }

        User admin = initialAccount("sidequest.admin", Role.ADMIN);
        if (enabled("sidequest.demo") && missionRepo.count() == 0) {
            User demoUser = initialAccount("sidequest.demo", Role.USER);
            seedMissions(admin, demoUser);
        }
    }

    private boolean enabled(String prefix) {
        return "true".equalsIgnoreCase(environment.getProperty(prefix + ".enabled"));
    }

    private User initialAccount(String prefix, Role role) {
        String email = environment.getProperty(prefix + ".email", "").strip();
        String nickname = environment.getProperty(prefix + ".nickname", "").strip();
        String password = environment.getProperty(prefix + ".password", "");

        // Stesse regole del login e della registrazione. BCrypt accetta al massimo 72 byte.
        if (password.length() < 15 || password.getBytes(StandardCharsets.UTF_8).length > 72
                || email.length() > 255 || !validator.validate(new RegisterRequest(email, password, nickname)).isEmpty()) {
            throw new IllegalStateException("Configurazione iniziale incompleta o non valida per " + prefix);
        }

        var existing = users.findByEmail(email);
        if (existing.isPresent()) {
            User account = existing.get();
            if (account.getRole() != role || !account.getNickname().equals(nickname) || !account.isActive()) {
                throw new IllegalStateException("Account iniziale in conflitto con un profilo esistente");
            }
            return account;
        }
        if (users.existsByNickname(nickname)) {
            throw new IllegalStateException("Nickname iniziale già in uso");
        }
        return users.save(new User(email, encoder.encode(password), nickname, role));
    }

    private void seedMissions(User admin, User demoUser) {
        Mission m1 = new Mission(
            "Passeggiata a Castel dell'Ovo",
            "Esplora il lungomare di Napoli e completa una breve sfida fotografica al tramonto.",
            MissionCategory.PHOTOGRAPHY,
            MissionType.ORDINARY,
            null,
            150,
            "Nessun prerequisito richiesto",
            40.8282, 14.2476, "Lungomare Caracciolo, Napoli",
            demoUser
        );
        m1.addObjective("Raggiungi l'ingresso del castello", "Descrivi cosa vedi all'arco d'ingresso", 1, false);
        m1.addObjective("Scatta una foto al panorama", "Carica una breve descrizione o immagine della vista", 2, true);
        m1.publish();
        missionRepo.save(m1);

        Mission m2 = new Mission(
            "L'Enigma di Piazza Plebiscito",
            "Una missione segreta a tempo! Accettala per scoprire le tappe e risolverla in 20 minuti.",
            MissionCategory.ENIGMA,
            MissionType.SECRET_TIMED,
            20,
            300,
            "Solo per utenti con spirito d'osservazione",
            40.8359, 14.2488, "Piazza del Plebiscito, Napoli",
            admin
        );
        m2.addObjective("Conta le colonne del colonnato", "Inserisci il numero corretto nella prova", 1, true);
        m2.addObjective("Trova le due statue equestri", "Indica i nomi dei sovrani rappresentati", 2, true);
        m2.publish();
        missionRepo.save(m2);
    }
}
