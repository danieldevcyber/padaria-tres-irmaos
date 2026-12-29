package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.report.JasperReportEngine;
import br.com.padaria3irmaos.repository.ReportRepository;
import net.sf.jasperreports.engine.JasperPrint;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

import static br.com.padaria3irmaos.model.DomainException.require;

public final class ReportService {
    private static final int PREVIEW_LIMIT = 1000;
    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZONE);

    public enum Filter {
        OPERATOR("Operador","operador"), STATUS("Situação","situacao"), METHOD("Pagamento","forma"),
        PRODUCT("Produto","produto"), UNIT("Unidade","unidade"), CATEGORY("Categoria","categoria"),
        TYPE("Tipo","tipo"), TOP("Máximo por unidade","posicao"), RESPONSIBLE("Responsável","responsavel"),
        REASON("Motivo","motivo"), SUPPLIER("Fornecedor","fornecedor"), DOCUMENT("Documento","documento"),
        REGISTER("Caixa","terminal"), REQUESTER("Solicitante","solicitante"), APPROVER("Autorizador","autorizador"),
        USER("Usuário","usuario"), MODULE("Módulo","modulo"), ACTION("Ação","acao"), RESULT("Resultado","resultado"),
        CUSTOMER("Cliente","cliente");

        private final String label, column;
        Filter(String label, String column) { this.label=label; this.column=column; }
        public String column() { return column; }
        @Override public String toString() { return label; }
    }

    public enum Report {
        SALES("Vendas por período", "Data|Venda|Operador|Pagamento|Total (R$)|Situação",
                Filter.OPERATOR, Filter.STATUS, Filter.METHOD),
        STAFF("Vendas por operador", "Operador|Vendas|Total líquido (R$)",
                Filter.OPERATOR),
        ITEMS("Vendas por produto", "Produto|Unidade|Quantidade|Valor (R$)",
                Filter.PRODUCT, Filter.UNIT),
        CATEGORY("Vendas por categoria atual", "Categoria|Vendas|Valor (R$)",
                Filter.CATEGORY),
        PAYMENTS("Pagamentos e estornos", "Forma|Operação|Lançamentos|Líquido (R$)",
                Filter.METHOD, Filter.TYPE),
        BEST("Mais vendidos por unidade", "Produto|Unidade|Quantidade|Valor (R$)",
                Filter.UNIT, Filter.TOP),
        STOCK("Estoque atual", "Código|Produto|Categoria|Unidade|Saldo|Mínimo",
                Filter.PRODUCT, Filter.CATEGORY, Filter.UNIT),
        LOW("Reposição de estoque", "Código|Produto|Categoria|Unidade|Saldo|Mínimo",
                Filter.PRODUCT, Filter.CATEGORY),
        MOVEMENTS("Movimentações de estoque", "Data|Produto|Un.|Tipo|Quantidade|Anterior|Saldo|Motivo|Responsável",
                Filter.PRODUCT, Filter.TYPE, Filter.RESPONSIBLE),
        LOSSES("Perdas e vencimentos", "Data|Produto|Unidade|Tipo|Quantidade|Motivo",
                Filter.PRODUCT, Filter.REASON),
        RECEIPTS("Entradas por fornecedor", "Data|Fornecedor|Documento|Total (R$)|Situação|Responsável",
                Filter.SUPPLIER, Filter.DOCUMENT),
        SHIFTS("Abertura e fechamento", "Abertura|Fechamento|Caixa|Operador|Inicial (R$)|Esperado (R$)|Contado (R$)|Diferença (R$)",
                Filter.REGISTER, Filter.OPERATOR),
        DIFFERENCES("Divergências de caixa", "Data|Caixa|Operador|Diferença (R$)|Justificativa",
                Filter.REGISTER, Filter.OPERATOR),
        CANCELLATIONS("Cancelamentos", "Solicitação|Venda|Situação|Valor (R$)|Solicitante|Autorizador|Motivo",
                Filter.STATUS, Filter.REQUESTER, Filter.APPROVER),
        PRICES("Histórico de preços", "Produto|Preço (R$)|Início|Fim|Responsável|Motivo",
                Filter.PRODUCT, Filter.RESPONSIBLE),
        AUDIT("Auditoria", "Data|Usuário|Módulo|Ação|Cadastro|ID|Anterior|Novo|Motivo|Resultado",
                Filter.USER, Filter.MODULE, Filter.ACTION, Filter.RESULT),
        CUSTOMERS("Compras por cliente", "Cliente|Data|Venda|Pagamento|Total (R$)|Situação",
                Filter.CUSTOMER, Filter.STATUS);

        private final String name;
        private final List<String> headers;
        private final List<Filter> filters;
        Report(String name, String columns, Filter... filters) {
            this.name=name;
            this.headers=List.of(columns.split("[|]"));
            this.filters=List.of(filters);
        }
        public boolean period() { return this != STOCK && this != LOW; }
        public List<String> headers() { return headers; }
        public List<Filter> filters() { return filters; }
        public String template() { return name().toLowerCase(Locale.ROOT); }
        public String permission() { return this == AUDIT ? "AUDITORIA" : "RELATORIO"; }
        @Override public String toString() { return name; }

        public List<String> choices(Filter filter) {
            return switch (filter) {
                case UNIT -> List.of("UN","KG","L");
                case METHOD -> List.of("Dinheiro","Pix","Cartão de crédito");
                case STATUS -> this == CANCELLATIONS
                        ? List.of("SOLICITADO","AUTORIZADO","REJEITADO","AGUARDANDO_ESTORNO","CONCLUIDO")
                        : List.of("CONCLUIDA","CANCELADA");
                case TYPE -> this == PAYMENTS ? List.of("RECEBIMENTO","ESTORNO")
                        : List.of("SALDO_INICIAL","COMPRA","PRODUCAO","VENDA","PERDA","VENCIMENTO","CONSUMO_INTERNO",
                                  "AJUSTE_POSITIVO","AJUSTE_NEGATIVO","ESTORNO_VENDA","ESTORNO_ENTRADA","REVERSAO_ENTRADA","REVERSAO_SAIDA");
                case RESULT -> List.of("SUCESSO","FALHA","NEGADO");
                default -> List.of();
            };
        }
    }

    public record Request(Report report, LocalDate from, LocalDate to, Map<Filter,String> filters) {
        public Request {
            require(report != null, "Selecione um relatório.");
            require(!report.period() || from != null && to != null && !from.isAfter(to), "Informe um período válido.");
            Map<Filter,String> valid = new EnumMap<>(Filter.class);
            filters.forEach((key, raw) -> {
                require(report.filters.contains(key), "Filtro incompatível com o relatório.");
                if (raw == null || raw.isBlank()) return;
                String value = raw.strip();
                require(value.length() <= 100 && value.chars().noneMatch(Character::isISOControl), "Filtro inválido ou muito longo.");
                if (key == Filter.TOP) require(value.matches("[1-9][0-9]{0,4}"), "Informe um limite entre 1 e 99999.");
                var choices = report.choices(key);
                require(choices.isEmpty() || choices.contains(value), "Opção inválida para " + key + ".");
                valid.put(key, value);
            });
            filters = Map.copyOf(valid);
        }

        public String description() {
            var fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
            StringJoiner parts = new StringJoiner("   •   ");
            parts.add(report.period() ? from.format(fmt) + " a " + to.format(fmt) : "Posição atual");
            for (Filter f : report.filters) if (filters.containsKey(f)) parts.add(f + ": " + filters.get(f));
            return parts.toString();
        }
    }

    public record Preview(List<List<String>> rows, boolean truncated, String summary) {}
    private record Data(List<Map<String,Object>> rows, String author, Instant timestamp) {}
    private final Access access;
    public ReportService(Access access) { this.access=access; }

    private Data load(UUID session, Request request, int limit) {
        return access.run(session, request.report.permission(), (sql, actor) ->
                new Data(ReportRepository.rows(sql, request, limit), actor.name(), Instant.now()));
    }

    public List<List<String>> preview(UUID session, Report report, LocalDate from, LocalDate to) {
        return preview(session, new Request(report,from,to,Map.of())).rows();
    }

    public Preview preview(UUID session, Request request) {
        var data = load(session,request,PREVIEW_LIMIT+1);
        boolean truncated = data.rows.size() > PREVIEW_LIMIT;
        var rows = truncated ? data.rows.subList(0,PREVIEW_LIMIT) : data.rows;
        var formatted = rows.stream().map(row -> {
            List<String> result = new ArrayList<>();
            row.forEach((key,value) -> result.add(format(key,value)));
            return List.copyOf(result);
        }).toList();
        return new Preview(formatted, truncated, truncated ? "Primeiras 1.000 linhas. O PDF inclui todos os resultados."
                : summary(request.report, rows));
    }

    private static String format(String key, Object value) {
        return switch (value) {
            case null -> "—";
            case java.sql.Timestamp time -> TIME.format(time.toInstant());
            case BigDecimal n -> switch (key) {
                case "quantidade","saldo","anterior","minimo" -> Values.number(n);
                default -> Values.price(n);
            };
            default -> value.toString();
        };
    }

    private static String summary(Report report, List<Map<String,Object>> rows) {
        if (rows.isEmpty()) return "Nenhum registro encontrado para os filtros informados.";
        String count = rows.size() == 1 ? "1 registro" : rows.size() + " registros";
        String key = switch (report) {
            case SALES, CUSTOMERS, RECEIPTS -> "total";
            case STAFF, PAYMENTS -> "liquido";
            case CATEGORY, ITEMS, BEST, CANCELLATIONS -> "valor";
            case SHIFTS, DIFFERENCES -> "diferenca";
            default -> null;
        };
        if (report == Report.STOCK || report == Report.LOW || report == Report.LOSSES) {
            var units = new TreeMap<String,BigDecimal>();
            String field = report == Report.LOSSES ? "quantidade" : "saldo";
            for (var row : rows) units.merge((String)row.get("unidade"),(BigDecimal)row.get(field),BigDecimal::add);
            var totals = new StringJoiner("     •     ").add(count);
            units.forEach((unit,qty) -> totals.add(Values.number(qty) + " " + unit));
            return totals.toString();
        }
        if (key == null) return count;
        String status = switch (report) {
            case SALES, CUSTOMERS -> "CONCLUIDA";
            case CANCELLATIONS -> "CONCLUIDO";
            case RECEIPTS -> "CONFIRMADA";
            default -> null;
        };
        BigDecimal sum = rows.stream().filter(row -> status == null || status.equals(row.get("situacao")))
                .map(row -> (BigDecimal)row.get(key)).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
        String label = switch (report) {
            case STAFF, PAYMENTS -> "Líquido";
            case SHIFTS, DIFFERENCES -> "Diferença líquida";
            case CANCELLATIONS -> "Estornado";
            case SALES, CUSTOMERS -> "Total de vendas concluídas";
            case RECEIPTS -> "Entradas confirmadas";
            default -> "Total";
        };
        return count + "     •     " + label + ": " + Values.money(sum).replace('\u00a0',' ');
    }

    /** O preenchimento e a gravação não mantêm a transação da consulta aberta. */
    public JasperPrint render(UUID session, Request request) {
        Data data = load(session,request,0);
        return JasperReportEngine.fill(request.report.template(),data.rows,request.description(),
                data.author,TIME.format(data.timestamp),summary(request.report,data.rows));
    }

    public void export(UUID session, Request request, Path file) {
        JasperPrint document = render(session,request);
        JasperReportEngine.export(document,file,() ->
                access.run(session,request.report.permission(),(sql,actor) -> {
                    Access.log(sql,actor,"Relatórios","GERAR_PDF","usuario",actor.id(),
                            null,request.report.name(),null,UUID.randomUUID());
                    return null;
                }));
    }
}
