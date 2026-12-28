package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.infra.Sql;
import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.model.Checkout.*;
import br.com.padaria3irmaos.repository.CatalogRepository;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import static br.com.padaria3irmaos.model.DomainException.require;
import static br.com.padaria3irmaos.model.Values.*;

public final class SaleService {
    private final Access access;
    public SaleService(Access access) { this.access=access; }

    public record Summary(long id,long number,LocalDateTime time,String operator,String customer,String methods,
                          BigDecimal total,String status,Long requestId,String requestStatus,String reason) {
        public String state() {
            if ("CANCELADA".equals(status)) return "Cancelada";
            if ("SOLICITADO".equals(requestStatus)) return "Cancelamento solicitado";
            return "Concluída";
        }
    }
    public record Detail(long id,String product,String unit,BigDecimal amount,BigDecimal price,BigDecimal total,boolean tracked) {}
    public record Panel(BigDecimal today,long count,long lowStock,boolean open,List<Summary> recent) {}

    public Result checkout(UUID session, Checkout order) {
        return access.run(session,"VENDER",(sql,actor)->{
            require(order.operation()!=null && !order.lines().isEmpty(),"Adicione um produto para vender.");
            require(order.method()!=null,"Escolha a forma de pagamento.");
            var amount=decimal(order.amount(),2,false);
            var change=order.change();
            if (order.method()!=Method.DINHEIRO) {
                require(order.received()==null && order.confirmed(),"Confirme o recebimento antes de registrar a venda.");
            }
            sql.one("select pg_advisory_xact_lock(?)",r->true,order.operation().getLeastSignificantBits());
            Result prior=sql.one("""
                select v.id,v.numero,v.total,p.troco from venda v join pagamento p on p.venda_id=v.id
                where v.operacao_id=? and v.usuario_id=? and p.tipo='RECEBIMENTO' and p.status='CONFIRMADO'
                """,r -> new Result(r.getLong(1),r.getLong(2),r.getBigDecimal(3),r.getBigDecimal(4)),
                    order.operation(),actor.id());
            if (prior!=null) {
                verifyRetry(sql,prior,order);
                return prior;
            }
            var shift=CashService.lock(sql,actor,true);
            require(order.shift()==shift.id(),"O caixa mudou. Confira o novo turno.");
            if (order.customer()!=null) require(sql.exists("select 1 from cliente where id=? and ativo for share",
                    order.customer()),"Cliente indisponível.");
            Long method=sql.id("select id from forma_pagamento where codigo=? and ativa",order.method().name());
            require(method!=null,"Forma de pagamento inativa.");

            // Bloqueio em ordem de produto e conferência do total, inclusive para pesagens repetidas.
            Map<Long,BigDecimal> quantities=new TreeMap<>();
            for (Line line:order.lines()) quantities.merge(line.product().id(),line.amount(),BigDecimal::add);
            Map<Long,Item> items=new HashMap<>();
            for (var entry:quantities.entrySet()) {
                Item p=CatalogRepository.lock(sql,entry.getKey());
                require(p.active() && p.available() && p.price()!=null,p.name()+" indisponível. Revise o carrinho.");
                if (p.tracked()) require(p.balance().compareTo(entry.getValue())>=0,
                        p.name()+": saldo insuficiente. Disponível "+number(p.balance())+" "+p.unit()+".");
                items.put(p.id(),p);
            }
            BigDecimal recalculated=BigDecimal.ZERO;
            for (Line line:order.lines()) {
                Item p=items.get(line.product().id());
                require(Objects.equals(p.priceId(),line.product().priceId()) && p.price().compareTo(line.product().price())==0
                        && p.unit().equals(line.product().unit()) && p.name().equals(line.product().name()),
                        p.name()+" mudou. Atualize os produtos e revise o carrinho.");
                var lineAmount=total(p.price(),quantity(p.unit(),line.amount(),false));
                require(lineAmount.signum()>0,"O total de cada item deve ser de ao menos um centavo.");
                recalculated=recalculated.add(lineAmount);
            }
            require(amount.compareTo(recalculated)==0,"O valor da venda mudou. Revise o carrinho.");
            Result result=sql.one("""
                insert into venda(caixa_sessao_id,usuario_id,cliente_id,status,subtotal,total,operacao_id,criado_por)
                values (?,?,?,'CONCLUIDA',?,?,?,?) returning id,numero
                """, r->new Result(r.getLong(1),r.getLong(2),amount,change),shift.id(),actor.id(),order.customer(),
                    amount,amount,order.operation(),actor.id());
            int sequence=0;
            for (Line line:order.lines()) {
                Item p=items.get(line.product().id());
                long lineId=sql.id("""
                    insert into venda_item(venda_id,produto_id,produto_preco_id,sequencia,nome_produto,unidade,
                        controla_estoque,quantidade,preco_unitario,valor_total,registrado_por,operacao_id)
                    values (?,?,?,?,?,?,?,?,?,?,?,?) returning id
                    """,result.id(),p.id(),p.priceId(),++sequence,p.name(),p.unit(),p.tracked(),
                        line.amount(),p.price(),line.subtotal(),actor.id(),order.operation());
                if (p.tracked()) CatalogRepository.move(sql,actor,p.id(),"VENDA",line.amount(),
                        null,order.operation(),lineId,null,null,null);
            }
            long payment=sql.id("""
                insert into pagamento(venda_id,forma_pagamento_id,tipo,valor,valor_recebido,troco,status,
                    confirmado_em,operacao_id,criado_por)
                values (?,?,'RECEBIMENTO',?,?,?,'CONFIRMADO',clock_timestamp(),?,?) returning id
                """,result.id(),method,amount,order.received(),change,order.operation(),actor.id());
            sql.execute("""
                insert into movimento_caixa(caixa_sessao_id,pagamento_id,tipo,forma_pagamento_id,valor,registrado_por,operacao_id)
                values (?,?,'VENDA',?,?,?,?)
                """,shift.id(),payment,method,amount,actor.id(),order.operation());
            Access.log(sql,actor,"Vendas","CONCLUIR","venda",result.id(),null,amount,order.method().name(),order.operation());
            return result;
        });
    }

