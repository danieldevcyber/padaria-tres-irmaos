package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.model.Values;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static br.com.padaria3irmaos.model.DomainException.require;

/** Consultas somente de leitura. Os identificadores SQL são constantes, nunca parâmetros da interface. */
public final class ReportService {
    public enum Report {
        SALES("Vendas por período","Data|Venda|Operador|Pagamento|Total (R$)|Situação",
                "data_venda,numero,operador,formas,total,status from vw_vendas_resumo", "data_venda", "order by data_venda desc"),
        STAFF("Vendas por operador","Operador|Vendas|Total líquido (R$)",
                "u.nome,count(*) filter(where p.tipo='RECEBIMENTO'),sum(p.valor_liquido) from vw_pagamentos_resumo p join venda v on v.id=p.venda_id join usuario u on u.id=v.usuario_id",
                "confirmado_em","group by u.id order by 3 desc"),
        ITEMS("Vendas por produto","Produto|Unidade|Quantidade|Valor (R$)",
                "nome_produto,unidade,sum(quantidade),sum(valor_total) from vw_vendas_itens",
                "data_venda","and status='CONCLUIDA' group by produto_id,nome_produto,unidade order by 4 desc"),
        CATEGORY("Vendas por categoria atual","Categoria|Vendas|Valor (R$)",
                "c.nome,count(distinct i.venda_id),sum(i.valor_total) from vw_vendas_itens i join produto p on p.id=i.produto_id join categoria c on c.id=p.categoria_id",
                "data_venda","and status='CONCLUIDA' group by c.id order by 3 desc"),
        PAYMENTS("Pagamentos e estornos","Forma|Operação|Lançamentos|Líquido (R$)",
                "modalidade,tipo,count(*),sum(valor_liquido) from vw_pagamentos_resumo",
                "confirmado_em","group by modalidade,tipo order by modalidade,tipo"),
        BEST("Mais vendidos por unidade","Produto|Unidade|Quantidade|Valor (R$)",
                "nome_produto,unidade,sum(quantidade),sum(valor_total) from vw_vendas_itens",
                "data_venda","and status='CONCLUIDA' group by produto_id,nome_produto,unidade order by 2,3 desc"),
        STOCK("Estoque atual","Código|Produto|Unidade|Saldo|Mínimo",
                "codigo,nome,unidade,quantidade_atual,estoque_minimo from vw_estoque_atual",
                null,"and ativo and controla_estoque order by nome"),
        LOW("Reposição de estoque","Código|Produto|Unidade|Saldo|Mínimo",
                "codigo,nome,unidade,quantidade_atual,estoque_minimo from vw_estoque_atual",
                null,"and ativo and reposicao order by nome"),
        MOVEMENTS("Movimentações de estoque","Data|Produto|Tipo|Quantidade|Anterior|Saldo|Motivo|Responsável",
                "registrado_em,nome,tipo,quantidade,saldo_anterior,saldo_posterior,motivo,responsavel from vw_movimentacoes_estoque",
                "registrado_em","order by registrado_em desc"),
        LOSSES("Perdas e vencimentos","Data|Produto|Unidade|Tipo|Quantidade|Motivo",
                "registrado_em,nome,unidade,tipo,quantidade,motivo from vw_movimentacoes_estoque",
                "registrado_em","and tipo in ('PERDA','VENCIMENTO') order by registrado_em desc"),
        RECEIPTS("Entradas por fornecedor","Data|Fornecedor|Documento|Total (R$)|Situação|Responsável",
                "data_recebimento,razao_social,numero_documento,valor_total,status,responsavel from vw_entradas_fornecedor",
                "data_recebimento","order by data_recebimento desc"),
        SHIFTS("Abertura e fechamento","Abertura|Fechamento|Caixa|Operador|Inicial (R$)|Esperado (R$)|Contado (R$)|Diferença (R$)",
                "abertura_em,fechamento_em,terminal,operador,valor_inicial,esperado,valor_contado,diferenca from vw_fechamento_caixa",
                "abertura_em","order by abertura_em desc"),
        DIFFERENCES("Divergências de caixa","Data|Caixa|Operador|Diferença (R$)|Justificativa",
                "fechamento_em,terminal,operador,diferenca,justificativa from vw_fechamento_caixa",
                "fechamento_em","and diferenca<>0 order by fechamento_em desc"),
        CANCELLATIONS("Cancelamentos","Solicitação|Venda|Situação|Valor (R$)|Solicitante|Autorizador|Motivo",
                "solicitado_em,numero,status,valor,solicitante,autorizador,motivo from vw_cancelamentos",
                "solicitado_em","order by solicitado_em desc"),
        PRICES("Histórico de preços","Produto|Preço (R$)|Início|Fim|Responsável|Motivo",
                "nome,valor,inicio_vigencia,fim_vigencia,responsavel,motivo from vw_historico_precos",
                "inicio_vigencia","order by inicio_vigencia desc"),
        AUDIT("Auditoria","Data|Usuário|Módulo|Ação|Cadastro|ID|Anterior|Novo|Motivo|Resultado",
                "a.data_hora,u.login,a.modulo,a.acao,a.entidade,a.entidade_id,a.dados_anteriores::text,a.dados_posteriores::text,a.motivo,a.resultado from auditoria a left join usuario u on u.id=a.usuario_id",
                "a.data_hora","order by a.data_hora desc"),
        CUSTOMERS("Compras por cliente","Cliente|Data|Venda|Pagamento|Total (R$)|Situação",
                "cliente,data_venda,numero,formas,total,status from vw_vendas_resumo",
                "data_venda","and cliente_id is not null order by cliente,data_venda desc");

        private final String name,select,date,end;
        private final List<String> headers;
        Report(String name,String columns,String select,String date,String end) {
            this.name=name;
            this.headers=List.of(columns.split("[|]"));
            this.select=select;
            this.date=date;
            this.end=end;
        }
        public boolean period() { return date!=null; }
        public List<String> headers() { return headers; }
        @Override public String toString() { return name; }
    }

    private final Access access;
    public ReportService(Access access) { this.access=access; }

    public List<List<String>> preview(UUID session,Report report,LocalDate from,LocalDate to) {
        return access.run(session,report==Report.AUDIT?"AUDITORIA":"RELATORIO",(sql,a)->{
            require(report!=null,"Selecione um relatório.");
            String filter="true";
            Object[] params={};
            if (report.period()) {
                require(from!=null && to!=null && !from.isAfter(to),"Informe um período válido.");
                filter=report.date+">=?::date and "+report.date+"<?::date+1";
                params=new Object[]{from,to};
            }
            String query="select "+report.select+" where "+filter+" "+report.end+" limit 1000";
            return sql.list(query,r->{
                List<String> result=new ArrayList<>();
                for (int i=1;i<=report.headers.size();i++) {
                    Object value=r.getObject(i);
                    String formatted=switch(value) {
                        case null -> "—";
                        case java.sql.Timestamp ts -> ts.toInstant().atZone(ZoneId.of("America/Sao_Paulo"))
                                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
                        case BigDecimal d -> report.headers.get(i-1).contains("R$")?Values.price(d):Values.number(d);
                        default -> value.toString();
                    };
                    result.add(formatted);
                }
                return List.copyOf(result);
            },params);
        });
    }
}
