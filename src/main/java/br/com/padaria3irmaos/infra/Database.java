package br.com.padaria3irmaos.infra;

import org.flywaydb.core.Flyway;
import org.postgresql.ds.PGSimpleDataSource;
import java.sql.Connection;
import java.sql.SQLException;

public final class Database {
    private final PGSimpleDataSource source = new PGSimpleDataSource();

    public Database(String url, String user, String password) {
        source.setURL(url);
        source.setUser(user);
        source.setPassword(password);
        source.setConnectTimeout(8);
        source.setSocketTimeout(60);
        source.setCurrentSchema("padaria,pg_catalog");
        source.setApplicationName("Padaria 3 Irmaos");
    }

    public static void migrate(String url, String user, String password) {
        Flyway.configure().dataSource(url, user, password).schemas("padaria")
              .cleanDisabled(true).validateMigrationNaming(true).load().migrate();
    }

    @FunctionalInterface public interface Work<T> {
        T run(Sql sql) throws SQLException;
    }

    public <T> T transaction(Work<T> work) throws SQLException {
        try (Connection c = source.getConnection()) {
            c.setAutoCommit(false);
            try {
                Sql sql = new Sql(c);
                sql.execute("set local timezone = 'America/Sao_Paulo'");
                sql.execute("set local lock_timeout = '6s'");
                sql.execute("set local statement_timeout = '35s'");
                T result = work.run(sql);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException other) { e.addSuppressed(other); }
                throw e;
            }
        }
    }
}
