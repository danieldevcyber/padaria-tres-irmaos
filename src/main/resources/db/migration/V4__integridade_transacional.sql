SET LOCAL search_path = padaria, pg_catalog, public;
CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA padaria;
ALTER TABLE produto_preco ADD CONSTRAINT vigencias_sem_sobreposicao
    EXCLUDE USING gist (produto_id WITH =, tstzrange(inicio_vigencia,fim_vigencia,'[)') WITH &&);

CREATE FUNCTION conferir_caixa() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE forma text;
BEGIN
    PERFORM id FROM caixa_sessao WHERE id=NEW.caixa_sessao_id AND status='ABERTO' FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Caixa fechado' USING ERRCODE='P3102'; END IF;
    SELECT codigo INTO STRICT forma FROM forma_pagamento WHERE id=NEW.forma_pagamento_id;
    IF NEW.tipo IN ('SANGRIA','SUPRIMENTO') AND forma <> 'DINHEIRO' THEN
        RAISE EXCEPTION 'Movimentação exige dinheiro' USING ERRCODE='23514';
    END IF;
    IF NEW.pagamento_id IS NOT NULL AND NOT EXISTS (
        SELECT FROM pagamento p JOIN venda v ON v.id=p.venda_id
        WHERE p.id=NEW.pagamento_id AND p.status='CONFIRMADO' AND p.valor=NEW.valor
          AND (p.troco=0 OR forma='DINHEIRO')
          AND ((NEW.tipo='VENDA' AND p.tipo='RECEBIMENTO' AND v.caixa_sessao_id=NEW.caixa_sessao_id)
            OR (NEW.tipo='ESTORNO' AND p.tipo='ESTORNO' AND EXISTS (
                SELECT FROM movimento_caixa m WHERE m.id=NEW.movimento_origem_id
                    AND m.pagamento_id=p.pagamento_origem_id AND m.valor=NEW.valor)))
    ) THEN RAISE EXCEPTION 'Pagamento incompatível com caixa' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER caixa_aberto BEFORE INSERT ON movimento_caixa FOR EACH ROW EXECUTE FUNCTION conferir_caixa();

-- Os testes entre tabelas são adiados até o commit: os lançamentos são feitos na mesma transação.
CREATE FUNCTION conferir_venda() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE alvo bigint; v venda%ROWTYPE; itens numeric; descontos numeric; recebido numeric; estornado numeric;
BEGIN
    IF TG_TABLE_NAME='venda' THEN alvo:=NEW.id; ELSE alvo:=NEW.venda_id; END IF;
    SELECT * INTO STRICT v FROM venda WHERE id=alvo;
    IF v.status NOT IN ('CONCLUIDA','CANCELADA') THEN RETURN NULL; END IF;
    SELECT sum(valor_total),sum(desconto) INTO itens,descontos FROM venda_item WHERE venda_id=alvo;
    SELECT coalesce(sum(valor) FILTER (WHERE tipo='RECEBIMENTO'),0),
           coalesce(sum(valor) FILTER (WHERE tipo='ESTORNO'),0)
      INTO recebido,estornado FROM pagamento WHERE venda_id=alvo AND status='CONFIRMADO';
    IF itens IS DISTINCT FROM v.total OR descontos IS DISTINCT FROM v.desconto OR recebido <> v.total
        OR estornado <> (CASE WHEN v.status='CANCELADA' THEN v.total ELSE 0 END)
        OR EXISTS (SELECT FROM pagamento p WHERE p.venda_id=alvo AND p.status='CONFIRMADO'
            AND NOT EXISTS (SELECT FROM movimento_caixa mc WHERE mc.pagamento_id=p.id))
        OR EXISTS (SELECT FROM venda_item i WHERE i.venda_id=alvo AND i.controla_estoque
            AND NOT EXISTS (SELECT FROM movimento_estoque m WHERE m.venda_item_id=i.id AND m.tipo='VENDA'
                              AND m.quantidade=i.quantidade))
    THEN RAISE EXCEPTION 'Venda sem conciliação de itens, estoque, caixa ou pagamento' USING ERRCODE='P3103'; END IF;
    IF v.status='CANCELADA' AND NOT EXISTS (
        SELECT FROM cancelamento c WHERE c.venda_id=alvo AND c.status='CONCLUIDO' AND c.valor=v.total
        AND NOT EXISTS (SELECT FROM venda_item i WHERE i.venda_id=alvo AND NOT EXISTS (
            SELECT FROM cancelamento_item ci WHERE ci.cancelamento_id=c.id AND ci.venda_item_id=i.id
            AND ci.quantidade=i.quantidade AND (ci.quantidade_reposta=0 OR EXISTS (
                SELECT FROM movimento_estoque m WHERE m.cancelamento_id=c.id AND m.venda_item_id=i.id
                AND m.tipo='ESTORNO_VENDA' AND m.quantidade=ci.quantidade_reposta))))
    ) THEN RAISE EXCEPTION 'Cancelamento incompleto' USING ERRCODE='P3103'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER venda_valida AFTER INSERT OR UPDATE ON venda
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION conferir_venda();
CREATE CONSTRAINT TRIGGER item_valido AFTER INSERT ON venda_item
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION conferir_venda();
CREATE CONSTRAINT TRIGGER pagamento_valido AFTER INSERT OR UPDATE ON pagamento
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION conferir_venda();

CREATE FUNCTION conferir_entrada() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE alvo bigint;
BEGIN
    IF TG_TABLE_NAME='entrada_estoque' THEN alvo:=NEW.id; ELSE alvo:=NEW.entrada_id; END IF;
    IF EXISTS (
        SELECT FROM entrada_estoque e WHERE e.id=alvo AND e.status='CONFIRMADA'
          AND (e.valor_total IS DISTINCT FROM (SELECT sum(valor_total) FROM entrada_item WHERE entrada_id=alvo)
            OR EXISTS (SELECT FROM entrada_item i WHERE i.entrada_id=alvo AND NOT EXISTS (
                SELECT FROM movimento_estoque m WHERE m.entrada_item_id=i.id AND m.tipo='COMPRA'
                  AND m.quantidade=i.quantidade)))
    ) THEN RAISE EXCEPTION 'Recebimento incompleto' USING ERRCODE='P3104'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER entrada_valida AFTER INSERT OR UPDATE ON entrada_estoque
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION conferir_entrada();
CREATE CONSTRAINT TRIGGER entrada_item_valido AFTER INSERT ON entrada_item
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION conferir_entrada();
