package br.com.padaria3irmaos.infra;

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.tukaani.xz.XZInputStream;

import java.io.*;
import java.net.*;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.security.SecureRandom;
import java.sql.*;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/** Cluster privativo da aplicação. Nunca reutiliza nem administra um serviço PostgreSQL do Windows. */
public final class LocalPostgres implements AutoCloseable {
    private final Path home;
    private final Path data;
    private final Path bin;
    private final FileChannel channel;
    private FileLock lock;
    private boolean started;
    private String url;
    private String admin;
    private String runtime;

    private LocalPostgres(Path dir) throws IOException {
        home = Files.createDirectories(dir.toAbsolutePath().normalize());
        data = home.resolve("data");
        bin = home.resolve("pg-18.7/bin");
        channel = FileChannel.open(home.resolve("instance.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    }

    public static LocalPostgres start(Path dir) throws Exception {
        LocalPostgres server = new LocalPostgres(dir);
        try {
            server.lock = server.channel.tryLock();
            if (server.lock == null) throw new IOException("A padaria já está aberta nesta conta do Windows.");
            server.launch();
            return server;
        } catch (Exception e) {
            try { server.close(); } catch (Exception other) { e.addSuppressed(other); }
            throw e;
        }
    }

    private void launch() throws Exception {
        install();
        Path secret = home.resolve("owner.key");
        if (Files.notExists(secret) && Files.notExists(data)) writeKey(secret);
        admin = Files.readString(secret).strip();
        Path key = home.resolve("app.key");
        if (Files.notExists(key) && Files.notExists(data)) writeKey(key);
        runtime = Files.readString(key).strip();
        if (Files.notExists(data)) {
            Path tmp = Files.createTempDirectory(home, "inicializacao-");
            run("initdb", "-D", tmp.toString(), "-U", "padaria_owner", "-E", "UTF8", "--locale=C",
                    "--locale-provider=builtin", "--builtin-locale=C.UTF-8",
                    "--auth=scram-sha-256", "--pwfile=" + secret);
            Files.move(tmp, data);
        }
        if (!Files.readString(data.resolve("PG_VERSION")).strip().equals("18")) {
            throw new IOException("Versão do banco local incompatível. Preserve o diretório de dados.");
        }
        int port;
        try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        url = "jdbc:postgresql://127.0.0.1:" + port + "/padaria";
        // Se o processo Java foi encerrado à força, o servidor privado pode continuar em execução.
        if (Files.exists(data.resolve("postmaster.pid")) && status() == 0) stop();
        run("pg_ctl", "-D", data.toString(), "-l", home.resolve("postgres.log").toString(),
                "-o", "-p " + port + " -h 127.0.0.1 -c timezone=America/Sao_Paulo -c log_min_error_statement=panic",
                "-w", "-t", "45", "start");
        started = true;
        try (Connection c = DriverManager.getConnection("jdbc:postgresql://127.0.0.1:" + port + "/postgres", "padaria_owner", admin);
             Statement s = c.createStatement()) {
            if (!exists(s, "select 1 from pg_roles where rolname='padaria_app'")) {
                if (!runtime.matches("[A-Za-z0-9_-]{43}")) throw new IOException("Chave local inválida.");
                s.execute("create role padaria_app login password '" + runtime + "'");
            }
            if (!exists(s, "select 1 from pg_database where datname='padaria'")) {
                s.execute("create database padaria");
            }
        }
    }

    private static boolean exists(Statement s, String query) throws SQLException {
        try (ResultSet rs = s.executeQuery(query)) { return rs.next(); }
    }

    private static void writeKey(Path path) throws IOException {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        Files.writeString(path, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), StandardOpenOption.CREATE_NEW);
    }

    private void install() throws IOException {
        if (Files.isRegularFile(bin.resolve("pg_ctl.exe"))) return;
        Path tmp = Files.createTempDirectory(home, "instalacao-");
        try (InputStream resource = LocalPostgres.class.getResourceAsStream("/postgres-windows-x86_64.txz")) {
            if (resource == null) throw new IOException("Use Windows x64 ou configure o PostgreSQL externo.");
            try (var tar = new TarArchiveInputStream(new XZInputStream(new BufferedInputStream(resource)))) {
                for (var entry = tar.getNextEntry(); entry != null; entry = tar.getNextEntry()) {
                    Path out = tmp.resolve(entry.getName()).normalize();
                    if (!out.startsWith(tmp) || entry.isLink() || entry.isSymbolicLink()) throw new IOException("Arquivo PostgreSQL inválido.");
                    if (entry.isDirectory()) Files.createDirectories(out);
                    else if (entry.isFile()) {
                        Files.createDirectories(out.getParent());
                        Files.copy(tar, out);
                    }
                }
            }
        }
        // Usa o runtime Visual C++ do próprio JDK quando o Windows ainda tem uma versão antiga.
        for (String file : java.util.List.of("msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll")) {
            Path from = Path.of(System.getProperty("java.home"), "bin", file);
            Path to = tmp.resolve("bin").resolve(file);
            if (Files.isRegularFile(from) && Files.notExists(to)) Files.copy(from, to);
        }
        Files.move(tmp, bin.getParent());
    }

    private int execute(String program, String... args) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(bin.resolve(program + ".exe").toString());
        pb.command().addAll(java.util.List.of(args));
        pb.directory(home.toFile());
        pb.environment().keySet().removeIf(k -> k.startsWith("PG") || k.startsWith("PADARIA_"));
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(home.resolve("startup.log").toFile()));
        Process process = pb.start();
        if (!process.waitFor(program.equals("initdb") ? 300 : 90, TimeUnit.SECONDS)) {
            process.destroy();
            throw new IOException("Tempo esgotado em " + program);
        }
        return process.exitValue();
    }

    private void run(String program, String... args) throws IOException, InterruptedException {
        int code = execute(program, args);
        if (code != 0) throw new IOException("Falha em " + program + " (" + code + "). Consulte " + home.resolve("startup.log"));
    }

    private int status() throws IOException, InterruptedException {
        return execute("pg_ctl", "-D", data.toString(), "status");
    }

    private void stop() throws IOException, InterruptedException {
        run("pg_ctl", "-D", data.toString(), "-m", "fast", "-w", "stop");
    }

    public String url() { return url; }
    public void migrate() { Database.migrate(url, "padaria_owner", admin); }
    public Database database() { return new Database(url, "padaria_app", runtime); }

    @Override public synchronized void close() throws IOException {
        try {
            if (started) {
                stop();
                started = false;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException(ex);
        } finally {
            channel.close();
        }
    }
}