    private static void verifyRetry(Sql sql,Result result,Checkout order) throws SQLException {
        boolean matches=sql.exists("""
            select 1 from venda v join pagamento p on p.venda_id=v.id join forma_pagamento f on f.id=p.forma_pagamento_id
            where v.id=? and v.status='CONCLUIDA' and v.caixa_sessao_id=? and v.cliente_id is not distinct from ?::bigint
                and p.tipo='RECEBIMENTO' and f.codigo=? and p.valor_recebido is not distinct from ?::numeric
            """, result.id(),order.shift(),order.customer(),order.method().name(),order.received());
        var saved=sql.list("select produto_preco_id,quantidade from venda_item where venda_id=? order by sequencia",
                r->Map.entry(r.getLong(1),r.getBigDecimal(2)),result.id());
        var submitted=order.lines().stream().map(l->Map.entry(l.product().priceId(),l.amount())).toList();
        require(matches && saved.equals(submitted) && result.amount().compareTo(order.amount())==0,
                "Esta operação já foi processada com outros dados. Consulte o histórico.");
    }

    public Panel panel(UUID session) {
        return access.run(session,"PAINEL",(sql,a)->{
            List<Summary> recent=history(sql,a,null,null,"",6);
            long low=a.admin()?sql.id("select count(*) from vw_estoque_atual where ativo and reposicao"):0;
            boolean open=sql.exists("select 1 from caixa_sessao where terminal_id=? and status='ABERTO' and (? or usuario_abertura_id=?)",
                    a.terminal(),a.admin(),a.id());
            return sql.one("""
                select coalesce(sum(total),0),count(*) from venda where status='CONCLUIDA'
                and data_venda>=current_date and data_venda<current_date+1 and (? or usuario_id=?)
                """,r->new Panel(r.getBigDecimal(1),r.getLong(2),low,open,recent),a.admin(),a.id());
        });
    }
    public List<Summary> history(UUID session,LocalDate from,LocalDate to,String filter) {
        return access.run(session,"HISTORICO",(sql,a)->history(sql,a,from,to,filter,500));
    }
    private static List<Summary> history(Sql sql,Account a,LocalDate from,LocalDate to,String filter,int limit) throws SQLException {
        require(from==null || to==null || !from.isAfter(to),"Confira o intervalo de datas.");
        return sql.list("""
            select id,numero,data_venda,operador,cliente,formas,total,status,cancelamento_id,cancelamento_status,motivo
            from vw_vendas_resumo where (? or usuario_id=?) and status in ('CONCLUIDA','CANCELADA')
              and data_venda >= coalesce(?::date,'-infinity'::date) and data_venda < coalesce(?::date+1,'infinity'::date)
              and position(lower(?) in lower(concat_ws(' ',numero,operador,cliente,formas)))>0
            order by data_venda desc,id desc limit ?
            """,r->new Summary(r.getLong(1),r.getLong(2),r.getObject(3,OffsetDateTime.class)
                    .atZoneSameInstant(ZoneId.of("America/Sao_Paulo")).toLocalDateTime(),r.getString(4),
                    r.getString(5),r.getString(6),r.getBigDecimal(7),r.getString(8),
                    r.getObject(9,Long.class),r.getString(10),r.getString(11)),
                a.admin(),a.id(),from,to,filter.strip(),limit);
    }

    public List<Detail> items(UUID session,long id) {
        return access.run(session,"HISTORICO",(sql,a)->{
            requireOwner(sql,a,id);
            return details(sql,id);
        });
    }
    static void requireOwner(Sql sql,Account a,long id) throws SQLException {
        if (!sql.exists("select 1 from venda where id=? and (? or usuario_id=?)",id,a.admin(),a.id()))
            throw new DomainException.Denied();
    }
    static List<Detail> details(Sql sql,long id) throws SQLException {
        return sql.list("""
            select id,nome_produto,unidade,quantidade,preco_unitario,valor_total,controla_estoque
            from venda_item where venda_id=? order by sequencia
            """,r->new Detail(r.getLong(1),r.getString(2),r.getString(3),r.getBigDecimal(4),
                r.getBigDecimal(5),r.getBigDecimal(6),r.getBoolean(7)),id);
    }
}
