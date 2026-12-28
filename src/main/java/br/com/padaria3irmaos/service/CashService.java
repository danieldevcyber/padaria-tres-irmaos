package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.infra.Sql;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.UUID;
import static br.com.padaria3irmaos.model.DomainException.require;
import static br.com.padaria3irmaos.model.Values.*;

public final class CashService {
    public record Shift(long id,long user,String operator,String terminal,BigDecimal start,
                        BigDecimal cash,BigDecimal pix,BigDecimal credit,BigDecimal supply,
                        BigDecimal withdrawal,BigDecimal expected) {}
    private final Access access;
    public CashService(Access access) { this.access=access; }

    private static Shift read(Sql sql,long terminal) throws SQLException {
        return sql.one("""
            select id,usuario_abertura_id,operador,terminal,valor_inicial,dinheiro,pix,credito,suprimento,sangria,esperado
            from vw_fechamento_caixa where terminal_id=? and status='ABERTO'
            """,r -> new Shift(r.getLong(1),r.getLong(2),r.getString(3),r.getString(4),
                r.getBigDecimal(5),r.getBigDecimal(6),r.getBigDecimal(7),r.getBigDecimal(8),
                r.getBigDecimal(9),r.getBigDecimal(10),r.getBigDecimal(11)),terminal);
    }
    public Shift current(UUID session) {
        return access.run(session,"CAIXA",(sql,a)->{
            Shift shift=read(sql,a.terminal());
            require(shift==null || a.admin() || a.id()==shift.user(),"Outro usuário está com o caixa aberto neste terminal.");
            return shift;
        });
    }
    static Shift lock(Sql sql,Account actor,boolean own) throws SQLException {
        Long id=sql.id("select id from caixa_sessao where terminal_id=? and status='ABERTO' for update",actor.terminal());
        require(id!=null,"Abra o caixa antes de continuar.");
        Shift shift=read(sql,actor.terminal());
        require(shift!=null && id==shift.id(),"O caixa mudou. Atualize a tela.");
        if (actor.id()!=shift.user() && (own || !actor.admin())) throw new DomainException.Denied();
        return shift;
    }
    public long open(UUID session,BigDecimal start) {
        return access.run(session,"CAIXA",(sql,a)->{
            var amount=decimal(start,2,true);
            require(!sql.exists("select 1 from caixa_sessao where status='ABERTO' and (terminal_id=? or usuario_abertura_id=?) limit 1",
                    a.terminal(),a.id()),"Já existe um caixa aberto para este usuário ou terminal.");
            long id=sql.id("insert into caixa_sessao(terminal_id,usuario_abertura_id,valor_inicial,criado_por) values (?,?,?,?) returning id",
                    a.terminal(),a.id(),amount,a.id());
            Access.log(sql,a,"Caixa","ABERTURA","caixa_sessao",id,null,amount,null,UUID.randomUUID());
            return id;
        });
    }
    public void movement(UUID session,long shiftId,boolean supply,BigDecimal value,String reason) {
        access.run(session,"CAIXA_GERIR",(sql,a)->{
            var shift=lock(sql,a,false);
            require(shift.id()==shiftId,"O turno mudou. Atualize a tela.");
            var amount=decimal(value,2,false);
            require(supply || amount.compareTo(shift.expected())<=0,"Dinheiro insuficiente na gaveta.");
            String detail=required(reason,500,"Justificativa");
            String kind=supply?"SUPRIMENTO":"SANGRIA";
            UUID op=UUID.randomUUID();
            long id=sql.id("""
                insert into movimento_caixa(caixa_sessao_id,tipo,forma_pagamento_id,valor,motivo,registrado_por,operacao_id)
                values (?,?,(select id from forma_pagamento where codigo='DINHEIRO'),?,?,?,?) returning id
                """,shift.id(),kind,amount,detail,a.id(),op);
            Access.log(sql,a,"Caixa",kind,"movimento_caixa",id,null,amount,detail,op);
            return null;
        });
    }
    public BigDecimal close(UUID session,Shift previous,BigDecimal counted,String reason) {
        return access.run(session,"CAIXA",(sql,a)->{
            var shift=lock(sql,a,false);
            require(shift.equals(previous),"Os valores mudaram. Atualize e faça a conferência novamente.");
            require(!sql.exists("select 1 from venda where caixa_sessao_id=? and status in ('EM_EDICAO','PENDENTE_PAGAMENTO') limit 1",
                    shift.id()),"Há uma venda pendente neste caixa.");
            var amount=decimal(counted,2,true);
            var diff=amount.subtract(shift.expected());
            String detail=diff.signum()!=0 || a.id()!=shift.user()?required(reason,500,"Justificativa"):optional(reason);
            sql.execute("""
                update caixa_sessao set status='FECHADO',fechamento_em=clock_timestamp(),usuario_fechamento_id=?,
                    valor_esperado=?,valor_contado=?,justificativa=?,atualizado_por=?,atualizado_em=now(),versao=versao+1
                where id=? and status='ABERTO'
                """,a.id(),shift.expected(),amount,detail,a.id(),shift.id());
            Access.log(sql,a,"Caixa","FECHAMENTO","caixa_sessao",shift.id(),shift.expected(),amount,detail,UUID.randomUUID());
            return diff;
        });
    }
}
