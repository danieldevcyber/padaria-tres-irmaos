package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.infra.Sql;
import br.com.padaria3irmaos.model.*;
import com.password4j.Argon2Function;
import com.password4j.Password;
import com.password4j.types.Argon2;
import java.sql.SQLException;
import java.util.*;

import static br.com.padaria3irmaos.model.DomainException.require;
import static br.com.padaria3irmaos.model.Values.required;

public final class AuthService {
    private static final Argon2Function ARGON = Argon2Function.getInstance(19456, 2, 1, 32, Argon2.ID);
    private static final String DUMMY = hash(UUID.randomUUID().toString());
    private final Access access;
    private final String terminalCode;

    public AuthService(Access access, String terminalCode) {
        this.access = access;
        this.terminalCode = required(terminalCode, 30, "Terminal").toUpperCase(Locale.ROOT);
    }

    private static String hash(String password) {
        require(password != null && !password.isBlank() && password.length() >= 12 && password.length() <= 128,
                "Escolha uma senha de 12 a 128 caracteres.");
        return Password.hash(password).addRandomSalt(16).with(ARGON).getResult();
    }
    private static boolean verify(String password, String stored) {
        return Password.check(password,stored).with(Argon2Function.getInstanceFromHash(stored));
    }
    private static String normalize(String user) {
        return user == null ? "" : user.strip().toLowerCase(Locale.ROOT);
    }
    private static long profile(Sql sql, Role role) throws SQLException {
        Long id = sql.id("select id from perfil where nome=? and ativo", role.name());
        require(id != null, "Perfil indisponível.");
        return id;
    }

    public boolean needsSetup() {
        return access.transaction(sql -> !sql.exists("select 1 from usuario limit 1"));
    }
    public void setup(String name, String password) {
        String encoded = hash(password);
        access.transaction(sql -> {
            sql.one("select pg_advisory_xact_lock(301001)", r -> true);
            require(!sql.exists("select 1 from usuario limit 1"), "O primeiro acesso já foi configurado.");
            long id = sql.id("""
                insert into usuario(nome,login,senha_hash,perfil_id)
                values (?,'admin',?,?) returning id
                """,required(name,150,"Nome"),encoded,profile(sql,Role.ADMINISTRADOR));
            sql.execute("insert into auditoria(usuario_id,modulo,acao,resultado) values (?,'Acesso','PRIMEIRO_ADMIN','SUCESSO')",id);
            return id;
        });
    }
    private record Credentials(long id, String name, Role role, String hash, boolean active,
                               boolean blocked, boolean change) {}

    public Account signIn(String login, String password) {
        require(password != null && !password.isBlank() && password.length() <= 128 && !normalize(login).isBlank(),
                "Informe o usuário e a senha.");
        Account account = access.transaction(sql -> {
            Long terminal = sql.id("select id from terminal where codigo=? and ativo",terminalCode);
            require(terminal != null, "Terminal não cadastrado ou inativo.");
            Credentials c = sql.one("""
                select u.id,u.nome,p.nome,u.senha_hash,u.ativo and p.ativo,
                    u.bloqueado_ate>clock_timestamp(),u.trocar_senha
                from usuario u join perfil p on p.id=u.perfil_id where login=? for update of u
                """, r -> new Credentials(r.getLong(1),r.getString(2),Role.valueOf(r.getString(3)),
                        r.getString(4),r.getBoolean(5),r.getBoolean(6),r.getBoolean(7)), normalize(login));
            boolean matched = verify(password, c == null ? DUMMY : c.hash);
            if (c == null || !c.active || c.blocked || !matched) {
                if (c != null && c.active && !c.blocked) {
                    sql.execute("""
                        update usuario set tentativas_invalidas=tentativas_invalidas+1,
                            bloqueado_ate=case when tentativas_invalidas>=4 then
                            clock_timestamp()+make_interval(mins=>least(15,tentativas_invalidas-3)) end
                        where id=?
                        """,c.id);
                }
                sql.execute("""
                    insert into auditoria(usuario_id,terminal_id,modulo,acao,resultado)
                    values (?,?,'Acesso','LOGIN','NEGADO')
                    """,c==null?null:c.id,terminal);
                return null;
            }
            sql.execute("update usuario set tentativas_invalidas=0,bloqueado_ate=null,ultimo_acesso=clock_timestamp() where id=?",c.id);
            UUID token = sql.one("insert into sessao_usuario(usuario_id,terminal_id) values (?,?) returning id",
                    r -> r.getObject(1,UUID.class),c.id,terminal);
            Account a = new Account(token,c.id,terminal,c.name,c.role,c.change);
            Access.audit(sql,a,"LOGIN","usuario",c.id,null);
            return a;
        });
        require(account != null, "Confira suas credenciais. Após várias tentativas, aguarde antes de tentar novamente.");
        return account;
    }

