package br.com.padaria3irmaos;

import br.com.padaria3irmaos.infra.LocalPostgres;
import br.com.padaria3irmaos.infra.Database;
import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.service.*;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import java.math.BigDecimal;
import br.com.padaria3irmaos.model.Checkout.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

@EnabledOnOs(OS.WINDOWS)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LocalPostgresTest {
    private static final String PASSWORD = "1234";
    private LocalPostgres pg;
    private Database database;
    private Access access;
    private AuthService auth;
    private UUID admin;
    private UUID operator;
    private CatalogService catalog;
    private SaleService sales;
    private CashService cash;
    @TempDir static Path directory;

    @BeforeAll void prepare() throws Exception {
        pg = LocalPostgres.start(directory.resolve("banco local"));
        database = pg.database();
        pg.migrate();
        access = new Access(database);
        auth = new AuthService(access,"CAIXA01");
        assertTrue(auth.needsSetup());
        assertThrows(DomainException.class, () -> auth.setup("Administrador", "123"));
        auth.setup("Administrador", PASSWORD);
        admin=auth.signIn("ADMIN",PASSWORD).session();
        auth.createUser(admin,"Caixa da manhã","balcao",Role.OPERADOR,PASSWORD);
        Account temp=auth.signIn("balcao",PASSWORD);
        assertTrue(temp.mustChangePassword());
        assertThrows(DomainException.Denied.class,()->access.run(temp.session(),"VENDER",(s,a)->true));
        auth.changePassword(temp.session(),PASSWORD,PASSWORD+"1");
        operator=temp.session();
        catalog=new CatalogService(access);
        sales=new SaleService(access);
        cash=new CashService(access);
    }
    @AfterAll void stop() throws Exception { if (pg!=null) pg.close(); }

    private static BigDecimal n(String value) { return new BigDecimal(value); }
    private Item product(String unit,String qty) {
        long category=catalog.list(admin).categories().getFirst().id();
        long id=catalog.save(admin,null,new CatalogService.Draft("P"+UUID.randomUUID().toString().substring(0,10),null,
                "Pão de teste",category,unit,"PRODUCAO",true,n("1"),true,true),n("16.90"),n(qty));
        return item(id);
    }
    private Item item(long id) { return catalog.list(admin).items().stream().filter(p->p.id()==id).findFirst().orElseThrow(); }
    private void close(UUID session) {
        var shift=cash.current(session);
        cash.close(session,shift,shift.expected(),null);
    }
    @Test void weightPriceCashAndRetry() {
        Item bread=product("KG","2");
        assertThrows(DomainException.Denied.class,()->catalog.changePrice(operator,bread,n("10"),"teste"));
        long shift=cash.open(operator,n("100"));
        try {
            var order=new Checkout(UUID.randomUUID(),shift,List.of(new Line(bread,n("0.350"))),null,Method.DINHEIRO,n("10"),true);
            var result=sales.checkout(operator,order);
            assertEquals(n("5.92"),result.amount());
            assertEquals(n("4.08"),result.change());
            assertEquals(result,sales.checkout(operator,order));
            assertEquals(n("1.650"),item(bread.id()).balance());
            assertEquals(n("105.92"),cash.current(operator).expected());
            catalog.changePrice(admin,bread,n("18"),"Reajuste");
            var stale=new Checkout(UUID.randomUUID(),shift,order.lines(),null,Method.PIX,null,true);
            assertThrows(DomainException.class,()->sales.checkout(operator,stale));
            assertEquals(n("16.9000"),sales.items(operator,result.id()).getFirst().price());
            assertEquals(n("1.650"),item(bread.id()).balance());
            assertEquals(n("105.92"),cash.current(operator).expected());
        } finally { close(operator); }
    }
    @Test void oneLastItemWithTwoSessions() throws Exception {
        Item cake=product("UN","1");
        UUID second=auth.signIn("balcao",PASSWORD+"1").session();
        long shift=cash.open(operator,n("0"));
        try (var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            CyclicBarrier start=new CyclicBarrier(2);
            List<Future<Boolean>> attempts=new ArrayList<>();
            for(UUID session:List.of(second,operator)) attempts.add(pool.submit(()->{
                start.await(5,TimeUnit.SECONDS);
                try {
                    sales.checkout(session,new Checkout(UUID.randomUUID(),shift,List.of(new Line(cake,n("1"))),null,Method.PIX,null,true));
                    return true;
                } catch (DomainException e) {
                    assertTrue(e.getMessage().contains("saldo insuficiente"),e.getMessage());
                    return false;
                }
            }));
            assertNotEquals(attempts.get(0).get(20,TimeUnit.SECONDS),attempts.get(1).get(20,TimeUnit.SECONDS));
            assertEquals(n("0.000"),item(cake.id()).balance());
            assertEquals(n("16.90"),cash.current(operator).pix());
            assertEquals(n("0.00"),cash.current(operator).expected());
        } finally { close(operator);auth.logout(second); }
    }

    @Test void refundAfterClosingUsesCurrentShiftAndNoWasteRestock() {
        var cancel=new CancellationService(access);
        Item p=product("UN","5");
        long saleShift=cash.open(operator,n("0"));
        Checkout order=new Checkout(UUID.randomUUID(),saleShift,List.of(new Line(p,n("1")),new Line(p,n("2"))),null,Method.CREDITO,null,true);
        var result=sales.checkout(operator,order);
        assertEquals(n("50.70"),cash.current(operator).credit());
        close(operator);
        long request=cancel.request(operator,result.id(),"Devolução");
        var lines=sales.items(admin,result.id());
        var dest=Map.of(lines.getFirst().id(),CancellationService.Destination.REPOSICAO,
                lines.getLast().id(),CancellationService.Destination.DESCARTE);
        assertThrows(DomainException.Denied.class,()->cancel.complete(operator,request,dest,true));
        assertThrows(DomainException.class,()->cancel.complete(admin,request,dest,true));
        cash.open(admin,n("0"));
        try {
            assertThrows(DomainException.class,()->cancel.complete(admin,request,dest,false));
            cancel.complete(admin,request,dest,true);
            assertThrows(DomainException.class,()->cancel.complete(admin,request,dest,true));
            assertEquals(n("3.000"),item(p.id()).balance());
            assertEquals(n("-50.70"),cash.current(admin).credit());
            assertEquals(n("0.00"),cash.current(admin).expected());
        } finally { close(admin); }
    }
    @Test void receiptDocumentAndStock() {
        var people=new PeopleService(access);
        var supplier=new PeopleService.Person(0,"Fornecedor teste","12.ABC.345/01DE-35",null,null,null,true,0);
        long id=people.save(admin,true,supplier);
        assertThrows(DomainException.Denied.class,()->people.list(operator,true,""));
        Item p=product("KG","10");
        var lines=List.of(new PeopleService.ReceiptLine(p.id(),n("1.250"),n("5.5"),null,null));
        people.receive(admin,id,"001",null,lines,UUID.randomUUID());
        assertThrows(DomainException.class,()->people.receive(admin,id,"001",null,lines,UUID.randomUUID()));
        assertEquals(n("11.250"),item(p.id()).balance());
        assertThrows(DomainException.class,()->catalog.move(admin,p.id(),CatalogService.Movement.PERDA,n("12"),"Excesso"));
        assertEquals(n("11.250"),item(p.id()).balance());
        catalog.move(admin,p.id(),CatalogService.Movement.PERDA,n("1.250"),"Queimado");
        assertEquals(n("10.000"),item(p.id()).balance());
    }
    @Test void safeguardsAndClosing() {
        Item p=product("UN","1");
        assertThrows(DomainException.class,()->new Line(p,n("0.5")));
        var lines=List.of(new Line(p,n("1")));
        assertThrows(DomainException.class,()->sales.checkout(operator,new Checkout(UUID.randomUUID(),1,lines,null,Method.PIX,null,true)));
        long id=cash.open(operator,n("30"));
        assertThrows(DomainException.class,()->cash.open(admin,n("0")));
        assertThrows(DomainException.Denied.class,()->cash.movement(operator,id,false,n("10"),"Sangria"));
        assertThrows(DomainException.class,()->sales.checkout(operator,new Checkout(UUID.randomUUID(),id,lines,null,Method.PIX,null,false)));
        assertThrows(DomainException.class,()->sales.checkout(operator,new Checkout(UUID.randomUUID(),id,lines,null,Method.DINHEIRO,n("5"),false)));
        var prior=cash.current(operator);
        cash.movement(admin,id,true,n("15"),"Troco");
        assertThrows(DomainException.class,()->cash.close(operator,prior,n("30"),null));
        cash.movement(admin,id,false,n("5"),"Retirada");
        assertEquals(n("40.00"),cash.current(operator).expected());
        assertThrows(DomainException.class,()->cash.close(operator,cash.current(operator),n("39"),null));
        assertEquals(n("-1.00"),cash.close(operator,cash.current(operator),n("39"),"Falta de R$ 1"));
    }
    @Test void unfinishedSaleCannotCommit() throws Exception {
        long id=cash.open(admin,n("0"));
        try {
            var failure=assertThrows(SQLException.class,()->database.transaction(s->s.execute("""
                insert into venda(caixa_sessao_id,usuario_id,status,subtotal,total,operacao_id,criado_por)
                select ?,id,'CONCLUIDA',25,25,gen_random_uuid(),id from usuario where login='admin'
                """,id)));
            assertEquals("P3103",failure.getSQLState());
            assertEquals(0L,(long)database.transaction(s->s.id("select count(*) from venda where caixa_sessao_id=?",id)));
        } finally {close(admin);}
    }

    @Test void reportsIncludeOnlyAuthorizedData() {
        var reports=new ReportService(access);
        var date=java.time.LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));
        for (var report:ReportService.Report.values()) {
            assertThrows(DomainException.Denied.class,()->reports.preview(operator,report,date,date));
            var rows=reports.preview(admin,report,date.minusDays(2),date);
            for (var row: rows) assertEquals(report.headers().size(),row.size());
        }
        assertThrows(DomainException.class,()->reports.preview(admin,ReportService.Report.SALES,date,date.minusDays(1)));
    }

    @Test void isolatedCluster() throws Exception {
            String result = pg.database().transaction(sql -> sql.one("select version()", r -> r.getString(1)));
            assertTrue(result.startsWith("PostgreSQL 18"));
            pg.migrate();
            var count = pg.database().transaction(sql -> sql.id(
                    "select count(*) from pg_tables where schemaname='padaria' and tablename <> 'flyway_schema_history'"));
            assertEquals(24L, count);
        assertThrows(SQLException.class,()->database.transaction(s->s.execute("delete from auditoria")));
        assertThrows(SQLException.class,()->database.transaction(s->s.execute("update estoque set quantidade_atual=0")));
        assertThrows(SQLException.class,()->database.transaction(s->s.execute("create table indevida(id int)")));
    }

    @Test void authorizationAndSessions() throws Exception {
        assertFalse(auth.needsSetup());
        assertThrows(DomainException.class,()->auth.setup("Outro",PASSWORD));
        assertThrows(DomainException.class,()->auth.signIn("admin",UUID.randomUUID().toString()));
        assertThrows(DomainException.Denied.class,()->auth.users(operator));
        assertThrows(DomainException.Denied.class,()->auth.createUser(operator,"Outro","outro",Role.ADMINISTRADOR,PASSWORD));
        assertThrows(DomainException.Expired.class,()->auth.users(UUID.randomUUID()));
        var extra=auth.signIn("admin",PASSWORD);
        auth.logout(extra.session());
        assertThrows(DomainException.Expired.class,()->auth.users(extra.session()));
        var expired=auth.signIn("admin",PASSWORD);
        database.transaction(s->s.execute("update sessao_usuario set inicio_em=now()-interval '1 hour',expira_em=now()-interval '1 second' where id=?",expired.session()));
        assertThrows(DomainException.Expired.class,()->auth.users(expired.session()));
        assertTrue((boolean)database.transaction(s->s.exists("select 1 from auditoria where resultado='NEGADO' and acao='USUARIO' limit 1")));
        assertFalse((boolean)database.transaction(s->s.exists("select 1 from usuario where senha_hash not like '$argon2id$%' limit 1")));
    }

    @Test void revokedRolesCannotKeepOldSessions() {
        long id=auth.createUser(admin,"Temporário","temporario",Role.OPERADOR,PASSWORD);
        var logged=auth.signIn("temporario",PASSWORD);
        var row=auth.users(admin).stream().filter(u->u.id()==id).findFirst().orElseThrow();
        auth.editUser(admin,row,Role.OPERADOR,false);
        assertThrows(DomainException.Expired.class,()->auth.users(logged.session()));
        assertThrows(DomainException.class,()->auth.signIn("temporario",PASSWORD));
        var owner=auth.users(admin).stream().filter(u->u.login().equals("admin")).findFirst().orElseThrow();
        assertThrows(DomainException.class,()->auth.editUser(admin,owner,Role.OPERADOR,false));
    }
}
