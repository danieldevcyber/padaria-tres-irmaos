package br.com.padaria3irmaos.model;

import java.util.UUID;

public record Account(UUID session, long id, long terminal, String name, Role role, boolean mustChangePassword) {
    public boolean admin() { return role == Role.ADMINISTRADOR; }
}
