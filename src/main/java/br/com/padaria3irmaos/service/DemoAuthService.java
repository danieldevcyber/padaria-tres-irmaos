package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.model.Role;
import br.com.padaria3irmaos.model.Session;

/** Autenticação apenas demonstrativa. Substituir por serviço seguro antes de uso real. */
public final class DemoAuthService {
    public boolean signIn(String user, String password) {
        if (user == null || user.isBlank() || password == null || password.isBlank()) return false;
        boolean admin = user.equalsIgnoreCase("admin") && password.equals("admin123");
        boolean operator = user.equalsIgnoreCase("operador") && password.equals("admin123");
        if (admin) Session.signIn("Administrador", Role.ADMINISTRADOR);
        else if (operator) Session.signIn("Operador", Role.OPERADOR);
        return admin || operator;
    }
}
