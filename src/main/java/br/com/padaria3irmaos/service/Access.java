package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.infra.Database;
import br.com.padaria3irmaos.infra.Sql;
import br.com.padaria3irmaos.model.*;
import java.sql.SQLException;
import java.util.UUID;

/** A sessão é obtida de novo no banco em cada transação. Nenhuma decisão confia no perfil da tela. */
public final class Access {
    private final Database db;
    public Access(Database db) { this.db = db; }

    @FunctionalInterface public interface Action<T> {
        T execute(Sql sql, Account actor) throws SQLException;
    }

    public <T> T run(UUID session, String permission, Action<T> action) {
        try {
            return transaction(sql -> {
                Account actor = sql.one("""
                    SELECT s.id,u.id,s.terminal_id,u.nome,p.nome,u.trocar_senha,
                        EXISTS (SELECT FROM perfil_permissao pp JOIN permissao pe ON pe.id=pp.permissao_id
                                 WHERE pp.perfil_id=p.id AND pe.ativa AND pe.codigo=?) permitido
                    FROM sessao_usuario s JOIN usuario u ON u.id=s.usuario_id
                    JOIN perfil p ON p.id=u.perfil_id JOIN terminal t ON t.id=s.terminal_id
                    WHERE s.id=? AND s.encerrada_em IS NULL AND s.expira_em>clock_timestamp()
                      AND u.ativo AND p.ativo AND t.ativo FOR UPDATE OF s
                    """, r -> {
                        if (!r.getBoolean("permitido")) throw new DomainException.Denied();
                        return new Account(session,r.getLong(2),r.getLong(3),r.getString(4),
                                Role.valueOf(r.getString(5)),r.getBoolean(6));
                    },permission,session);
                if (actor == null) throw new DomainException.Expired();
                if (actor.mustChangePassword() && !permission.equals("SENHA")) throw new DomainException.Denied();
                sql.execute("""
                    UPDATE sessao_usuario SET ultimo_uso_em=clock_timestamp(),
                        expira_em=clock_timestamp()+interval '15 minutes' WHERE id=?
                    """,session);
                return action.execute(sql, actor);
            });
        } catch (DomainException e) {
            if (!(e instanceof DomainException.Expired)) {
                try {
                    transaction(sql -> sql.execute("""
                        INSERT INTO auditoria(usuario_id,sessao_id,terminal_id,modulo,acao,resultado)
                        SELECT usuario_id,id,terminal_id,'Operação',?,? FROM sessao_usuario WHERE id=?
                        """, permission, e instanceof DomainException.Denied ? "NEGADO" : "FALHA",session));
                } catch (DomainException ignored) { e.addSuppressed(ignored); }
            }
            throw e;
        }
    }

    <T> T transaction(Database.Work<T> action) {
        try { return db.transaction(action); }
        catch (SQLException ex) {
            String message = switch (String.valueOf(ex.getSQLState())) {
                case "23505" -> "Registro duplicado. Confira o código, documento ou operação e atualize a tela.";
                case "23503" -> "O registro está vinculado a outra operação. Atualize a tela.";
                case "23514", "23502","22003","22001" -> "Confira os campos, os valores e os limites permitidos.";
                case "23P01" -> "Já existe um preço vigente nesse intervalo.";
                case "40P01","40001","55P03" -> "Outra operação está em andamento. Atualize e tente novamente.";
                case "P3101" -> "Estoque insuficiente. Confira o saldo atualizado.";
                case "P3102" -> "Caixa fechado. Confira o caixa antes de continuar.";
                case "P3103","P3104" -> "Operação inconsistente. Nenhuma alteração foi confirmada.";
                default -> "Não foi possível confirmar a operação. Verifique a conexão e consulte o histórico antes de repetir.";
            };
            System.err.println("PostgreSQL: " + ex.getSQLState());
            throw new DomainException(message, ex);
        }
    }

    static void log(Sql sql, Account actor, String module, String action, String entity, long id,
                    Object before, Object after, String reason, UUID operation) throws SQLException {
        sql.execute("""
            INSERT INTO auditoria(usuario_id,sessao_id,terminal_id,modulo,acao,entidade,entidade_id,
                dados_anteriores,dados_posteriores,motivo,resultado,operacao_id)
            VALUES (?,?,?,?,?,?,?,to_jsonb(?::text),to_jsonb(?::text),?,'SUCESSO',?)
            """,actor.id(),actor.session(),actor.terminal(),module,action,entity,String.valueOf(id),
                before == null ? null : before.toString(),after == null ? null : after.toString(),reason,operation);
    }
    static void audit(Sql sql,Account actor,String action,String entity,long id,String reason) throws SQLException {
        log(sql,actor,entity,action,entity,id,null,null,reason,UUID.randomUUID());
    }
    static void admin(Account account) {
        if (!account.admin()) throw new DomainException.Denied();
    }
}
