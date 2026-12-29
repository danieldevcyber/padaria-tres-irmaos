package br.com.padaria3irmaos.repository;

import br.com.padaria3irmaos.infra.Sql;
import br.com.padaria3irmaos.service.ReportService.Filter;
import br.com.padaria3irmaos.service.ReportService.Report;
import br.com.padaria3irmaos.service.ReportService.Request;

import java.sql.SQLException;
import java.util.*;

/** Mesma projeção e ordem de colunas para o TableView e o JRMapCollectionDataSource. */
public final class ReportRepository {
    private ReportRepository() {}

    private record Source(String columns, String from, String date, String group, String order) {
        Source(String columns, String from, String date, String order) {
            this(columns, from, date, "", order);
        }
    }

    private static Source source(Report report) {
        return switch (report) {
            case SALES -> new Source("data_venda as data, numero, operador, formas as forma, total, status as situacao",
                    "vw_vendas_resumo where status in ('CONCLUIDA','CANCELADA')", "data_venda", "data desc, numero desc");
            case STAFF -> new Source("""
                    u.nome as operador, count(*) filter (where p.tipo='RECEBIMENTO') as vendas,
                    sum(p.valor_liquido) as liquido
                    """, """
                    vw_pagamentos_resumo p join venda v on v.id=p.venda_id join usuario u on u.id=v.usuario_id
                    where true
                    """, "p.confirmado_em", "group by u.id", "liquido desc, operador");
            case ITEMS, BEST -> new Source("""
                    nome_produto as produto, unidade, sum(quantidade) as quantidade, sum(valor_total) as valor
                    """ + (report == Report.BEST ? """
                    , row_number() over (partition by unidade order by sum(quantidade) desc, nome_produto, produto_id) as posicao
                    """ : ""), "vw_vendas_itens where status='CONCLUIDA'", "data_venda",
                    "group by produto_id, nome_produto, unidade", report == Report.BEST ? "unidade, posicao" : "valor desc, produto");
            case CATEGORY -> new Source("""
                    c.nome as categoria, count(distinct i.venda_id) as vendas, sum(i.valor_total) as valor
                    """, """
                    vw_vendas_itens i join produto p on p.id=i.produto_id join categoria c on c.id=p.categoria_id
                    where i.status='CONCLUIDA'
                    """, "i.data_venda", "group by c.id", "valor desc, categoria");
            case PAYMENTS -> new Source("modalidade as forma, tipo, count(*) as lancamentos, sum(valor_liquido) as liquido",
                    "vw_pagamentos_resumo where true", "confirmado_em", "group by modalidade,tipo", "forma, tipo");
            case STOCK, LOW -> new Source("""
                    codigo, nome as produto, categoria, unidade, quantidade_atual as saldo, estoque_minimo as minimo
                    """, "vw_estoque_atual where ativo and controla_estoque" + (report == Report.LOW ? " and reposicao" : ""),
                    null, "produto, codigo");
            case MOVEMENTS -> new Source("""
                    registrado_em as data, nome as produto, unidade, tipo, saldo_posterior-saldo_anterior as quantidade,
                    saldo_anterior as anterior, saldo_posterior as saldo, motivo, responsavel
                    """, "vw_movimentacoes_estoque where true", "registrado_em", "data desc, produto");
            case LOSSES -> new Source("registrado_em as data, nome as produto, unidade, tipo, quantidade, motivo",
                    "vw_movimentacoes_estoque where tipo in ('PERDA','VENCIMENTO')", "registrado_em", "data desc, produto");
            case RECEIPTS -> new Source("""
                    data_recebimento as data, razao_social as fornecedor, numero_documento as documento,
                    valor_total as total, status as situacao, responsavel
                    """, "vw_entradas_fornecedor where true", "data_recebimento", "data desc, documento");
            case SHIFTS -> new Source("""
                    abertura_em as abertura, fechamento_em as fechamento, terminal, operador,
                    valor_inicial as inicial, esperado, valor_contado as contado, diferenca
                    """, "vw_fechamento_caixa where true", "abertura_em", "abertura desc, terminal");
            case DIFFERENCES -> new Source("fechamento_em as data, terminal, operador, diferenca, justificativa",
                    "vw_fechamento_caixa where diferenca<>0", "fechamento_em", "data desc, terminal");
            case CANCELLATIONS -> new Source("""
                    solicitado_em as data, numero, status as situacao, valor, solicitante, autorizador, motivo
                    """, "vw_cancelamentos where true", "solicitado_em", "data desc, numero desc");
            case PRICES -> new Source("""
                    nome as produto, valor as preco, inicio_vigencia as inicio, fim_vigencia as fim, responsavel, motivo
                    """, "vw_historico_precos where true", "inicio_vigencia", "inicio desc, produto");
            case AUDIT -> new Source("""
                    a.data_hora as data, u.login as usuario, a.modulo, a.acao, a.entidade, a.entidade_id as identificador,
                    a.dados_anteriores #>> '{}' as anterior, a.dados_posteriores #>> '{}' as novo, a.motivo, a.resultado
                    """, "auditoria a left join usuario u on u.id=a.usuario_id where true", "a.data_hora", "data desc");
            case CUSTOMERS -> new Source("cliente, data_venda as data, numero, formas as forma, total, status as situacao",
                    "vw_vendas_resumo where cliente_id is not null and status in ('CONCLUIDA','CANCELADA')",
                    "data_venda", "cliente, data desc, numero desc");
        };
    }

    public static List<Map<String,Object>> rows(Sql sql, Request request, int limit) throws SQLException {
        Report report = request.report();
        Source source = source(report);
        List<Object> args = new ArrayList<>();
        String projection = report == Report.BEST ? "produto, unidade, quantidade, valor" : "*";
        StringBuilder query = new StringBuilder("select ").append(projection).append(" from (select ")
                .append(source.columns).append(" from ").append(source.from);
        if (source.date != null) {
            query.append(" and ").append(source.date).append(" >= ?::date and ").append(source.date).append(" < ?::date + 1");
            args.add(request.from());
            args.add(request.to());
        }
        query.append(' ').append(source.group).append(") dados where true");
        // Todos os identificadores vêm do catálogo fixo. Nem mesmo o texto de busca vira SQL.
        for (Filter filter : report.filters()) {
            String value = request.filters().get(filter);
            if (value == null) continue;
            if (filter == Filter.TOP) {
                query.append(" and posicao <= ?");
                args.add(Integer.valueOf(value));
            } else {
                if (report.choices(filter).isEmpty()) {
                    query.append(" and position(lower(?) in lower(").append(filter.column()).append(")) > 0");
                } else {
                    query.append(" and ").append(filter.column()).append(" = ?");
                }
                args.add(value);
            }
        }
        query.append(" order by ").append(source.order);
        if (limit > 0) {
            query.append(" limit ?");
            args.add(limit);
        }
        return sql.list(query.toString(), rs -> {
            Map<String,Object> row = new LinkedHashMap<>();
            var meta = rs.getMetaData();
            for (int i = 1; i <= meta.getColumnCount(); i++) row.put(meta.getColumnLabel(i), rs.getObject(i));
            return row;
        }, args.toArray());
    }
}
