package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.infra.Sql;
import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.repository.CatalogRepository;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.*;
import static br.com.padaria3irmaos.model.DomainException.require;
import static br.com.padaria3irmaos.model.Values.required;

/** Cancelamento integral. A confirmação externa da devolução ainda é manual. */
public final class CancellationService {
    private final Access access;
    public CancellationService(Access access) { this.access=access; }
    public enum Destination {
        REPOSICAO("Volta ao estoque"), DESCARTE("Descarte"), SEM_RETORNO("Sem retorno");
        private final String label;
        Destination(String label) { this.label=label; }
        @Override public String toString() {return label;}
    }
    public long request(UUID session,long sale,String reason) {
        return access.run(session,"CANCELAR_PEDIR",(sql,a)->{
            SaleService.requireOwner(sql,a,sale);
            String detail=required(reason,500,"Motivo");
            var amount=sql.one("select total from venda where id=? and status='CONCLUIDA' for update",
                    r->r.getBigDecimal(1),sale);
            require(amount!=null,"A venda não pode mais ser cancelada.");
            require(!sql.exists("select 1 from cancelamento where venda_id=? and status<>'REJEITADO'",sale),
                    "Já existe um pedido de cancelamento.");
            UUID op=UUID.randomUUID();
            long id=sql.id("""
                insert into cancelamento(venda_id,solicitado_por,motivo,status,valor,operacao_id,criado_por)
                values (?,?,?,'SOLICITADO',?,?,?) returning id
                """,sale,a.id(),detail,amount,op,a.id());
            Access.log(sql,a,"Vendas","SOLICITAR_CANCELAMENTO","venda",sale,null,id,detail,op);
            return id;
        });
    }
    public void reject(UUID session,long request,String reason) {
        access.run(session,"CANCELAR",(sql,a)->{
            String detail=required(reason,500,"Justificativa");
            int rows=sql.execute("""
                update cancelamento set status='REJEITADO',autorizado_por=?,decidido_em=clock_timestamp(),
                motivo_rejeicao=?,atualizado_por=?,atualizado_em=now(),versao=versao+1 where id=? and status='SOLICITADO'
                """,a.id(),detail,a.id(),request);
            require(rows==1,"Solicitação já decidida ou inexistente.");
            Access.audit(sql,a,"REJEITAR","cancelamento",request,detail);
            return null;
        });
    }
    private record Refund(long sale,BigDecimal total,long payment,long method,long cashMovement,boolean physical,String reason) {}
    public void complete(UUID session,long request,Map<Long,Destination> destinations,boolean refunded) {
        access.run(session,"CANCELAR",(sql,a)->{
            require(refunded,"Confirme a devolução integral ao cliente.");
            var shift=CashService.lock(sql,a,false);
            var refund=sql.one("""
                select v.id,v.total,p.id,f.id,m.id,f.movimenta_gaveta,c.motivo
                from cancelamento c join venda v on v.id=c.venda_id join pagamento p on p.venda_id=v.id
                join forma_pagamento f on f.id=p.forma_pagamento_id join movimento_caixa m on m.pagamento_id=p.id
                where c.id=? and c.status='SOLICITADO' and v.status='CONCLUIDA'
                  and p.tipo='RECEBIMENTO' and p.status='CONFIRMADO' and p.valor=v.total
                for update of c,v
                """,r->new Refund(r.getLong(1),r.getBigDecimal(2),r.getLong(3),r.getLong(4),
                        r.getLong(5),r.getBoolean(6),r.getString(7)),request);
            require(refund!=null,"Venda cancelada ou solicitação já decidida.");
            require(!refund.physical || shift.expected().compareTo(refund.total)>=0,
                    "Dinheiro insuficiente para o estorno neste caixa.");
            UUID op=UUID.randomUUID();
            var rows=SaleService.details(sql,refund.sale);
            require(destinations.size()==rows.size(),"Informe a destinação de todos os itens.");
            for (var row: rows) {
                var dest=destinations.get(row.id());
                require(dest!=null && (row.tracked() || dest!=Destination.REPOSICAO),"Confira a destinação do item "+row.product()+".");
                sql.execute("""
                    insert into cancelamento_item(cancelamento_id,venda_item_id,quantidade,quantidade_reposta,
                        destinacao,motivo,registrado_por,operacao_id) values (?,?,?,?,?,?,?,?)
                    """,request,row.id(),row.amount(),dest==Destination.REPOSICAO?row.amount():BigDecimal.ZERO,
                        dest.name(),refund.reason,a.id(),op);
            }
            restock(sql,a,request,op,refund.reason);
            long payment=sql.id("""
                insert into pagamento(venda_id,forma_pagamento_id,tipo,pagamento_origem_id,valor,status,
                    confirmado_em,operacao_id,criado_por) values (?,?,'ESTORNO',?,?,'CONFIRMADO',clock_timestamp(),?,?) returning id
                """,refund.sale,refund.method,refund.payment,refund.total,op,a.id());
            sql.execute("""
                insert into movimento_caixa(caixa_sessao_id,pagamento_id,tipo,forma_pagamento_id,valor,movimento_origem_id,
                    motivo,registrado_por,operacao_id) values (?,?,'ESTORNO',?,?,?,?,?,?)
                """,shift.id(),payment,refund.method,refund.total,refund.cashMovement,refund.reason,a.id(),op);
            sql.execute("""
                update cancelamento set status='CONCLUIDO',autorizado_por=?,decidido_em=clock_timestamp(),
                    concluido_em=clock_timestamp(),atualizado_por=?,atualizado_em=now(),versao=versao+1 where id=?
                """,a.id(),a.id(),request);
            sql.execute("update venda set status='CANCELADA',atualizado_por=?,atualizado_em=now(),versao=versao+1 where id=?",
                    a.id(),refund.sale);
            Access.log(sql,a,"Vendas","ESTORNO","venda",refund.sale,"CONCLUIDA","CANCELADA",refund.reason,op);
            return null;
        });
    }

    private static void restock(Sql sql,Account a,long request,UUID op,String reason) throws SQLException {
        record Original(long id,long product,long line,BigDecimal amount) {}
        var moves=sql.list("""
            select m.id,m.produto_id,m.venda_item_id,c.quantidade_reposta from cancelamento_item c
            join movimento_estoque m on m.venda_item_id=c.venda_item_id and m.tipo='VENDA'
            where c.cancelamento_id=? and c.quantidade_reposta>0 order by m.produto_id,m.id
            """,r->new Original(r.getLong(1),r.getLong(2),r.getLong(3),r.getBigDecimal(4)),request);
        for (Original m:moves) {
            CatalogRepository.lock(sql,m.product);
            CatalogRepository.move(sql,a,m.product,"ESTORNO_VENDA",m.amount,reason,op,m.line,null,m.id,request);
        }
    }
}