    public void logout(UUID session) {
        access.transaction(sql -> sql.execute("""
            with fim as (
                update sessao_usuario set encerrada_em=clock_timestamp(), motivo_encerramento='SAIDA'
                where id=? and encerrada_em is null returning id,usuario_id,terminal_id
            ) insert into auditoria(usuario_id,sessao_id,terminal_id,modulo,acao,resultado)
              select usuario_id,id,terminal_id,'Acesso','SAIDA','SUCESSO' from fim
            """,session));
    }

    public void changePassword(UUID session,String current,String next) {
        access.run(session,"SENHA",(sql,a) -> {
            String old = sql.one("select senha_hash from usuario where id=? for update",r->r.getString(1),a.id());
            require(current != null && verify(current,old),"Senha atual incorreta.");
            require(!current.equals(next),"Escolha uma senha diferente da atual.");
            updatePassword(sql,a,a.id(),next,false);
            return null;
        });
    }
    private void updatePassword(Sql sql,Account a,long id,String password,boolean reset) throws SQLException {
        int changed = sql.execute("""
            update usuario set senha_hash=?,senha_alterada_em=clock_timestamp(),trocar_senha=?,
                tentativas_invalidas=0,bloqueado_ate=null,atualizado_por=?,atualizado_em=clock_timestamp(),versao=versao+1
            where id=?
            """,hash(password),reset,a.id(),id);
        require(changed==1,"Usuário inexistente.");
        sql.execute("""
            update sessao_usuario set encerrada_em=clock_timestamp(),motivo_encerramento='ALTERACAO DE SENHA'
            where usuario_id=? and encerrada_em is null and id<>?
            """,id,a.session());
        Access.audit(sql,a,reset?"REDEFINIR_SENHA":"ALTERAR_SENHA","usuario",id,null);
    }
    public void reset(UUID session,long id,String temporary) {
        access.run(session,"USUARIO",(sql,a)->{
            require(a.id()!=id,"Use a opção Minha senha para alterar sua própria senha.");
            updatePassword(sql,a,id,temporary,true);
            return null;
        });
    }

    public record User(long id,String name,String login,Role role,boolean active,long version) {}
    public List<User> users(UUID session) {
        return access.run(session,"USUARIO",(sql,a)->sql.list("""
            select u.id,u.nome,u.login,p.nome,u.ativo,u.versao from usuario u join perfil p on p.id=u.perfil_id order by u.nome
            """,r -> new User(r.getLong(1),r.getString(2),r.getString(3),Role.valueOf(r.getString(4)),r.getBoolean(5),r.getLong(6))));
    }
    public long createUser(UUID session,String name,String user,Role role,String password) {
        return access.run(session,"USUARIO",(sql,a)->{
            String login = normalize(user);
            require(login.matches("[a-z0-9_.-]{3,60}"),"Login de 3 a 60 caracteres. Use letras sem acento, números, ponto, hífen ou sublinhado.");
            long id = sql.id("""
                insert into usuario(nome,login,perfil_id,senha_hash,criado_por,trocar_senha)
                values (?,?,?,?,?,true) returning id
                """,required(name,150,"Nome"),login,profile(sql,role),hash(password),a.id());
            Access.audit(sql,a,"CRIAR_USUARIO","usuario",id,role.name());
            return id;
        });
    }
    public void editUser(UUID session,User user,Role role,boolean active) {
        access.run(session,"USUARIO",(sql,a)->{
            require(user.id()!=a.id(),"Você não pode alterar seu próprio perfil ou situação.");
            sql.one("select pg_advisory_xact_lock(301001)", r -> true);
            require(sql.exists("select 1 from usuario where id=? and ativo",a.id()),"Acesso revogado.");
            require(!sql.exists("select 1 from caixa_sessao where usuario_abertura_id=? and status='ABERTO'",user.id()),
                    "Feche o caixa desse usuário antes de alterar seu acesso.");
            int updated=sql.execute("""
                update usuario set perfil_id=?,ativo=?,versao=versao+1,atualizado_em=clock_timestamp(),atualizado_por=?
                where id=? and versao=?
                """,profile(sql,role),active,a.id(),user.id(),user.version());
            require(updated==1,"Cadastro alterado por outra pessoa. Atualize a tela.");
            require(sql.exists("select 1 from usuario where perfil_id=? and ativo limit 1",profile(sql,Role.ADMINISTRADOR)),
                    "Mantenha ao menos um administrador ativo.");
            sql.execute("""
                update sessao_usuario set encerrada_em=clock_timestamp(),motivo_encerramento='ALTERACAO DE PERFIL'
                where usuario_id=? and encerrada_em is null
                """,user.id());
            Access.log(sql,a,"Usuários","ALTERAR_ACESSO","usuario",user.id(),user.role()+"/"+user.active(),
                    role+"/"+active,null,UUID.randomUUID());
            return null;
        });
    }
}
