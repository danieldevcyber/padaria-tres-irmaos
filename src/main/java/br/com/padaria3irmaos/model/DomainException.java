package br.com.padaria3irmaos.model;

/** Apenas mensagens seguras para a interface, sem dados técnicos ou de autenticação. */
public class DomainException extends RuntimeException {
    public DomainException(String message) { super(message); }
    public DomainException(String message, Throwable cause) { super(message, cause); }
    public static void require(boolean ok, String message) {
        if (!ok) throw new DomainException(message);
    }
    public static final class Expired extends DomainException {
        public Expired() { super("Sessão encerrada. Entre novamente."); }
    }
    public static final class Denied extends DomainException {
        public Denied() { super("Seu perfil não permite esta operação."); }
    }
}
