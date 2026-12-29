package br.com.padaria3irmaos;

import br.com.padaria3irmaos.infra.LocalPostgres;
import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.model.Checkout.*;
import br.com.padaria3irmaos.service.*;
import br.com.padaria3irmaos.service.ReportService.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.imageio.ImageIO;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Gera documentos de exemplo a partir das regras reais, sempre em um PostgreSQL descartável. */
@EnabledOnOs(OS.WINDOWS)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReportIntegrationTest {
    private static final Path EXAMPLES = Path.of("target", "report-examples");
    private final LocalDate today = LocalDate.now(ReportService.ZONE);
    private LocalPostgres pg;
    private ReportService service;
    private UUID admin, operator;
    @TempDir static Path temp;

    private static BigDecimal n(String value) { return new BigDecimal(value); }

    @BeforeAll void fixtures() throws Exception {
        Files.createDirectories(EXAMPLES);
        pg = LocalPostgres.start(temp.resolve("relatorios"));
        pg.migrate();
        var access = new Access(pg.database());
        var auth = new AuthService(access, "CAIXA01");
        String password = UUID.randomUUID().toString();
        auth.setup("Ana Ribeiro",password);
        admin = auth.signIn("admin",password).session();
        auth.createUser(admin,"João Silva","joao",Role.OPERADOR,password);
        operator = auth.signIn("joao",password).session();
        auth.changePassword(operator,password,password+"!");
        service = new ReportService(access);

        var people = new PeopleService(access);
        long supplier = people.save(admin,true,new PeopleService.Person(0,"Moinho Aurora","12.ABC.345/01DE-35",null,null,null,true,0));
        long customer = people.save(admin,false,new PeopleService.Person(0,"Lívia Costa",null,null,null,null,true,0));
        var catalog = new CatalogService(access);
        long category = catalog.list(admin).categories().stream().filter(c -> c.name().equals("Pães")).findFirst().orElseThrow().id();
        long breadId = catalog.save(admin,null,new CatalogService.Draft("FR01",null,"Pão francês",category,"KG","PRODUCAO",
                true,n("3"),true,true),n("16.90"),n("2"));
        catalog.save(admin,null,new CatalogService.Draft("QJ01",null,"Pão de queijo",category,"UN","PRODUCAO",
                true,n("1"),true,true),n("3"),n("10"));
        people.receive(admin,supplier,"NF-045",null,
                List.of(new PeopleService.ReceiptLine(breadId,n("1.250"),n("5.5"),null,null)),UUID.randomUUID());
        catalog.move(admin,breadId,CatalogService.Movement.PERDA,n("0.250"),"Queimado no forno");
        var products = catalog.list(admin).items();
        Item bread = products.stream().filter(p -> p.id()==breadId).findFirst().orElseThrow();
        Item cheese = products.stream().filter(p -> p.id()!=breadId).findFirst().orElseThrow();
        var cash = new CashService(access);
        var sales = new SaleService(access);
        var cancel = new CancellationService(access);
        long shift = cash.open(operator,n("100"));
        sales.checkout(operator,new Checkout(UUID.randomUUID(),shift,
                List.of(new Line(bread,n("0.350")),new Line(cheese,n("2"))),customer,Method.DINHEIRO,n("20"),true));
        var returned = sales.checkout(operator,new Checkout(UUID.randomUUID(),shift,
                List.of(new Line(cheese,n("1"))),customer,Method.PIX,null,true));
        long request = cancel.request(operator,returned.id(),"Pedido trocado");
        cancel.complete(admin,request,Map.of(sales.items(admin,returned.id()).getFirst().id(),CancellationService.Destination.REPOSICAO),true);
        cash.close(operator,cash.current(operator),n("110.92"),"Falta de um real");
        catalog.changePrice(admin,bread,n("17.25"),"Ajuste de preço");
    }

    @AfterAll void stop() throws Exception { if (pg != null) pg.close(); }

    private Request request(Report report, Map<Filter,String> filters) {
        return new Request(report,today.minusDays(1),today.plusDays(1),filters);
    }

    private static String expected(Report report) {
        return switch (report) {
            case SALES -> "CANCELADA|CONCLUIDA|11,92";
            case STAFF -> "João Silva|11,92";
            case ITEMS -> "Pão francês|Pão de queijo|0,35|5,92|6,00";
            case BEST -> "Pão de queijo|UN|KG|6,00";
            case CATEGORY -> "Pães|11,92";
            case PAYMENTS -> "ESTORNO|-3,00|Pix|Dinheiro|11,92";
            case STOCK -> "FR01|QJ01|2,65";
            case LOW -> "FR01|Pão francês|2,65";
            case MOVEMENTS -> "PERDA|-0,25|VENDA|COMPRA";
            case LOSSES -> "Queimado no forno|0,25";
            case RECEIPTS -> "Moinho Aurora|NF-045|6,88";
            case SHIFTS -> "João Silva|100,00|111,92|110,92|-1,00";
            case DIFFERENCES -> "Falta de um real|-1,00";
            case CANCELLATIONS -> "CONCLUIDO|Pedido trocado|3,00";
            case PRICES -> "Ajuste de preço|16,90|17,25";
            case AUDIT -> "LOGIN|SUCESSO|admin";
            case CUSTOMERS -> "Lívia Costa|11,92|CANCELADA";
        };
    }

    private static String normalize(String value) { return value.replace('\u00a0',' ').replaceAll("\\s+"," "); }

    @ParameterizedTest(name="{0} • prévia, autorização e PDF")
    @EnumSource(Report.class)
    void sample(Report report) throws Exception {
        Request query = request(report,report == Report.AUDIT ? Map.of(Filter.ACTION,"LOGIN") : Map.of());
        var preview = service.preview(admin,query);
        assertFalse(preview.truncated());
        assertFalse(preview.rows().isEmpty());
        for (var row : preview.rows()) assertEquals(report.headers().size(),row.size());
        if (report == Report.CATEGORY) assertEquals("1",preview.rows().getFirst().get(1));
        if (report == Report.LOW) assertEquals(1,preview.rows().size());
        if (Set.of(Report.SALES,Report.CUSTOMERS,Report.PAYMENTS,Report.STAFF,Report.ITEMS,Report.CATEGORY).contains(report))
            assertTrue(preview.summary().contains("11,92"),preview.summary());
        var denied = temp.resolve("denied.pdf");
        assertThrows(DomainException.Denied.class, () -> service.export(operator,query,denied));
        assertFalse(Files.exists(denied));
        var file = EXAMPLES.resolve(report.template()+".pdf");
        service.export(admin,query,file);
        try (var pdf = Loader.loadPDF(file.toFile())) {
            assertTrue(pdf.getNumberOfPages() > 0);
            String text = normalize(new PDFTextStripper().getText(pdf));
            assertTrue(text.contains(report.toString()), text);
            assertTrue(text.contains("Página 1") && text.contains("Ana Ribeiro"),text);
            for (String term : expected(report).split("[|]")) {
                assertTrue(normalize(preview.rows().toString()).replace("R$ ","").contains(term),term+" • "+preview.rows());
                assertTrue(text.contains(term),term+" • "+text);
            }
            assertFalse(text.contains("$argon2") || text.contains(admin.toString()));
            if (Boolean.getBoolean("padaria.renderSamples"))
                ImageIO.write(new PDFRenderer(pdf).renderImageWithDPI(0,100),"png",
                        EXAMPLES.resolve(report.template()+".png").toFile());
        }
    }

    @ParameterizedTest(name="{0} • filtros combinados no banco")
    @EnumSource(Report.class)
    void combinedFilters(Report report) {
        Map<Filter,String> filters = switch (report) {
            case SALES -> Map.of(Filter.OPERATOR,"Silva",Filter.STATUS,"CONCLUIDA",Filter.METHOD,"Dinheiro");
            case STAFF -> Map.of(Filter.OPERATOR,"silva");
            case ITEMS -> Map.of(Filter.PRODUCT,"francês",Filter.UNIT,"KG");
            case CATEGORY -> Map.of(Filter.CATEGORY,"Pães");
            case PAYMENTS -> Map.of(Filter.METHOD,"Pix",Filter.TYPE,"ESTORNO");
            case BEST -> Map.of(Filter.UNIT,"UN",Filter.TOP,"1");
            case STOCK -> Map.of(Filter.PRODUCT,"queijo",Filter.UNIT,"UN",Filter.CATEGORY,"Pães");
            case LOW -> Map.of(Filter.PRODUCT,"francês",Filter.CATEGORY,"Pães");
            case MOVEMENTS -> Map.of(Filter.PRODUCT,"queijo",Filter.TYPE,"ESTORNO_VENDA",Filter.RESPONSIBLE,"Ana");
            case LOSSES -> Map.of(Filter.PRODUCT,"Pão",Filter.REASON,"forno");
            case RECEIPTS -> Map.of(Filter.SUPPLIER,"Moinho",Filter.DOCUMENT,"045");
            case SHIFTS, DIFFERENCES -> Map.of(Filter.REGISTER,"Caixa 01",Filter.OPERATOR,"João");
            case CANCELLATIONS -> Map.of(Filter.REQUESTER,"João",Filter.APPROVER,"Ana",Filter.STATUS,"CONCLUIDO");
            case PRICES -> Map.of(Filter.PRODUCT,"queijo",Filter.RESPONSIBLE,"Ana");
            case AUDIT -> Map.of(Filter.USER,"admin",Filter.ACTION,"LOGIN",Filter.MODULE,"usuario",Filter.RESULT,"SUCESSO");
            case CUSTOMERS -> Map.of(Filter.CUSTOMER,"Lívia",Filter.STATUS,"CANCELADA");
        };
        assertEquals(Set.copyOf(report.filters()),filters.keySet());
        var result = service.preview(admin,request(report,filters));
        assertEquals(1,result.rows().size());
        if (report == Report.CUSTOMERS) assertTrue(result.summary().endsWith("0,00"));
        if (report == Report.PAYMENTS) assertTrue(result.summary().endsWith("-R$ 3,00"));
    }

    @Test void filtersAndEmptyPdf() throws Exception {
        assertEquals(1,service.preview(admin,request(Report.SALES,Map.of(Filter.STATUS,"CANCELADA",
                Filter.OPERATOR,"João",Filter.METHOD,"Pix"))).rows().size());
        assertEquals(2,service.preview(admin,request(Report.BEST,Map.of(Filter.TOP,"1"))).rows().size());
        assertEquals(1,service.preview(admin,request(Report.STOCK,Map.of(Filter.PRODUCT,"francês",Filter.CATEGORY,"Pães"))).rows().size());
        assertEquals(1,service.preview(admin,request(Report.PAYMENTS,Map.of(Filter.TYPE,"ESTORNO"))).rows().size());
        assertTrue(service.preview(admin,request(Report.CUSTOMERS,Map.of(Filter.CUSTOMER,"' OR 1=1 --"))).rows().isEmpty());
        assertThrows(DomainException.class,()->request(Report.BEST,Map.of(Filter.TOP,"-1")));
        assertThrows(DomainException.class,()->request(Report.SALES,Map.of(Filter.TOP,"10")));
        assertThrows(DomainException.class,()->request(Report.SALES,Map.of(Filter.STATUS,"desconhecido")));
        var query = new Request(Report.SALES,today.minusYears(2),today.minusYears(1),Map.of());
        var file = temp.resolve("vazio.pdf");
        service.export(admin,query,file);
        try (var pdf = Loader.loadPDF(file.toFile())) {
            assertTrue(new PDFTextStripper().getText(pdf).contains("Nenhum registro"));
        }
        assertThrows(DomainException.class,()->service.export(admin,query,temp.resolve("inexistente/falha.pdf")));
        assertFalse(Files.exists(temp.resolve("inexistente/falha.pdf")));
    }

    @Test void exportBeyondPreviewLimit() throws Exception {
        pg.database().transaction(sql -> sql.execute("""
                insert into auditoria(modulo,acao,resultado,motivo)
                select 'Volume','EXEMPLO','SUCESSO','Linha ' || n from generate_series(1,1001) n
                """));
        Request request = request(Report.AUDIT,Map.of(Filter.MODULE,"Volume"));
        Preview preview = service.preview(admin,request);
        assertTrue(preview.truncated());
        assertEquals(1000,preview.rows().size());
        Path file = temp.resolve("paginacao.pdf");
        service.export(admin,request,file);
        try (var pdf = Loader.loadPDF(file.toFile())) {
            assertTrue(pdf.getNumberOfPages()>1);
            String text = new PDFTextStripper().getText(pdf);
            assertEquals(1001,text.split("EXEMPLO",-1).length-1);
            assertTrue(text.contains("1001 registros"));
        }
    }
}
