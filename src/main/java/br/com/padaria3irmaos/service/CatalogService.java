package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.infra.Sql;
import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.repository.CatalogRepository;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;

import static br.com.padaria3irmaos.model.DomainException.require;
import static br.com.padaria3irmaos.model.Values.*;

public final class CatalogService {
    private final Access access;
    public CatalogService(Access access) { this.access = access; }

    public record Category(long id,String name,boolean active,long version) {
        @Override public String toString(){return name;}
    }
    public record Draft(String code,String barcode,String name,long category,String unit,String origin,
                        boolean tracked,BigDecimal minimum,boolean available,boolean active) {}
    public record Catalog(List<Item> items,List<Category> categories) {}
    public enum Movement {
        PRODUCAO("Produção"), PERDA("Perda"), VENCIMENTO("Vencimento"), CONSUMO_INTERNO("Consumo interno"),
        AJUSTE_POSITIVO("Ajuste de entrada"), AJUSTE_NEGATIVO("Ajuste de saída");
        private final String label;
        Movement(String label) { this.label=label; }
        @Override public String toString() { return label; }
    }
    public Catalog list(UUID session) {
        return access.run(session,"CATALOGO",(sql,a) -> new Catalog(CatalogRepository.all(sql,a.admin()),
                sql.list("select id,nome,ativa,versao from categoria where ativa or ? order by nome",
                r -> new Category(r.getLong(1),r.getString(2),r.getBoolean(3),r.getLong(4)),a.admin())));
    }
    public List<Item> stock(UUID session) {
        return access.run(session,"ESTOQUE",(sql,a)->CatalogRepository.all(sql,a.admin()).stream().filter(Item::tracked).toList());
    }
    public long category(UUID session,Category current,String name,boolean active) {
        return access.run(session,"PRODUTO",(sql,a) -> {
            String title = required(name,100,"Categoria");
            long id;
            if (current == null) {
                id=sql.id("insert into categoria(nome,criado_por) values (?,?) returning id",title,a.id());
            } else {
                id=current.id();
                require(sql.exists("select 1 from categoria where id=? and versao=? for update",id,current.version()),
                        "Categoria alterada. Atualize a tela.");
                require(active || !sql.exists("select 1 from produto where categoria_id=? limit 1",id),
                        "Reclassifique os produtos antes de inativar a categoria.");
                sql.execute("update categoria set nome=?,ativa=?,versao=versao+1,atualizado_em=now(),atualizado_por=? where id=?",
                        title,active,a.id(),id);
            }
            Access.log(sql,a,"Produtos","CATEGORIA","categoria",id,current==null?null:current.name(),title,
                    active?"Ativa":"Inativa",UUID.randomUUID());
            return id;
        });
    }

