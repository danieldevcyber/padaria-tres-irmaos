package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.repository.CatalogRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static br.com.padaria3irmaos.model.DomainException.require;
import static br.com.padaria3irmaos.model.Values.*;

public final class PeopleService {
    public record Person(long id,String name,String document,String phone,String email,String address,boolean active,long version) {
        @Override public String toString() { return name+" · "+id; }
    }
    public record ReceiptLine(long product,BigDecimal qty,BigDecimal cost,String batch,LocalDate expiration) {}
    private final Access access;
    public PeopleService(Access access) { this.access=access; }

    public List<Person> list(UUID session,boolean suppliers,String search) {
        return access.run(session,suppliers?"FORNECEDOR":"CLIENTE",(sql,a)->{
            String q=search.strip();
            if (!a.admin() && q.length()<2) return List.of();
            String projection=suppliers?"fornecedor":"cliente";
            String name=suppliers?"razao_social":"nome";
            String fields=a.admin()?"documento,telefone,email,endereco":"null,null,null,null";
            return sql.list("select id,"+name+","+fields+",ativo,versao from "+projection+
                    " where (ativo or ?) and (position(lower(?) in lower("+name+"))>0 or documento=? or id::text=?)"+
                    " order by "+name+",id limit ?",
                    r->new Person(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),
                            r.getString(5),r.getString(6),r.getBoolean(7),r.getLong(8)),
                    a.admin(),q,q.replaceAll("[./ -]","").toUpperCase(Locale.ROOT),q,a.admin()?500:30);
        });
    }
    public long save(UUID session,boolean supplier,Person p) {
        String permission=supplier?"FORNECEDOR":p.id()==0?"CLIENTE":"CLIENTE_GERIR";
        return access.run(session,permission,(sql,a)->{
            if (!a.admin() && (!p.active() || p.address()!=null || p.email()!=null)) throw new DomainException.Denied();
            String document=Document.normalize(p.document(),supplier);
            String kind=document!=null && document.length()==14?"PJ":"PF";
            String table=supplier?"fornecedor":"cliente";
            String field=supplier?"razao_social":"nome";
            String name=required(p.name(),supplier?180:150,"Nome");
            String phone=optional(p.phone()),email=optional(p.email()),address=optional(p.address());
            require(email==null || email.matches("[^@ ]+@[^@ ]+[.][^@ ]+"),"E-mail inválido.");
            require(phone==null || phone.matches("[0-9()+ -]{8,20}"),"Telefone inválido.");
            long id=p.id();
            if (id==0) {
                id=sql.id("insert into "+table+"("+field+",tipo_pessoa,documento,telefone,email,endereco,ativo,criado_por)"+
                        " values (?,?,?,?,?,?,?,?) returning id",name,kind,document,phone,email,address,p.active(),a.id());
            } else {
                int count=sql.execute("update "+table+" set "+field+"=?,tipo_pessoa=?,documento=?,telefone=?,email=?,"+
                        "endereco=?,ativo=?,atualizado_em=now(),atualizado_por=?,versao=versao+1 where id=? and versao=?",
                        name,kind,document,phone,email,address,p.active(),a.id(),id,p.version());
                require(count==1,"Cadastro modificado. Atualize a lista.");
            }
            Access.audit(sql,a,p.id()==0?"CADASTRAR":"EDITAR",table,id,p.active()?"Ativo":"Inativo");
            return id;
        });
    }
    public long receive(UUID session,long supplier,String document,String series,List<ReceiptLine> lines,UUID operation) {
        return access.run(session,"FORNECEDOR",(sql,a)->{
            require(!lines.isEmpty(),"Informe ao menos um produto.");
            require(sql.exists("select 1 from fornecedor where id=? and ativo for share",supplier),"Fornecedor inativo.");
            Map<Long,Item> items=new HashMap<>();
            for (Long id:lines.stream().map(ReceiptLine::product).distinct().sorted().toList()) {
                Item item=CatalogRepository.lock(sql,id);
                require(item.active() && item.tracked(),"Escolha um produto ativo com controle de estoque.");
                items.put(id,item);
            }
            BigDecimal sum=BigDecimal.ZERO;
            for (var line:lines) {
                var qty=quantity(items.get(line.product()).unit(),line.qty(),false);
                sum=sum.add(total(decimal(line.cost(),4,true),qty));
                require(line.expiration()==null || !line.expiration().isBefore(LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"))),
                        "A mercadoria já está vencida. Confira a data.");
            }
            long receipt=sql.id("""
                insert into entrada_estoque(fornecedor_id,numero_documento,serie_documento,valor_total,status,operacao_id,criado_por)
                values (?,?,?,?,'CONFIRMADA',?,?) returning id
                """,supplier,optional(document),optional(series),sum,operation,a.id());
            int sequence=0;
            for (var line:lines) {
                long id=sql.id("""
                    insert into entrada_item(entrada_id,produto_id,sequencia,quantidade,custo_unitario,valor_total,lote,validade,criado_por)
                    values (?,?,?,?,?,?,?,?,?) returning id
                    """,receipt,line.product(),++sequence,line.qty(),line.cost(),total(line.cost(),line.qty()),
                        optional(line.batch()),line.expiration(),a.id());
                CatalogRepository.move(sql,a,line.product(),"COMPRA",line.qty(),null,operation,null,id,null,null);
            }
            Access.log(sql,a,"Fornecedores","RECEBIMENTO","entrada_estoque",receipt,null,sum,null,operation);
            return receipt;
        });
    }
}
