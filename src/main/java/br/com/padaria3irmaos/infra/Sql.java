package br.com.padaria3irmaos.infra;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** Acesso JDBC limitado à conexão da transação atual. */
public final class Sql {
    @FunctionalInterface public interface Mapper<T> {
        T map(ResultSet row) throws SQLException;
    }

    private final Connection connection;
    Sql(Connection connection) { this.connection = connection; }

    private PreparedStatement prepare(String sql, Object... args) throws SQLException {
        PreparedStatement ps = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        } catch (SQLException e) {
            ps.close();
            throw e;
        }
    }

    public int execute(String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql, args)) { return ps.executeUpdate(); }
    }
    public <T> List<T> list(String sql, Mapper<T> map, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql, args); ResultSet rs = ps.executeQuery()) {
            List<T> result = new ArrayList<>();
            while (rs.next()) result.add(map.map(rs));
            return result;
        }
    }
    public <T> T one(String sql, Mapper<T> map, Object... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql, args); ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            T value = map.map(rs);
            if (rs.next()) throw new SQLException("Consulta esperava apenas um resultado.");
            return value;
        }
    }
    public Long id(String sql, Object... args) throws SQLException {
        return one(sql, r -> r.getObject(1, Long.class), args);
    }
    public boolean exists(String sql, Object... args) throws SQLException {
        return Boolean.TRUE.equals(one(sql, r -> true, args));
    }
}
