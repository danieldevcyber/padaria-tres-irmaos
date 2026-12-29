package br.com.padaria3irmaos;

import br.com.padaria3irmaos.infra.*;
import br.com.padaria3irmaos.service.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

/** Composição dos serviços. O modo externo nunca cria nem migra bancos automaticamente. */
public final class Services implements AutoCloseable {
    private final LocalPostgres local;
    public final AuthService auth;
    public final CatalogService catalog;
    public final PeopleService people;
    public final CashService cash;
    public final SaleService sales;
    public final CancellationService cancellations;
    public final ReportService reports;

    private Services(Database db, LocalPostgres local, String terminal) {
        this.local=local;
        Access access=new Access(db);
        auth=new AuthService(access,terminal);
        catalog=new CatalogService(access);
        people=new PeopleService(access);
        cash=new CashService(access);
        sales=new SaleService(access);
        cancellations=new CancellationService(access);
        reports=new ReportService(access);
    }

    public static Services open() throws Exception {
        String terminal=System.getenv().getOrDefault("PADARIA_TERMINAL","CAIXA01");
        String jdbc=System.getenv("PADARIA_DB_URL");
        String home=System.getProperty("padaria.local.home");
        String base=System.getenv("LOCALAPPDATA");
        String user=System.getenv("PADARIA_DB_USER");
        String password=System.getenv("PADARIA_DB_PASSWORD");
        if (jdbc==null && home==null && base!=null) {
            Path key=Path.of(base,"Padaria3Irmaos","localhost.key");
            if (java.nio.file.Files.exists(key)) {
                jdbc="jdbc:postgresql://localhost:5432/padaria";
                user="padaria_app";
                password=java.nio.file.Files.readString(key).strip();
            }
        }
        if (jdbc!=null && home==null) {
            Objects.requireNonNull(user,"PADARIA_DB_USER");
            Objects.requireNonNull(password,"PADARIA_DB_PASSWORD");
            if (!jdbc.startsWith("jdbc:postgresql://") || password.isBlank()) throw new IOException("Configuração PostgreSQL inválida.");
            Database db=new Database(jdbc,user,password);
            if (!db.transaction(sql->sql.exists("""
                select 1 from pg_roles where rolname=current_user and not rolsuper and not rolcreatedb
                  and not rolcreaterole and not has_schema_privilege(current_user,'padaria','CREATE')
                """))) throw new IOException("Configure uma conta de aplicação sem privilégios administrativos.");
            return new Services(db,null,terminal);
        }
        if (base==null && home==null) throw new IOException("Configure um PostgreSQL externo ou use Windows x64.");
        LocalPostgres server=LocalPostgres.start(home==null?Path.of(base,"Padaria3Irmaos","postgres"):Path.of(home));
        try {
            server.migrate();
            return new Services(server.database(),server,terminal);
        } catch (Exception ex) {
            server.close();
            throw ex;
        }
    }
    public boolean isLocal() {return local!=null;}
    @Override public void close() throws IOException {if (local!=null) local.close();}
}
