package br.com.padaria3irmaos.repository;

import br.com.padaria3irmaos.infra.Sql;
import br.com.padaria3irmaos.model.*;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

public final class CatalogRepository {
    private CatalogRepository() {}

    private static Item item(ResultSet r) throws SQLException {
        return new Item(r.getLong("id"), r.getString("codigo"),r.getString("codigo_barras"),
                r.getString("nome"),r.getLong("categoria_id"),r.getString("categoria"),r.getString("unidade"),
                r.getString("origem"),r.getBoolean("ativo"),r.getBoolean("disponivel_venda"),
                r.getBoolean("controla_estoque"),r.getBigDecimal("estoque_minimo"), r.getBigDecimal("quantidade_atual"),
                r.getObject("preco_id",Long.class),r.getBigDecimal("preco"),r.getLong("versao"));
    }
    public static List<Item> all(Sql sql, boolean includeInactive) throws SQLException {
        return sql.list("select * from vw_estoque_atual where ativo or ? order by nome,codigo",
                CatalogRepository::item,includeInactive);
    }

    /** A segunda consulta usa um snapshot posterior à obtenção do bloqueio. */
    public static Item lock(Sql sql,long id) throws SQLException {
        if (!sql.exists("select 1 from produto where id=? for update",id)) throw new DomainException("Produto não encontrado.");
        return sql.one("select * from vw_estoque_atual where id=?", CatalogRepository::item,id);
    }
    public static long move(Sql sql, Account a, long product,String type, BigDecimal quantity, String reason,
                            UUID operation,Long saleLine,Long receiptLine,Long original,Long cancellation) throws SQLException {
        return sql.id("""
            insert into movimento_estoque(produto_id,tipo,quantidade,motivo,registrado_por,operacao_id,
                venda_item_id,entrada_item_id,movimento_origem_id,cancelamento_id)
            values (?,?,?,?,?,?,?,?,?,?) returning id
            """, product,type,quantity,reason,a.id(),operation,saleLine,receiptLine,original,cancellation);
    }
}
