package br.com.padaria3irmaos.model;

public final class Session {
    private static String userName = "Administrador";
    private static Role role = Role.ADMINISTRADOR;
    private Session() { }
    public static String userName() { return userName; }
    public static Role role() { return role; }
    public static boolean isAdmin() { return role == Role.ADMINISTRADOR; }
    public static void signIn(String name, Role selectedRole) { userName = name; role = selectedRole; }
}