    public long save(UUID session,Item previous,Draft draft,BigDecimal initialPrice,BigDecimal initialStock) {
        return access.run(session,"PRODUTO",(sql,a) -> {
            String code=required(draft.code(),30,"Código").toUpperCase(Locale.ROOT);
            String name=required(draft.name(),150,"Nome");
            String barcode=optional(draft.barcode());
            require(barcode==null || barcode.matches("[0-9]{1,50}"),"Código de barras inválido.");
            require(Set.of("UN","KG","L").contains(draft.unit()),"Unidade inválida.");
            require(Set.of("PRODUCAO","REVENDA").contains(draft.origin()),"Origem inválida.");
            BigDecimal minimum=quantity(draft.unit(),draft.minimum(),true);
            require(draft.tracked() || minimum.signum()==0,"Sem controle de estoque, o mínimo deve ser zero.");
            require(sql.exists("select 1 from categoria where id=? and ativa for share",draft.category()),"Escolha uma categoria ativa.");
            long id;
            if (previous==null) {
                var stock=quantity(draft.unit(),initialStock,true);
                require(draft.tracked() || stock.signum()==0,"Sem controle de estoque, o saldo deve ser zero.");
                id=sql.id("""
                    insert into produto(codigo,codigo_barras,nome,categoria_id,unidade,origem,controla_estoque,
                        estoque_minimo,disponivel_venda,ativo,criado_por) values (?,?,?,?,?,?,?,?,?,?,?) returning id
                    """,code,barcode,name,draft.category(),draft.unit(),draft.origin(),draft.tracked(),
                        minimum,draft.available(),draft.active(),a.id());
                if (draft.tracked()) {
                    sql.execute("insert into estoque(produto_id,criado_por) values (?,?)",id,a.id());
                    if (stock.signum()>0) CatalogRepository.move(sql,a,id,"SALDO_INICIAL",stock,
                            "Cadastro inicial",UUID.randomUUID(),null,null,null,null);
                }
                if (initialPrice!=null) setPrice(sql,a,id,null,initialPrice,"Cadastro inicial");
            } else {
                id=previous.id();
                Item old=CatalogRepository.lock(sql,id);
                require(old.version()==previous.version(),"Produto alterado. Atualize o catálogo.");
                require(old.tracked()==draft.tracked(),"O controle de estoque não pode ser alterado após o cadastro.");
                if (!old.unit().equals(draft.unit())) {
                    require(!sql.exists("select 1 from movimento_estoque where produto_id=? limit 1",id)
                            && !sql.exists("select 1 from venda_item where produto_id=? limit 1",id),
                            "Unidade bloqueada pelo histórico. Cadastre outro produto.");
                }
                sql.execute("""
                    update produto set codigo=?,codigo_barras=?,nome=?,categoria_id=?,unidade=?,origem=?,
                        estoque_minimo=?,disponivel_venda=?,ativo=?,atualizado_por=?,atualizado_em=now(),versao=versao+1 where id=?
                    """,code,barcode,name,draft.category(),draft.unit(),draft.origin(),minimum,draft.available(),draft.active(),a.id(),id);
            }
            Access.log(sql,a,"Produtos",previous==null?"CADASTRO":"ALTERACAO","produto",id,
                    previous==null?null:previous.toString()+" · "+previous.status(),draft,null,UUID.randomUUID());
            return id;
        });
    }
    public void changePrice(UUID session,Item item,BigDecimal price,String reason) {
        access.run(session,"PRODUTO",(sql,a)->{
            Item current=CatalogRepository.lock(sql,item.id());
            require(Objects.equals(item.priceId(),current.priceId()),"O preço já foi alterado. Atualize o catálogo.");
            require(current.price()==null || current.price().compareTo(price)!=0,"Informe um preço diferente do atual.");
            setPrice(sql,a,item.id(),current.price(),price,required(reason,300,"Motivo"));
            return null;
        });
    }
    private void setPrice(Sql sql,Account a,long product,BigDecimal previous,BigDecimal price,String reason) throws SQLException {
        var amount=decimal(price,4,false);
        var now=sql.one("select clock_timestamp()",r->r.getObject(1,OffsetDateTime.class));
        sql.execute("""
            update produto_preco set fim_vigencia=?,atualizado_por=?,atualizado_em=?,versao=versao+1
            where produto_id=? and fim_vigencia is null
            """,now,a.id(),now,product);
        sql.execute("insert into produto_preco(produto_id,valor,inicio_vigencia,motivo,criado_por) values (?,?,?,?,?)",
                product,amount,now,reason,a.id());
        Access.log(sql,a,"Produtos","PRECO","produto",product,previous,amount,reason,UUID.randomUUID());
    }
    public void move(UUID session,long id, Movement type,BigDecimal qty,String reason) {
        access.run(session,"MOVIMENTAR",(sql,a)->{
            Item item=CatalogRepository.lock(sql,id);
            require(item.tracked() && item.active(),"Selecione um produto ativo com estoque controlado.");
            require(type!=Movement.PRODUCAO || item.origin().equals("PRODUCAO"),"Produção exige produto de fabricação própria.");
            var quantity=quantity(item.unit(),qty,false);
            String detail=required(reason,500,"Motivo");
            UUID op=UUID.randomUUID();
            long movement=CatalogRepository.move(sql,a,id,type.name(),quantity,detail,op,null,null,null,null);
            Access.log(sql,a,"Estoque",type.name(),"movimento_estoque",movement,item.balance(),
                    sql.one("select quantidade_atual from estoque where produto_id=?",r->r.getBigDecimal(1),id),detail,op);
            return null;
        });
    }
}
