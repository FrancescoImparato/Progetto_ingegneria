package it.unina.sidequest;

import it.unina.sidequest.model.Role;
import it.unina.sidequest.model.User;
import it.unina.sidequest.repository.UserRepository;

import java.util.UUID;

final class SyntheticUsers {
    private SyntheticUsers() {}

    static User create(UserRepository users, Role role) {
        String name = UUID.randomUUID().toString();
        return users.saveAndFlush(new User(name + "@example.test", UUID.randomUUID().toString(), name, role));
    }
}
